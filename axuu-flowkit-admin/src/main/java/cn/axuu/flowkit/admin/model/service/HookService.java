package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo;
import cn.axuu.flowkit.admin.model.entity.BpmDeferredAssign;
import cn.axuu.flowkit.admin.model.entity.BpmHookLog;
import cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog;
import cn.axuu.flowkit.admin.model.mapper.BpmDeferredAssignMapper;
import cn.axuu.flowkit.admin.model.mapper.BpmHookLogMapper;
import cn.axuu.flowkit.admin.model.mapper.BpmInstanceStartLogMapper;
import cn.axuu.flowkit.admin.system.entity.SysDept;
import cn.axuu.flowkit.admin.system.entity.SysUser;
import cn.axuu.flowkit.admin.system.mapper.SysDeptMapper;
import cn.axuu.flowkit.admin.system.mapper.SysUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 引擎桥接接收端（M5b）。引擎侧 FkHookClient 用 HMAC-SHA256(secret, ts + "." + rawBody) 签名，
 * 此处先验签（时间窗 5 分钟 + 常量时间比较）再进业务；每次回调落 bpm_hook_log 留痕。
 */
@Service
public class HookService {
    private static final Logger log = LoggerFactory.getLogger(HookService.class);
    private static final long SKEW_MS = 5 * 60 * 1000L;

    private final ObjectMapper json = new ObjectMapper();
    private final ModelService modelService;
    private final NotifyService notify;
    private final BpmHookLogMapper hookLogMapper;
    private final BpmInstanceStartLogMapper startLogMapper;
    private final SysUserMapper userMapper;
    private final SysDeptMapper deptMapper;
    private final Map<String, EngineGateway> gateways;
    private final BpmDeferredAssignMapper deferredMapper;

    @Value("${flowkit.hook-secret}") // M21：无默认值——不配就起不来（防弱密钥带病上线）
    private String hookSecret;

    public HookService(ModelService modelService, NotifyService notify, BpmHookLogMapper hookLogMapper,
                       BpmInstanceStartLogMapper startLogMapper, SysUserMapper userMapper, SysDeptMapper deptMapper,
                       List<EngineGateway> gatewayList, BpmDeferredAssignMapper deferredMapper) {
        this.modelService = modelService;
        this.notify = notify;
        this.hookLogMapper = hookLogMapper;
        this.startLogMapper = startLogMapper;
        this.userMapper = userMapper;
        this.deptMapper = deptMapper;
        this.gateways = gatewayList.stream().collect(java.util.stream.Collectors.toMap(EngineGateway::engine, g -> g));
        this.deferredMapper = deferredMapper;
    }

    /**
     * 验签：头缺失/时间漂移/摘要不等任一即 400（不区分细节，防旁路探测）。
     */
    public void verify(String ts, String sig, String rawBody) {
        if (ts == null || sig == null) throw new BizException("Hook 验签失败");
        long t;
        try {
            t = Long.parseLong(ts);
        } catch (NumberFormatException e) {
            throw new BizException("Hook 验签失败");
        }
        if (Math.abs(System.currentTimeMillis() - t) > SKEW_MS) throw new BizException("Hook 验签失败");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expect = mac.doFinal((ts + "." + rawBody).getBytes(StandardCharsets.UTF_8));
            byte[] got = sig.getBytes(StandardCharsets.UTF_8);
            byte[] hex = new byte[expect.length * 2];
            String map = "0123456789abcdef";
            for (int i = 0; i < expect.length; i++) {
                hex[i * 2] = (byte) map.charAt((expect[i] >> 4) & 0xF);
                hex[i * 2 + 1] = (byte) map.charAt(expect[i] & 0xF);
            }
            if (!MessageDigest.isEqual(hex, got))
                throw new BizException("Hook 验签失败");
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Hook 验签异常: {}", e.getMessage());
            throw new BizException("Hook 验签失败");
        }
    }

    /**
     * 超时通知出口动作：对实例在办任务逐个定人（assignee 优先，无则 candidate_report 展开），发催办站内信。
     */
    public Map<String, Object> timeout(String rawBody) {
        JsonNode b = parse(rawBody);
        String engine = text(b, "engine");
        String pid = text(b, "processInstanceId");
        EngineGateway gw = gateways.get(engine);
        if (gw == null || pid == null)
            throw new BizException("Hook 载荷非法");
        List<String> urged = new ArrayList<>();
        Set<String> targets = new LinkedHashSet<>();
        JsonNode tasks = gw.tasksOf(pid);
        JsonNode arr = tasks == null ? null : (tasks.isArray() ? tasks : tasks.path("data"));
        String defId = text(b, "processDefinitionId");
        BpmDefinitionInfo snap = defId == null ? null : modelService.snapshotOf(defId);
        if (arr != null && arr.isArray()) for (JsonNode t : arr) {
            String assignee = t.path("assignee").asText(null);
            if (assignee != null && !assignee.isBlank())
                targets.add(assignee);
            else if (snap != null)
                targets.addAll(notify.activityTargets(snap, t.path("taskDefinitionKey").asText()));
            if (defId == null)
                defId = t.path("processDefinitionId").asText(null);
        }
        if (snap == null && defId != null)
            snap = modelService.snapshotOf(defId);
        String procName = snap == null ? engine + " 实例" : snap.getName();
        for (String u : targets) {
            notify.send(u, "bpm_task_urge", "超时催办", "流程「" + procName + "」有任务已超时，请尽快办理（实例 " + pid + "）");
            urged.add(u);
        }
        record("TIMEOUT", engine, pid, text(b, "activityId"), rawBody, "urged=" + String.join(",", urged));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("urged", urged.size());
        out.put("targets", urged);
        return out;
    }

    /**
     * 派单回调：查部署快照 candidate_report 的 DEFERRED 行，按策略解析办理人（本期 START_USER_DEPT_LEADER）。
     */
    public Map<String, Object> resolveAssignee(String rawBody) {
        JsonNode b = parse(rawBody);
        String engine = text(b, "engine");
        String pid = text(b, "processInstanceId");
        String defId = text(b, "processDefinitionId");
        String key = text(b, "taskDefinitionKey");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("assignee", null);
        String reason = "无匹配";
        try {
            BpmDefinitionInfo snap = defId == null ? null : modelService.snapshotOf(defId);
            if (snap == null) {
                reason = "定义非 admin 快照";
            } else if (snap.getCandidateReport() == null) {
                reason = "无 candidate_report";
            } else {
                JsonNode row = null;
                for (JsonNode n : json.readTree(snap.getCandidateReport())) {
                    if (key != null && key.equals(n.path("activityId").asText()) && "DEFERRED".equals(n.path("action").asText())) {
                        row = n;
                        break;
                    }
                }
                if (row == null) {
                    reason = "该节点非 DEFERRED 策略";
                } else {
                    String strategy = row.path("strategy").asText("");
                    switch (strategy) {
                        case "START_USER_DEPT_LEADER" -> {
                            BpmInstanceStartLog sl = startLogMapper.selectOne(new QueryWrapper<BpmInstanceStartLog>()
                                    .eq("engine", engine).eq("process_instance_id", pid));
                            // 时序兜底：引擎 create 监听器先于 admin 落归因表（start 命令内触发），故接受监听器上报的 startBy
                            String startUser = sl != null ? sl.getStartUser() : text(b, "startBy");
                            if (startUser == null) {
                                reason = "无发起归因且监听器未上报 startBy";
                                break;
                            }
                            SysUser su = userMapper.selectOne(new QueryWrapper<SysUser>().eq("username", startUser));
                            if (su == null || su.getDeptId() == null) {
                                reason = "发起人或部门缺失";
                                break;
                            }
                            SysDept dept = deptMapper.selectById(su.getDeptId());
                            if (dept == null || dept.getLeaderUserId() == null) {
                                reason = "部门无负责人";
                                break;
                            }
                            SysUser leader = userMapper.selectById(dept.getLeaderUserId());
                            if (leader == null) {
                                reason = "负责人账号不存在";
                                break;
                            }
                            out.put("assignee", leader.getUsername());
                            reason = "START_USER_DEPT_LEADER: " + startUser + " -> " + dept.getName() + " 负责人 " + leader.getUsername();
                        }
                        case "FORM_USER" -> {
                            // 正解（M11）：监听器在引擎命令事务内读不到未提交的发起表单变量，只入队；
                            // 事务提交后由 FormUserDispatchJob 回查变量并指派（重试超限 DEAD）。
                            String var = row.path("param").asText("");
                            if (var.isBlank()) {
                                reason = "FORM_USER 缺表单字段参数";
                                break;
                            }
                            reason = queueFormUser(engine, pid, key, var)
                                    ? "FORM_USER 已入延后派单队列（字段 " + var + "，事务提交后指派）"
                                    : "FORM_USER 队列已含该节点，等待调度";
                        }
                        default -> reason = "策略[" + strategy + "]暂不支持运行时解析";
                    }
                }
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("派单解析异常: {}", e.getMessage());
            reason = "解析异常: " + e.getMessage();
        }
        out.put("reason", reason);
        record("ASSIGN", engine, pid, key, rawBody, reason);
        return out;
    }

    /**
     * 入队去重：同实例同节点已有 PENDING 不重复排队；返回是否新入队。
     */
    private boolean queueFormUser(String engine, String pid, String key, String var) {
        Long dup = deferredMapper.selectCount(new QueryWrapper<BpmDeferredAssign>()
                .eq("engine", engine).eq("process_instance_id", pid).eq("activity_id", key).eq("status", "PENDING"));
        if (dup != null && dup > 0) return false;
        BpmDeferredAssign row = new BpmDeferredAssign();
        row.setEngine(engine);
        row.setProcessInstanceId(pid);
        row.setActivityId(key);
        row.setVariableName(var);
        row.setStatus("PENDING");
        row.setRetries(0);
        row.setCreatedAt(LocalDateTime.now());
        row.setUpdatedAt(LocalDateTime.now());
        deferredMapper.insert(row);
        return true;
    }

    public List<BpmHookLog> recent(String engine, String processInstanceId, int limit) {
        QueryWrapper<BpmHookLog> q = new QueryWrapper<>();
        if (engine != null && !engine.isBlank()) q.eq("engine", engine);
        if (processInstanceId != null && !processInstanceId.isBlank()) q.eq("process_instance_id", processInstanceId);
        q.orderByDesc("id").last("limit " + Math.min(Math.max(limit, 1), 200));
        return hookLogMapper.selectList(q);
    }

    private JsonNode parse(String rawBody) {
        try {
            return json.readTree(rawBody);
        } catch (Exception e) {
            throw new BizException("Hook 载荷非 JSON");
        }
    }

    private static String text(JsonNode b, String field) {
        return b != null && b.hasNonNull(field) ? b.get(field).asText() : null;
    }

    /**
     * 留痕是旁路：表未建/写失败只 WARN，绝不能拖垮派单/催办主链路（e2e m5b 一轮实证）。
     */
    private void record(String type, String engine, String pid, String activityId, String payload, String result) {
        try {
            BpmHookLog row = new BpmHookLog();
            row.setHookType(type);
            row.setEngine(engine);
            row.setProcessInstanceId(pid);
            row.setActivityId(activityId);
            row.setPayload(payload == null || payload.length() <= 2000 ? payload : payload.substring(0, 2000));
            row.setResult(result);
            row.setCreatedAt(LocalDateTime.now());
            hookLogMapper.insert(row);
        } catch (Exception e) {
            log.warn("bpm_hook_log 留痕失败({}): {}", type, e.getMessage());
        }
    }
}