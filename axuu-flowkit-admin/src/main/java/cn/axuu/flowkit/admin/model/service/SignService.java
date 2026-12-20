package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmSignTask;
import cn.axuu.flowkit.admin.model.mapper.BpmSignTaskMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 加签/减签状态机（ADR-0014 子任务树路线，纯 REST 可表达）：
 * - 前加签 before：父任务释放认领(unclaim)，子任务办完 -> 恢复给原办理人，父才可望办结；
 * - 后加签 after：父任务保持原办理人但被拦截（isAfterPending），子任务全部办结 -> admin 代完父任务；
 * - 减签：删除子任务置 CANCELED，触发同样的"全终态则恢复/推进"判定；
 * - before/after 同父不可混用（芋道同款约束）。
 * 引擎只承担父子任务结构与办理；流转判定全在 admin（flowable 父 complete 会级联删子任务是实证过的坑）。
 */
@Service
public class SignService {
    private static final Logger log = LoggerFactory.getLogger(SignService.class);

    private final Map<String, EngineGateway> gateways;
    private final BpmSignTaskMapper signMapper;
    private final NotifyService notify;

    public SignService(List<EngineGateway> gatewayList, BpmSignTaskMapper signMapper, NotifyService notify) {
        this.gateways = gatewayList.stream().collect(Collectors.toMap(EngineGateway::engine, g -> g));
        this.signMapper = signMapper;
        this.notify = notify;
    }

    @Transactional
    public List<BpmSignTask> signCreate(String engine, String parentTaskId, String signType,
                                        List<String> users, String reason, String operator) {
        EngineGateway gw = gateway(engine);
        JsonNode parent = gw.task(parentTaskId);
        if (parent == null || parent.path("id").isMissingNode()) throw new BizException("父任务不存在");
        String assignee = parent.path("assignee").asText(null);
        if (assignee == null || assignee.isBlank()) throw new BizException("父任务尚未被认领，不能加签（需本人办理时加签）");
        if (!"before".equals(signType) && !"after".equals(signType)) throw new BizException("signType 只能是 before/after");
        List<BpmSignTask> open = activeRows(engine, parentTaskId);
        if (!open.isEmpty() && !open.get(0).getSignType().equals(signType)) throw new BizException("前加签与后加签不可混用");
        String pid = parent.path("processInstanceId").asText(null);
        String pname = parent.path("name").asText(parentTaskId);
        List<BpmSignTask> created = new ArrayList<>();
        long ts = System.currentTimeMillis();
        for (String u : users) {
            if (u == null || u.isBlank() || u.equals(assignee)) continue;
            String name = (signType.equals("before") ? "[加签-前] " : "[加签-后] ") + pname + "-" + u + "-" + ts;
            String subId = gw.createSubTask(name, u, parentTaskId, reason);
            if (subId == null) throw new BizException("子任务创建失败: " + u);
            BpmSignTask row = new BpmSignTask();
            row.setEngine(engine); row.setProcessInstanceId(pid); row.setParentTaskId(parentTaskId);
            row.setParentName(pname); row.setSubTaskId(subId); row.setSignType(signType);
            row.setOriginalAssignee(assignee); row.setStatus("WAIT"); row.setReason(reason); row.setCreator(operator);
            signMapper.insert(row);
            created.add(row);
            notify.send(u, "bpm_task_assigned", "加签待办",
                    operator + " 邀你会办「" + pname + "」（" + (signType.equals("before") ? "前加签：你办完才回到 " + assignee : "后加签：" + assignee + " 已审，等你补办") + "）"
                            + (reason == null || reason.isBlank() ? "" : "，理由：" + reason));
        }
        if (created.isEmpty()) throw new BizException("有效加签人为空（不能加给自己或重复）");
        if (signType.equals("before")) gw.unclaim(parentTaskId); // 前加签：父任务让位，子任务优先
        return created;
    }

    /** 父任务是否被后加签拦截（存在 after+WAIT 子行）。TaskService.complete 前置检查。 */
    public boolean isAfterPending(String engine, String parentTaskId) {
        return signMapper.selectCount(new QueryWrapper<BpmSignTask>()
                .eq("engine", engine).eq("parent_task_id", parentTaskId)
                .eq("sign_type", "after").eq("status", "WAIT")) > 0;
    }

    /** 待办聚合用：仍有未完成子行的父任务 id（前加签的父要藏起，避免绕过子任务直接办）。 */
    public List<String> pendingParentIds(String engine) {
        return signMapper.selectList(new QueryWrapper<BpmSignTask>()
                .select("DISTINCT parent_task_id").eq("engine", engine).eq("status", "WAIT"))
                .stream().map(BpmSignTask::getParentTaskId).toList();
    }

    /** complete 联动：办的是加签子任务 -> 标 DONE -> 同父全终态则恢复/推进父任务。 */
    public void onSubTaskCompleted(String engine, String subTaskId, String operator) {
        BpmSignTask row = signMapper.selectOne(new QueryWrapper<BpmSignTask>()
                .eq("engine", engine).eq("sub_task_id", subTaskId));
        if (row == null) return;
        row.setStatus("DONE");
        signMapper.updateById(row);
        settleParent(engine, row);
    }

    /** 减签。 */
    @Transactional
    public void signRemove(String engine, String subTaskId, String operator) {
        BpmSignTask row = signMapper.selectOne(new QueryWrapper<BpmSignTask>()
                .eq("engine", engine).eq("sub_task_id", subTaskId));
        if (row == null) throw new BizException("该任务不是 admin 加签产生的子任务");
        if (!"WAIT".equals(row.getStatus())) throw new BizException("子任务已是终态: " + row.getStatus());
        gateway(engine).deleteTask(subTaskId);
        row.setStatus("CANCELED");
        signMapper.updateById(row);
        settleParent(engine, row);
    }

    public List<BpmSignTask> rowsOfParent(String engine, String parentTaskId) {
        return signMapper.selectList(new QueryWrapper<BpmSignTask>()
                .eq("engine", engine).eq("parent_task_id", parentTaskId).orderByAsc("id"));
    }

    private List<BpmSignTask> activeRows(String engine, String parentTaskId) {
        return signMapper.selectList(new QueryWrapper<BpmSignTask>()
                .eq("engine", engine).eq("parent_task_id", parentTaskId).eq("status", "WAIT"));
    }

    private void settleParent(String engine, BpmSignTask row) {
        List<BpmSignTask> siblings = rowsOfParent(engine, row.getParentTaskId());
        boolean allTerminal = siblings.stream().noneMatch(r -> "WAIT".equals(r.getStatus()));
        if (!allTerminal) return;
        EngineGateway gw = gateway(engine);
        if ("before".equals(row.getSignType())) {
            try {
                gw.transfer(row.getParentTaskId(), row.getOriginalAssignee());
                notify.send(row.getOriginalAssignee(), "bpm_task_assigned", "加签已回，父任务归你",
                        "「" + row.getParentName() + "」的 " + siblings.size() + " 个前加签已全部办完/撤销，请继续办理父任务");
            } catch (Exception e) { log.warn("父任务恢复失败 {}: {}", row.getParentTaskId(), e.getMessage()); }
        } else {
            // 后加签全部办完 -> admin 代完父任务（引擎不感知；vars 从简：审批结果以子任务意见为准留痕）
            try {
                gw.comment(row.getParentTaskId(), "approve", "后加签全部完成，系统代办结");
                gw.complete(row.getParentTaskId(), row.getOriginalAssignee(), Map.of());
            } catch (Exception e) { log.warn("父任务代收办结失败 {}: {}", row.getParentTaskId(), e.getMessage()); }
        }
    }

    private EngineGateway gateway(String engine) {
        EngineGateway gw = gateways.get(engine);
        if (gw == null) throw new BizException("未知引擎: " + engine);
        return gw;
    }
}