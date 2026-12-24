package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo;
import cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog;
import cn.axuu.flowkit.admin.model.mapper.BpmInstanceStartLogMapper;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 实例运维与归因（M4b）：工作台发起（记录发起人）、退回（BFS 串行可达校验）、撤回、撤销。
 * 跳转统一走 changeState（ADR-0014：退回/撤回同机制，不开桥接端点）。
 */
@Service
public class InstanceService {
    private static final String BPMN_NS = "http://www.omg.org/spec/BPMN/20100524/MODEL";

    private final java.util.Map<String, EngineGateway> gateways;
    private final ModelService modelService;
    private final TaskService taskService;
    private final NotifyService notify;
    private final BpmInstanceStartLogMapper startLogMapper;
    private final cn.axuu.flowkit.admin.security.DataScopeService dataScope;
    private final cn.axuu.flowkit.admin.model.mapper.BpmHookLogMapper hookLogMapper;
    private final CustomFormService customForms;
    private final cn.axuu.flowkit.admin.open.AdminOpenController adminOpen;

    public InstanceService(List<EngineGateway> gatewayList, ModelService modelService, TaskService taskService,
                           NotifyService notify, BpmInstanceStartLogMapper startLogMapper,
                           cn.axuu.flowkit.admin.security.DataScopeService dataScope,
                           cn.axuu.flowkit.admin.model.mapper.BpmHookLogMapper hookLogMapper,
                           CustomFormService customForms,
                           cn.axuu.flowkit.admin.open.AdminOpenController adminOpen) {
        this.gateways = gatewayList.stream().collect(java.util.stream.Collectors.toMap(EngineGateway::engine, g -> g));
        this.modelService = modelService;
        this.taskService = taskService;
        this.notify = notify;
        this.startLogMapper = startLogMapper;
        this.dataScope = dataScope;
        this.hookLogMapper = hookLogMapper;
        this.customForms = customForms;
        this.adminOpen = adminOpen;
    }

    /**
     * 工作台发起：若发起的是该引擎绑定的「接入审批流程」，自动转调 POST /api/open/access-applications 写入 open_access_apply 并在审批通过后自动发码；其余走引擎直启 + 本地归因日志。
     */
    public JsonNode start(String engine, String definitionId, String businessKey,
                          Map<String, Object> variables, String startUser) {
        BpmDefinitionInfo snap = modelService.snapshotOf(definitionId);
        if (snap == null) throw new BizException("该定义不是 admin 部署的快照");
        Map<String, Object> vars = new LinkedHashMap<>(variables == null ? Map.of() : variables);
        String bk = businessKey;

        String boundAccessKey = adminOpen.boundAccessProcessKey(engine);
        if (boundAccessKey != null && boundAccessKey.equals(snap.getFlowKey())) {
            Map<String, Object> req = new LinkedHashMap<>();
            req.put("systemCode", trimStr(vars.get("systemCode")));
            req.put("systemName", trimStr(vars.get("systemName")));
            req.put("clients", splitToList(vars.get("clients")));
            req.put("actions", splitToList(vars.get("actions")));
            req.put("reason", trimStr(vars.get("reason")));
            String owner = trimStr(vars.get("owner"));
            req.put("owner", owner != null ? owner : startUser);
            req.put("callbackUrl", trimStr(vars.get("callbackUrl")));
            req.put("env", trimStr(vars.get("env")));
            req.put("tenantId", trimStr(vars.get("tenantId")));
            JsonNode applied = adminOpen.submitAccessApplication(engine, req);
            String pid = applied == null ? null : applied.path("processInstanceId").asText(null);
            String applyNo = applied == null ? null : applied.path("applyNo").asText(null);
            if (applyNo != null && !applyNo.isBlank()) bk = applyNo;
            if (pid != null) {
                BpmInstanceStartLog log = new BpmInstanceStartLog();
                log.setEngine(engine);
                log.setProcessInstanceId(pid);
                log.setDefinitionId(definitionId);
                log.setFlowKey(snap.getFlowKey());
                log.setProcessName(snap.getName());
                log.setBusinessKey(bk);
                log.setStartUser(startUser);
                startLogMapper.insert(log);
            }
            var out = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
            if (pid != null) out.put("id", pid);
            if (applyNo != null) out.put("applyNo", applyNo);
            out.put("status", applied == null ? "PENDING" : applied.path("status").asText("PENDING"));
            return out;
        }

        if (customForms.isCustom(snap)) {
            CustomFormService.PreparedStart prepared = customForms.prepareStart(snap, startUser, businessKey, vars);
            if (prepared.businessKey() != null && !prepared.businessKey().isBlank()) bk = prepared.businessKey();
            if (prepared.variables() != null) vars.putAll(prepared.variables());
        }
        vars.put("_flowkit_start_by", startUser);
        JsonNode inst = gateway(engine).startInstance(definitionId, bk, vars);
        String pid = inst == null ? null : inst.path("id").asText(null);
        if (pid != null) {
            BpmInstanceStartLog log = new BpmInstanceStartLog();
            log.setEngine(engine);
            log.setProcessInstanceId(pid);
            log.setDefinitionId(definitionId);
            log.setFlowKey(snap.getFlowKey());
            log.setProcessName(snap.getName());
            log.setBusinessKey(bk);
            log.setStartUser(startUser);
            startLogMapper.insert(log);
            customForms.afterStart(snap, startUser, bk, pid);
        }
        return inst;
    }

    private static String trimStr(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }

    private static List<String> splitToList(Object raw) {
        if (raw == null) return List.of();
        List<String> out = new ArrayList<>();
        if (raw instanceof java.util.Collection<?> col) {
            for (Object x : col) {
                String s = trimStr(x);
                if (s != null) out.add(s);
            }
            return out;
        }
        for (String part : String.valueOf(raw).split("[,;\\s\\n]+")) {
            String s = part.trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    /**
     * 查询当前用户发起的流程分页列表，并实时回填各实例在引擎侧的运行状态（RUNNING / COMPLETED / CANCELLED）。
     */
    public Page<BpmInstanceStartLog> mine(String username, int page, int size) {
        Page<BpmInstanceStartLog> p = startLogMapper.selectPage(new Page<>(page, size),
                new QueryWrapper<BpmInstanceStartLog>().eq("start_user", username).orderByDesc("id"));
        if (p.getRecords() != null) {
            for (BpmInstanceStartLog row : p.getRecords()) {
                row.setStatus(queryInstanceStatus(row.getEngine(), row.getProcessInstanceId()));
            }
        }
        return p;
    }

    private String queryInstanceStatus(String engine, String pid) {
        if (engine == null || pid == null || pid.isBlank()) return "UNKNOWN";
        EngineGateway gw = gateways.get(engine);
        if (gw == null) return "UNKNOWN";
        try {
            return resolveInstanceStatus(gw.historicInstance(pid));
        } catch (Exception ignored) {
            return "UNKNOWN";
        }
    }

    /** 统一归一 Camunda / Flowable 历史实例状态：RUNNING（运行中）、CANCELLED（已撤销）、COMPLETED（已完结）。 */
    private static String resolveInstanceStatus(JsonNode hist) {
        if (hist == null || hist.isNull() || hist.isMissingNode()) return "UNKNOWN";
        String endTime = hist.path("endTime").isNull() ? null : hist.path("endTime").asText(null);
        if (endTime == null || endTime.isBlank()) return "RUNNING";
        String state = hist.path("state").isNull() ? "" : hist.path("state").asText("");
        String deleteReason = hist.path("deleteReason").isNull() ? "" : hist.path("deleteReason").asText("");
        if ("EXTERNALLY_TERMINATED".equalsIgnoreCase(state)
                || "INTERNALLY_TERMINATED".equalsIgnoreCase(state)
                || !deleteReason.isBlank()) {
            return "CANCELLED";
        }
        return "COMPLETED";
    }

    /**
     * 可退回节点：沿 sequenceFlow 可顺序到达当前节点的上游 userTask（结合实例历史轨迹过滤未走过的分支）。
     */
    public List<Map<String, String>> returnableNodes(String engine, String taskId) {
        EngineGateway gw = gateway(engine);
        JsonNode t = gw.task(taskId);
        if (t == null || t.path("processInstanceId").isMissingNode() || t.path("processInstanceId").isNull()) {
            throw new BizException("任务不存在或已办结");
        }
        String pid = t.path("processInstanceId").asText();
        String currentKey = t.path("taskDefinitionKey").asText();
        BpmDefinitionInfo snap = modelService.snapshotOf(t.path("processDefinitionId").asText());
        if (snap == null || snap.getModelXml() == null) {
            throw new BizException("找不到部署快照，无法计算可退回节点");
        }
        List<Map<String, String>> upstream = upstreamUserTasks(snap.getModelXml(), currentKey);
        if (upstream.isEmpty()) return List.of();
        Set<String> completed = completedActivityIds(gw, pid);
        if (completed == null) return upstream;
        return upstream.stream().filter(n -> completed.contains(n.get("key"))).toList();
    }

    private List<Map<String, String>> upstreamUserTasks(String xml, String currentKey) {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            Document doc = dbf.newDocumentBuilder()
                    .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            Map<String, String> userTasks = new LinkedHashMap<>();
            NodeList tasks = doc.getElementsByTagNameNS(BPMN_NS, "userTask");
            for (int i = 0; i < tasks.getLength(); i++) {
                Element el = (Element) tasks.item(i);
                String id = el.getAttribute("id");
                if (id == null || id.isBlank()) continue;
                String name = el.getAttribute("name");
                userTasks.put(id, (name == null || name.isBlank()) ? id : name);
            }
            Map<String, List<String>> rev = new LinkedHashMap<>();
            NodeList flows = doc.getElementsByTagNameNS(BPMN_NS, "sequenceFlow");
            for (int i = 0; i < flows.getLength(); i++) {
                Element f = (Element) flows.item(i);
                rev.computeIfAbsent(f.getAttribute("targetRef"), k -> new ArrayList<>()).add(f.getAttribute("sourceRef"));
            }
            Set<String> seen = new HashSet<>();
            List<String> queue = new ArrayList<>();
            seen.add(currentKey);
            queue.add(currentKey);
            for (int idx = 0; idx < queue.size(); idx++) {
                String cur = queue.get(idx);
                for (String prev : rev.getOrDefault(cur, List.of())) {
                    if (seen.add(prev)) queue.add(prev);
                }
            }
            seen.remove(currentKey);
            List<Map<String, String>> out = new ArrayList<>();
            for (Map.Entry<String, String> e : userTasks.entrySet()) {
                if (!seen.contains(e.getKey())) continue;
                Map<String, String> row = new LinkedHashMap<>();
                row.put("key", e.getKey());
                row.put("name", e.getValue());
                out.add(row);
            }
            return out;
        } catch (Exception e) {
            throw new BizException("解析可退回节点失败: " + e.getMessage());
        }
    }

    private Set<String> completedActivityIds(EngineGateway gw, String pid) {
        try {
            JsonNode trace = gw.activityTrace(pid);
            JsonNode arr = trace == null ? null : (trace.isArray() ? trace : trace.path("data"));
            if (arr == null || !arr.isArray()) return null;
            Set<String> done = new HashSet<>();
            for (JsonNode x : arr) {
                String endTime = x.path("endTime").asText(null);
                String actId = x.path("activityId").asText(null);
                if (actId != null && !actId.isBlank() && endTime != null && !endTime.isBlank()) {
                    done.add(actId);
                }
            }
            return done;
        } catch (Exception e) {
            return null;
        }
    }

    /** 退回：当前任务 -> 目标节点。BFS 校验 target 沿 sequenceFlow 正向可达 current（芋道 isSequentialReachable 简化版）。 */
    /**
     * BI 退回留痕（M17）：RETURN 型 hook_log，退回率/退回清单的数据源。
     */
    public void returnTask(String engine, String taskId, String targetActivityId, String reason, String username) {
        EngineGateway gw = gateway(engine);
        JsonNode t = gw.task(taskId);
        if (t == null || t.path("processInstanceId").isMissingNode()) throw new BizException("任务不存在或已办结");
        String pid = t.path("processInstanceId").asText();
        String currentKey = t.path("taskDefinitionKey").asText();
        if (targetActivityId.equals(currentKey)) throw new BizException("退回目标不能是当前节点");
        BpmDefinitionInfo snap = modelService.snapshotOf(t.path("processDefinitionId").asText());
        if (snap == null || snap.getModelXml() == null) throw new BizException("找不到部署快照，无法校验可达性");
        assertReachable(snap.getModelXml(), targetActivityId, currentKey);
        gw.comment(taskId, "return", "退回至[" + targetActivityId + "]：" + (reason == null ? "" : reason));
        gw.changeState(pid, List.of(currentKey), targetActivityId);
        try { // M17：BI 留痕（旁路化）
            cn.axuu.flowkit.admin.model.entity.BpmHookLog h = new cn.axuu.flowkit.admin.model.entity.BpmHookLog();
            h.setHookType("RETURN");
            h.setEngine(engine);
            h.setProcessInstanceId(pid);
            h.setActivityId(currentKey);
            h.setPayload("{\"from\":\"" + currentKey + "\",\"to\":\"" + targetActivityId + "\",\"by\":\"" + username + "\"}");
            h.setResult("退回至[" + targetActivityId + "]" + (reason == null || reason.isBlank() ? "" : "：" + reason));
            h.setCreatedAt(java.time.LocalDateTime.now());
            hookLogMapper.insert(h);
        } catch (Exception ignore) {
        }
        BpmInstanceStartLog sl = startLogMapper.selectOne(new QueryWrapper<BpmInstanceStartLog>()
                .eq("engine", engine).eq("process_instance_id", pid));
        // 通知目标节点的候选组成员（谁被打回通知谁）；无组信息时兜底通知发起人
        List<String> targets = notify.activityTargets(snap, targetActivityId);
        if (targets.isEmpty() && sl != null) targets.add(sl.getStartUser());
        for (String u : targets) {
            if (u.equals(username)) continue;
            notify.send(u, "bpm_task_assigned", "流程被退回，待你办理",
                    "「" + (sl == null ? pid : sl.getProcessName()) + "」被 " + username + " 从[" + currentKey + "]退回至[" + targetActivityId + "]"
                            + (reason == null || reason.isBlank() ? "" : "，原因：" + reason));
        }
    }

    /**
     * 撤回：我最近办结的节点，若后继无人办理则把令牌搬回来。
     */
    public void withdraw(String engine, String processInstanceId, String username) {
        EngineGateway gw = gateway(engine);
        List<Map<String, Object>> myDone = rows(gw.doneTasks(username, 50)).stream()
                .filter(r -> processInstanceId.equals(r.get("processInstanceId")))
                .sorted((a, b) -> String.valueOf(b.get("endTime")).compareTo(String.valueOf(a.get("endTime"))))
                .toList();
        if (myDone.isEmpty()) throw new BizException("你在该实例上没有已办结任务，无法撤回");
        String myKey = String.valueOf(myDone.get(0).get("taskDefinitionKey"));
        List<Map<String, Object>> open = tasksNow(gw, processInstanceId);
        if (open.isEmpty()) throw new BizException("流程已结束或无在办任务，无法撤回");
        for (Map<String, Object> o : open) {
            if (o.get("assignee") != null && !String.valueOf(o.get("assignee")).isEmpty()) {
                throw new BizException("后继任务已有人办理/认领，不能撤回");
            }
        }
        String openKey = String.valueOf(open.get(0).get("taskDefinitionKey"));
        if (openKey.equals(myKey)) throw new BizException("当前在办节点就是你办过的节点，无需撤回");
        BpmDefinitionInfo snap = modelService.snapshotOf(String.valueOf(open.get(0).get("processDefinitionId")));
        if (snap != null && snap.getModelXml() != null) assertReachable(snap.getModelXml(), myKey, openKey);
        gw.changeState(processInstanceId, open.stream().map(o -> String.valueOf(o.get("taskDefinitionKey"))).toList(), myKey);
        notify.send(username, "bpm_process_reject", "任务已撤回", "你在流程 " + processInstanceId + " 提交的节点 [" + myKey + "] 已被本人撤回重办");
    }

    /**
     * 撤销：发起人终止在途实例（先校验实例仍在运行，避免对已办结/已撤销实例调用引擎返回 404；原因留痕走站内信 + 引擎历史删除记录）。
     */
    public void cancel(String engine, String processInstanceId, String reason, cn.axuu.flowkit.admin.security.LoginPrincipal p) {
        String username = p.username();
        EngineGateway gw = gateway(engine);
        if (gw.instance(processInstanceId) == null) {
            throw new BizException("该流程实例已办结或已撤销，无需重复撤销");
        }
        try {
            List<Map<String, Object>> open = tasksNow(gw, processInstanceId);
            for (Map<String, Object> o : open) {
                gw.comment(String.valueOf(o.get("taskId")), "cancel", "实例被撤销：" + (reason == null ? "" : reason));
            }
        } catch (Exception ignore) { /* 无在办任务时跳过评论 */ }
        gw.terminateInstance(processInstanceId, reason);
        BpmInstanceStartLog log = startLogMapper.selectOne(new QueryWrapper<BpmInstanceStartLog>()
                .eq("engine", engine).eq("process_instance_id", processInstanceId));
        if (log != null && !log.getStartUser().equals(username)) {
            notify.send(log.getStartUser(), "bpm_process_reject", "流程已撤销",
                    "你发起的流程被 " + username + " 撤销：" + (reason == null ? "" : reason));
        }
    }

    /**
     * 从退回后新生成的在办任务上读候选组/候选用户（flowable 任务响应自带；camunda 缺字段则空，走发起人兜底）。
     */
    private List<String> taskGroups(EngineGateway gw, String pid, String activityId) {
        List<String> groups = new ArrayList<>();
        for (Map<String, Object> o : tasksNow(gw, pid)) {
            if (!activityId.equals(o.get("taskDefinitionKey"))) continue;
            JsonNode arr = gw.tasksOf(pid);
            JsonNode list = arr != null && arr.isArray() ? arr : (arr != null ? arr.path("data") : null);
            if (list == null) break;
            for (JsonNode x : list) {
                if (!activityId.equals(x.path("taskDefinitionKey").asText())) continue;
                x.path("candidateGroups").forEach(g -> groups.add(g.asText()));
                x.path("candidateUsers").forEach(g -> groups.add("USER:" + g.asText()));
            }
            break;
        }
        return groups;
    }

    private List<Map<String, Object>> tasksNow(EngineGateway gw, String pid) {

        List<Map<String, Object>> out = new ArrayList<>();
        JsonNode n = gw.tasksOf(pid);
        JsonNode arr = n != null && n.isArray() ? n : (n != null ? n.path("data") : null);
        if (arr != null && arr.isArray()) for (JsonNode x : arr) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("taskId", x.path("id").asText());
            m.put("taskDefinitionKey", x.path("taskDefinitionKey").asText());
            m.put("assignee", x.path("assignee").isNull() ? null : x.path("assignee").asText());
            m.put("processDefinitionId", x.path("processDefinitionId").asText());
            out.add(m);
        }
        return out;
    }

    private List<Map<String, Object>> rows(JsonNode n) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (n == null) return out;
        JsonNode arr = n.isArray() ? n : n.path("data");
        if (!arr.isArray()) return out;
        for (JsonNode x : arr) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("processInstanceId", x.path("processInstanceId").asText(null));
            m.put("taskDefinitionKey", x.path("taskDefinitionKey").asText(null));
            m.put("endTime", x.path("endTime").asText(null));
            out.add(m);
        }
        return out;
    }

    /**
     * target 沿顺序流正向可达 current 才允许退回/撤回（并行分支防御，简化为路径存在性）。
     */
    private void assertReachable(String xml, String from, String to) {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            Document doc = dbf.newDocumentBuilder()
                    .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            Map<String, List<String>> edges = new LinkedHashMap<>();
            NodeList flows = doc.getElementsByTagNameNS(BPMN_NS, "sequenceFlow");
            for (int i = 0; i < flows.getLength(); i++) {
                Element f = (Element) flows.item(i);
                edges.computeIfAbsent(f.getAttribute("sourceRef"), k -> new ArrayList<>()).add(f.getAttribute("targetRef"));
            }
            Set<String> seen = new HashSet<>();
            List<String> stack = new ArrayList<>();
            stack.add(from);
            while (!stack.isEmpty()) {
                String cur = stack.remove(stack.size() - 1);
                if (cur.equals(to)) return;
                if (!seen.add(cur)) continue;
                for (String nx : edges.getOrDefault(cur, List.of())) stack.add(nx);
            }
            throw new BizException("目标节点[" + from + "]沿顺序流不可达当前节点[" + to + "]，禁止跳转（并行分支保护）");
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("可达性校验失败: " + e.getMessage());
        }
    }

    private EngineGateway gateway(String engine) {
        EngineGateway gw = gateways.get(engine);
        if (gw == null) throw new BizException("未知引擎: " + engine);
        return gw;
    }
    // ================= M5 实例运维（迁移/变量/轨迹） =================

    /**
     * 实例详情归一：flowable 字段 processDefinitionId / camunda 字段 definitionId（7.1/7.24 实证方言差）。
     */
    private static String instDefinitionId(JsonNode inst) {
        String id = inst.path("processDefinitionId").asText(null);
        return id != null ? id : inst.path("definitionId").asText(null);
    }

    /**
     * 实例列表分页（支持 all / running / finished，含运行中与已完结）：窗口取数→关键字/数据范围过滤→排序→切片；按实例 ID 精确搜索时兜底直查引擎历史。
     */
    public Map<String, Object> running(String engine, cn.axuu.flowkit.admin.security.LoginPrincipal p, int page, int size, String keyword) {
        return running(engine, p, page, size, keyword, "all");
    }

    public Map<String, Object> running(String engine, cn.axuu.flowkit.admin.security.LoginPrincipal p, int page, int size, String keyword, String status) {
        final int cap = 500;
        int window = cap + 1;
        java.util.Set<String> visible = dataScope.visibleStartUsers(p); // null=ALL 不限制
        java.util.Set<String> participatedPids = visible == null ? null : dataScope.participatedInstanceIds(p, engine);
        EngineGateway gw = gateway(engine);
        String st = (status == null || status.isBlank()) ? "all" : status.trim().toLowerCase();
        JsonNode n = gw.historicInstances(window, st);
        JsonNode arr = n == null ? null : (n.isArray() ? n : n.path("data"));
        boolean truncated = arr != null && arr.isArray() && arr.size() >= window;
        String kwRaw = keyword == null ? null : keyword.trim();
        String kw = (kwRaw == null || kwRaw.isEmpty()) ? null : kwRaw.toLowerCase();
        Map<String, String> defNameCache = new java.util.HashMap<>();
        Set<String> seenIds = new HashSet<>();
        List<Map<String, Object>> out = new ArrayList<>();
        if (arr != null && arr.isArray()) {
            for (JsonNode x : arr) {
                Map<String, Object> m = normalizeInstanceRow(engine, x, defNameCache, visible, participatedPids, kw);
                if (m != null && seenIds.add(String.valueOf(m.get("processInstanceId")))) {
                    out.add(m);
                }
            }
        }
        // 精确按实例 ID 搜索时若不在最近 500 条窗口内，直接按 ID 反查引擎历史表兜底
        if (kwRaw != null && !kwRaw.isEmpty() && !seenIds.contains(kwRaw)) {
            try {
                JsonNode single = gw.historicInstance(kwRaw);
                if (single != null && !single.isMissingNode() && !single.path("id").isMissingNode()) {
                    boolean isRunning = single.path("endTime").isNull() || single.path("endTime").asText("").isBlank();
                    boolean matchStatus = "all".equals(st)
                            || ("running".equals(st) && isRunning)
                            || ("finished".equals(st) && !isRunning);
                    if (matchStatus) {
                        Map<String, Object> m = normalizeInstanceRow(engine, single, defNameCache, visible, participatedPids, kw);
                        if (m != null && seenIds.add(String.valueOf(m.get("processInstanceId")))) {
                            out.add(m);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        out.sort((a, b) -> String.valueOf(b.getOrDefault("startTime", "")).compareTo(String.valueOf(a.getOrDefault("startTime", ""))));
        int from = Math.max(0, (page - 1) * size);
        int to = Math.min(from + size, out.size());
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("records", from >= out.size() ? List.of() : new ArrayList<>(out.subList(from, to)));
        resp.put("total", out.size());
        resp.put("truncated", truncated);
        resp.put("window", cap);
        return resp;
    }

    private Map<String, Object> normalizeInstanceRow(String engine, JsonNode x, Map<String, String> defNameCache,
                                                     Set<String> visible, Set<String> participatedPids, String kw) {
        String pid = x.path("id").asText(null);
        if (pid == null || pid.isBlank()) return null;
        String defId = instDefinitionId(x);
        String endTime = x.path("endTime").isNull() ? null : x.path("endTime").asText(null);
        boolean isRunning = endTime == null || endTime.isBlank();
        String state = x.path("state").asText(null);
        boolean suspended = "SUSPENDED".equalsIgnoreCase(state)
                || x.path("isSuspended").asBoolean(x.path("suspended").asBoolean(false));
        BpmInstanceStartLog log = startLogMapper.selectOne(new QueryWrapper<BpmInstanceStartLog>()
                .eq("engine", engine).eq("process_instance_id", pid));
        String su = (log != null && log.getStartUser() != null && !log.getStartUser().isBlank())
                ? log.getStartUser()
                : (x.path("startUserId").isNull() ? null : x.path("startUserId").asText(null));
        if (visible != null) {
            boolean isInitiator = su != null && visible.contains(su);
            boolean isParticipant = participatedPids != null && participatedPids.contains(pid);
            if (!isInitiator && !isParticipant) return null;
        }

        String name = x.path("processDefinitionName").isNull() ? null : x.path("processDefinitionName").asText(null);
        if ((name == null || name.isBlank()) && !x.path("name").isNull()) name = x.path("name").asText(null);
        if ((name == null || name.isBlank()) && log != null) name = log.getProcessName();
        if ((name == null || name.isBlank()) && defId != null && !defId.isBlank()) {
            name = defNameCache.computeIfAbsent(defId, id -> {
                BpmDefinitionInfo snap = modelService.snapshotOf(id);
                return snap != null && snap.getName() != null ? snap.getName() : "";
            });
            if (name.isEmpty()) name = defId.contains(":") ? defId.substring(0, defId.indexOf(':')) : defId;
        }
        String bk = x.path("businessKey").isNull() ? null : x.path("businessKey").asText(null);
        if (kw != null) {
            String hay = ((name == null ? "" : name) + " " + pid + " " + (bk == null ? "" : bk)).toLowerCase();
            if (!hay.contains(kw)) return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("processInstanceId", pid);
        m.put("definitionId", defId);
        m.put("businessKey", bk);
        m.put("name", name);
        m.put("startTime", x.path("startTime").isNull() ? null : x.path("startTime").asText(null));
        m.put("endTime", endTime);
        m.put("running", isRunning);
        m.put("status", resolveInstanceStatus(x));
        m.put("suspended", suspended);
        m.put("startUser", su);
        return m;
    }

    /**
     * 历史轨迹：活动实例（时间正序）+ 意见 + 运行态标记；两边活动字段同名，注释/评论形态在此归一。
     */
    public Map<String, Object> trace(String engine, String processInstanceId, cn.axuu.flowkit.admin.security.LoginPrincipal p) {
        dataScope.assertInstanceVisible(p, engine, processInstanceId);
        EngineGateway gw = gateway(engine);
        JsonNode inst = gw.instance(processInstanceId);
        List<Map<String, Object>> acts = new ArrayList<>();
        JsonNode trace = gw.activityTrace(processInstanceId);
        JsonNode arr = trace == null ? null : (trace.isArray() ? trace : trace.path("data"));
        if (arr != null && arr.isArray()) for (JsonNode x : arr) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("activityId", x.path("activityId").asText(null));
            m.put("activityName", x.path("activityName").asText(null));
            m.put("activityType", x.path("activityType").asText(null));
            m.put("assignee", x.path("assignee").asText(null));
            m.put("startTime", x.path("startTime").asText(null));
            m.put("endTime", x.path("endTime").asText(null));
            m.put("durationInMillis", x.path("durationInMillis").asLong(0));
            m.put("taskId", x.path("taskId").asText(null));
            acts.add(m);
        }
        acts.sort(java.util.Comparator.comparing(m -> String.valueOf(m.get("startTime"))));
        List<Map<String, Object>> cms = new ArrayList<>();
        JsonNode c = gw.processComments(processInstanceId);
        JsonNode carr = c == null ? null : (c.isArray() ? c : c.path("data"));
        if (carr != null && carr.isArray()) for (JsonNode x : carr) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", x.path("type").asText(null));
            m.put("message", x.hasNonNull("fullMessage") ? x.path("fullMessage").asText() : x.path("message").asText(null));
            m.put("user", x.path("userId").asText(null));
            m.put("time", x.path("time").asText(null));
            cms.add(m);
        }
        BpmInstanceStartLog log = startLogMapper.selectOne(new QueryWrapper<BpmInstanceStartLog>()
                .eq("engine", engine).eq("process_instance_id", processInstanceId));
        JsonNode hist = inst != null ? null : gw.historicInstance(processInstanceId);
        String defId = inst != null ? instDefinitionId(inst)
                : (log != null && log.getDefinitionId() != null ? log.getDefinitionId()
                : (hist != null ? instDefinitionId(hist) : null));
        String startUser = (log != null && log.getStartUser() != null) ? log.getStartUser()
                : (hist != null && !hist.path("startUserId").isNull() ? hist.path("startUserId").asText(null) : null);
        String procName = (log != null && log.getProcessName() != null) ? log.getProcessName()
                : (hist != null && !hist.path("processDefinitionName").isNull() ? hist.path("processDefinitionName").asText(null) : null);
        if ((procName == null || procName.isBlank()) && defId != null) {
            BpmDefinitionInfo snap = modelService.snapshotOf(defId);
            if (snap != null) procName = snap.getName();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("running", inst != null);
        out.put("definitionId", defId);
        out.put("startUser", startUser);
        out.put("processName", procName);
        out.put("activities", acts);
        out.put("comments", cms);
        return out;
    }

    /**
     * 只读实例变量（详情抽屉）：运行中读 runtime，已完结自动降级读 history。
     */
    public JsonNode variables(String engine, String processInstanceId, cn.axuu.flowkit.admin.security.LoginPrincipal p) {
        if (noPid(processInstanceId))
            return com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode(); // 独立任务无实例上下文：空变量表，绝不打引擎（M11 办理 500 实证）
        dataScope.assertInstanceVisible(p, engine, processInstanceId);
        EngineGateway gw = gateway(engine);
        if (gw.instance(processInstanceId) == null) {
            return gw.historyVariables(processInstanceId);
        }
        return gw.instanceVariables(processInstanceId);
    }

    /**
     * 改流程变量（保存后回读，供表单/调试面板直接展示新值）。
     */
    public JsonNode setVariables(String engine, String processInstanceId, Map<String, Object> vars, cn.axuu.flowkit.admin.security.LoginPrincipal p) {
        requirePid(processInstanceId);
        dataScope.assertInstanceVisible(p, engine, processInstanceId);
        EngineGateway gw = gateway(engine);
        if (gw.instance(processInstanceId) == null)
            throw new BizException("实例不在运行中或不存在（变量修改仅支持在办实例）");
        if (vars == null || vars.isEmpty()) throw new BizException("没有要修改的变量");
        gw.upsertInstanceVariables(processInstanceId, vars);
        return gw.instanceVariables(processInstanceId);
    }

    public JsonNode removeVariable(String engine, String processInstanceId, String name, cn.axuu.flowkit.admin.security.LoginPrincipal p) {
        requirePid(processInstanceId);
        dataScope.assertInstanceVisible(p, engine, processInstanceId);
        EngineGateway gw = gateway(engine);
        if (gw.instance(processInstanceId) == null) throw new BizException("实例不在运行中或不存在");
        gw.deleteInstanceVariable(processInstanceId, name);
        return gw.instanceVariables(processInstanceId);
    }

    private static boolean noPid(String pid) {
        return pid == null || pid.isBlank() || "null".equals(pid);
    }

    private static void requirePid(String pid) {
        if (noPid(pid)) throw new BizException("该任务不关联流程实例（独立任务），不支持变量操作");
    }

    /**
     * 迁移前置校验：双方都是 admin 快照、同 flowKey、目标属于该引擎且有 XML。
     */
    private BpmDefinitionInfo[] assertMigrationPair(String engine, String srcDef, String tgtDef) {
        BpmDefinitionInfo src = modelService.snapshotOf(srcDef);
        BpmDefinitionInfo tgt = modelService.snapshotOf(tgtDef);
        if (src == null || tgt == null)
            throw new BizException("迁移仅支持 admin 部署的定义（bpm_process_definition_info 快照存在）");
        if (src.getFlowKey() == null || !src.getFlowKey().equals(tgt.getFlowKey()))
            throw new BizException("只能迁移同一流程 key 的版本（" + src.getFlowKey() + " → " + tgt.getFlowKey() + "）");
        if (!engine.equals(tgt.getEngine())) throw new BizException("目标定义不属于该引擎");
        if (tgt.getModelXml() == null) throw new BizException("目标定义快照缺 XML");
        return new BpmDefinitionInfo[]{src, tgt};
    }

    /**
     * 迁移预览：camunda 用引擎 generate 指令；flowable 无 REST → 本地 BPMN 同名 diff。unmappedCurrentActivities 非空即需要人工映射。
     */
    public Map<String, Object> migrationPreview(String engine, String processInstanceId, String targetDefinitionId, cn.axuu.flowkit.admin.security.LoginPrincipal p) {
        dataScope.assertInstanceVisible(p, engine, processInstanceId);
        EngineGateway gw = gateway(engine);
        JsonNode inst = gw.instance(processInstanceId);
        if (inst == null) throw new BizException("实例不在运行中，无法迁移");
        String srcDef = instDefinitionId(inst);
        assertMigrationPair(engine, srcDef, targetDefinitionId);
        List<String> current = tasksNow(gw, processInstanceId).stream()
                .map(t -> String.valueOf(t.get("taskDefinitionKey"))).distinct().toList();
        List<Map<String, Object>> proposed = new ArrayList<>();
        Set<String> covered = new HashSet<>();
        JsonNode plan = gw.migrationGenerate(srcDef, targetDefinitionId);
        if (plan != null && plan.path("instructions").isArray()) {
            for (JsonNode ins : plan.path("instructions")) {
                String to = ins.path("targetActivityIds").path(0).asText(null);
                for (JsonNode s : ins.path("sourceActivityIds")) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("from", s.asText());
                    row.put("to", to);
                    row.put("current", current.contains(s.asText()));
                    proposed.add(row);
                    if (to != null) covered.add(s.asText());
                }
            }
        } else {
            Set<String> srcIds = flowElementIds(srcXmlOf(srcDef));
            Set<String> tgtIds = flowElementIds(modelService.snapshotOf(targetDefinitionId).getModelXml());
            for (String s : srcIds) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("from", s);
                row.put("to", tgtIds.contains(s) ? s : null);
                row.put("current", current.contains(s));
                proposed.add(row);
                if (row.get("to") != null) covered.add(s);
            }
        }
        List<String> blocked = new ArrayList<>();
        for (String c : current) if (!covered.contains(c)) blocked.add(c);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("engine", engine);
        out.put("mode", plan != null ? "engine-generated" : "local-diff");
        out.put("sourceDefinitionId", srcDef);
        out.put("targetDefinitionId", targetDefinitionId);
        out.put("currentActivities", current);
        out.put("mappings", proposed);
        out.put("unmappedCurrentActivities", blocked);
        return out;
    }

    private String srcXmlOf(String srcDef) {
        BpmDefinitionInfo snap = modelService.snapshotOf(srcDef);
        if (snap == null || snap.getModelXml() == null) throw new BizException("源定义快照缺 XML");
        return snap.getModelXml();
    }

    /**
     * 执行迁移：预览 + 显式映射全量覆盖当前活动才放行（防迁完卡死）；成功后站内信通知发起人。
     */
    public void migrate(String engine, String processInstanceId, String targetDefinitionId,
                        List<Map<String, String>> mappings, cn.axuu.flowkit.admin.security.LoginPrincipal p) {
        String username = p.username();
        EngineGateway gw = gateway(engine);
        Map<String, Object> preview = migrationPreview(engine, processInstanceId, targetDefinitionId, p);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) preview.get("mappings");
        Set<String> covered = new HashSet<>();
        for (Map<String, Object> r : rows) if (r.get("to") != null) covered.add(String.valueOf(r.get("from")));
        @SuppressWarnings("unchecked")
        List<String> current = (List<String>) preview.get("currentActivities");
        Set<String> tgtIds = flowElementIds(modelService.snapshotOf(targetDefinitionId).getModelXml());
        List<Map<String, String>> effective = new ArrayList<>();
        if (mappings != null) for (Map<String, String> m : mappings) {
            if (m.get("from") == null || m.get("to") == null) throw new BizException("映射项缺 from/to");
            if (!tgtIds.contains(m.get("to"))) throw new BizException("目标节点[" + m.get("to") + "]不在新版本模型中");
            effective.add(Map.of("from", m.get("from"), "to", m.get("to")));
            covered.add(m.get("from"));
        }
        for (String c : current)
            if (!covered.contains(c))
                throw new BizException("在办节点[" + c + "]未被映射覆盖，拒绝迁移（防实例卡死）");
        gw.migrateInstance(processInstanceId, String.valueOf(preview.get("sourceDefinitionId")), targetDefinitionId, effective);
        BpmInstanceStartLog log = startLogMapper.selectOne(new QueryWrapper<BpmInstanceStartLog>()
                .eq("engine", engine).eq("process_instance_id", processInstanceId));
        notify.send(log == null ? username : log.getStartUser(), "bpm_process_migrate", "流程已迁移版本",
                "你的流程实例已由 " + username + " 迁移至新版本（定义 " + targetDefinitionId + "）");
    }

    /**
     * 流程内全部带 id 的活动节点（迁移映射候选集；排除连线）。
     */
    private Set<String> flowElementIds(String xml) {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            Set<String> ids = new java.util.LinkedHashSet<>();
            NodeList procs = doc.getElementsByTagNameNS(BPMN_NS, "process");
            for (int i = 0; i < procs.getLength(); i++) {
                NodeList kids = procs.item(i).getChildNodes();
                for (int j = 0; j < kids.getLength(); j++) {
                    if (kids.item(j) instanceof Element el && !"sequenceFlow".equals(el.getLocalName())) {
                        String id = el.getAttribute("id");
                        if (!id.isEmpty()) ids.add(id);
                    }
                }
            }
            return ids;
        } catch (Exception e) {
            throw new BizException("模型 XML 解析失败: " + e.getMessage());
        }
    }
}