package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmDeferredAssign;
import cn.axuu.flowkit.admin.model.entity.BpmHookLog;
import cn.axuu.flowkit.admin.model.mapper.BpmDeferredAssignMapper;
import cn.axuu.flowkit.admin.model.mapper.BpmHookLogMapper;
import cn.axuu.flowkit.admin.system.entity.SysUser;
import cn.axuu.flowkit.admin.system.mapper.SysUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * FORM_USER 延后派单执行器（M11 正解）：assign 监听器入队后，本作业在引擎命令事务提交之后回查
 * 运行变量（此时必然已提交），把"表单里选的账号"指派为任务办理人。
 * 节奏：5s 轮询、入队 3s 后处理（避开短事务竞态）、单条最多 12 次重试（约 1 分钟），超限 DEAD。
 * 幂等：任务已有 assignee / 实例已终结均判 SUCCESS 销账，绝不覆盖人工认领结果。
 */
@Service
public class FormUserDispatchJob {
    private static final Logger log = LoggerFactory.getLogger(FormUserDispatchJob.class);
    private static final int MAX_RETRIES = 12;

    private final BpmDeferredAssignMapper queueMapper;
    private final BpmHookLogMapper hookLogMapper;
    private final SysUserMapper userMapper;
    private final Map<String, EngineGateway> gateways;

    public FormUserDispatchJob(BpmDeferredAssignMapper queueMapper, BpmHookLogMapper hookLogMapper,
                               SysUserMapper userMapper, List<EngineGateway> gatewayList) {
        this.queueMapper = queueMapper;
        this.hookLogMapper = hookLogMapper;
        this.userMapper = userMapper;
        this.gateways = gatewayList.stream().collect(Collectors.toMap(EngineGateway::engine, g -> g));
    }

    @Scheduled(fixedDelay = 5000, initialDelay = 10000)
    public void tick() {
        List<BpmDeferredAssign> rows = queueMapper.selectList(new QueryWrapper<BpmDeferredAssign>()
                .eq("status", "PENDING").orderByAsc("id").last("limit 20"));
        for (BpmDeferredAssign row : rows) {
            if (row.getCreatedAt() != null && row.getCreatedAt().plusSeconds(3).isAfter(LocalDateTime.now())) continue;
            try { dispatch(row); } catch (Exception e) { fail(row, e.getMessage()); }
        }
    }

    private void dispatch(BpmDeferredAssign row) {
        EngineGateway gw = gateways.get(row.getEngine());
        if (gw == null) { row.setStatus("DEAD"); row.setLastError("无该引擎网关: " + row.getEngine()); touch(row); return; }
        if (gw.instance(row.getProcessInstanceId()) == null) { done(row, "实例已终结（或已离开该节点），无需派单"); return; }

        JsonNode task = findPendingTask(gw.tasksOf(row.getProcessInstanceId()), row.getActivityId());
        if (task == null) { done(row, "该节点已无待派任务（可能已被认领/办结）"); return; }
        String assignee = task.path("assignee").asText("");
        if (!assignee.isBlank()) { done(row, "任务已有办理人 " + assignee + "，不覆盖"); return; }

        String picked = varText(gw.instanceVariables(row.getProcessInstanceId()), row.getVariableName());
        if (picked == null || picked.isBlank()) { fail(row, "表单字段[" + row.getVariableName() + "]尚无值，等待提交"); return; }
        SysUser u = userMapper.selectOne(new QueryWrapper<SysUser>().eq("username", picked));
        if (u == null || !Constants.STATUS_ENABLED.equals(u.getStatus())) { fail(row, "表单字段值[" + picked + "]不是有效的启用账号"); return; }

        gw.transfer(task.path("id").asText(), picked);
        done(row, "FORM_USER: 表单字段[" + row.getVariableName() + "] -> " + picked);
    }

    /** Flowable {data:[..]} / Camunda [..] 双形态归一（同 tasksOf 消费惯例）。 */
    private static JsonNode findPendingTask(JsonNode tasks, String activityId) {
        if (tasks == null) return null;
        JsonNode arr = tasks.isArray() ? tasks : tasks.path("data");
        if (!arr.isArray()) return null;
        for (JsonNode t : arr) {
            String key = t.hasNonNull("taskDefinitionKey") ? t.path("taskDefinitionKey").asText() : t.path("taskDefKey").asText("");
            if (activityId.equals(key)) return t;
        }
        return null;
    }

    /** 变量三形态：Camunda 数组[{name,value}]、Camunda map{name:{value}}、Flowable {data:[{name,value}]}。 */
    private static String varText(JsonNode vars, String name) {
        if (vars == null) return null;
        JsonNode arr = vars.isArray() ? vars : vars.path("data");
        if (arr.isArray()) for (JsonNode v : arr)
            if (name.equals(v.path("name").asText())) return plain(v.path("value"));
        JsonNode v = vars.path(name);
        return v.isMissingNode() ? null : plain(v.has("value") ? v.path("value") : v);
    }

    private static String plain(JsonNode v) {
        if (v == null || v.isMissingNode() || v.isNull() || v.isObject() || v.isArray()) return null;
        return v.asText();
    }

    private void done(BpmDeferredAssign row, String reason) {
        row.setStatus("SUCCESS"); row.setLastError(null); touch(row); trace(row, reason);
        log.info("FORM_USER 派单成功 {}: {} -> {}", row.getProcessInstanceId(), row.getActivityId(), reason);
    }

    private void fail(BpmDeferredAssign row, String err) {
        int r = (row.getRetries() == null ? 0 : row.getRetries()) + 1;
        row.setRetries(r);
        row.setLastError(err == null ? "unknown" : err.substring(0, Math.min(err.length(), 250)));
        if (r >= MAX_RETRIES) { row.setStatus("DEAD"); trace(row, "重试超限: " + row.getLastError()); }
        touch(row);
    }

    private void touch(BpmDeferredAssign row) { row.setUpdatedAt(LocalDateTime.now()); queueMapper.updateById(row); }

    private void trace(BpmDeferredAssign row, String result) {
        try {
            BpmHookLog h = new BpmHookLog();
            h.setHookType("ASSIGN"); h.setEngine(row.getEngine()); h.setProcessInstanceId(row.getProcessInstanceId());
            h.setActivityId(row.getActivityId());
            h.setPayload("deferred-assign#" + row.getId());
            h.setResult(result); h.setCreatedAt(LocalDateTime.now());
            hookLogMapper.insert(h);
        } catch (Exception e) { log.warn("派单留痕失败: {}", e.getMessage()); }
    }
}