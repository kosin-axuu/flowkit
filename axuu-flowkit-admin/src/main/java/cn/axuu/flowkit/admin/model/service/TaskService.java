package cn.axuu.flowkit.admin.model.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 任务工作台服务（M4a）：双引擎聚合 + 归一化（flowable 的 {data:[..]} 与 camunda 的裸数组在此抹平）。
 * 候选查询 user/组两个维度分别取再合并去重（camunda 组合语义是 AND，不能同传）。
 */
@Service
public class TaskService {
    private final Map<String, EngineGateway> gateways;
    private final ModelService modelService;
    private final NotifyService notifyService;
    private final cn.axuu.flowkit.admin.model.mapper.BpmInstanceStartLogMapper startLogMapper;
    private final SignService signService;
    private final CcService ccService;
    private final FieldPermService fieldPerms;
    private final CustomFormService customForms;

    public TaskService(List<EngineGateway> gatewayList, ModelService modelService, NotifyService notifyService,
                       cn.axuu.flowkit.admin.model.mapper.BpmInstanceStartLogMapper startLogMapper,
                       SignService signService, CcService ccService, FieldPermService fieldPerms,
                       CustomFormService customForms) {
        this.gateways = gatewayList.stream().collect(java.util.stream.Collectors.toMap(EngineGateway::engine, g -> g));
        this.modelService = modelService;
        this.notifyService = notifyService;
        this.startLogMapper = startLogMapper;
        this.signService = signService;
        this.ccService = ccService;
        this.fieldPerms = fieldPerms;
        this.customForms = customForms;
    }

    /** 催办：assignee 有则发本人，否则展开候选组全员（芋道重复催办语义的单发版）。 */
    public int urge(String engine, String taskId, String fromUser) {
        EngineGateway gw = gateway(engine);
        JsonNode t = gw.task(taskId);
        if (t == null) throw new BizException("任务不存在");
        java.util.List<String> targets = new java.util.ArrayList<>();
        String assignee = t.path("assignee").asText(null);
        if (assignee != null && !assignee.isBlank()) targets.add(assignee);
        else {
            cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo snap = modelService.snapshotOf(t.path("processDefinitionId").asText());
            targets.addAll(notifyService.activityTargets(snap, t.path("taskDefinitionKey").asText()));
        }
        java.util.Set<String> uniq = new java.util.LinkedHashSet<>(targets);
        uniq.removeIf(s -> s == null || s.isBlank() || s.equals(fromUser));
        for (String u : uniq) {
            notifyService.send(u, "bpm_task_urge", "催办提醒",
                    fromUser + " 催办任务「" + t.path("name").asText(taskId) + "」，请尽快办理");
        }
        return uniq.size();
    }

    public List<String> groupsFor(Set<String> roleCodes, Long deptId) {
        List<String> groups = new ArrayList<>(roleCodes);
        if (deptId != null) groups.add(Constants.GROUP_DEPT_PREFIX + deptId);
        return groups;
    }

    /** 取数窗口（固定，不随页码变化）：todo/done/started 要跨引擎多子查询合并去重（待办还要隐藏前加签父任务），不能用引擎原生 offset；窗口若随 page*size 增长，合并后 total 会随翻页抖动。策略=每源取最近 WINDOW_CAP+1 条→合并→排序→切片，+1 为截断探测位。 */
    private static final int WINDOW_CAP = 500;

    /** 统一分页信封：records/total/truncated/window。total=窗口内合并后条数（未截断时精确；截断时仅覆盖最近 WINDOW_CAP 条，前端需提示缩小范围）。 */
    private Map<String, Object> pageEnvelope(List<Map<String, Object>> rows, int page, int size, boolean truncated) {
        int from = Math.max(0, (page - 1) * size);
        int to = Math.min(from + size, rows.size());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("records", from >= rows.size() ? List.of() : new ArrayList<>(rows.subList(from, to)));
        out.put("total", rows.size());
        out.put("truncated", truncated);
        out.put("window", WINDOW_CAP);
        return out;
    }

    private int arrSize(JsonNode node) {
        return unwrapArrayNode(node).size();
    }

    public Map<String, Object> todo(String username, List<String> groups, int page, int size) {
        return todo(username, groups, false, page, size);
    }

    /**
     * 查询待办任务列表：超管（{@code allTasks=true}）可查看双引擎全量在办任务；普通用户仅查看指派给自己或候选含自己的任务。
     */
    public Map<String, Object> todo(String username, List<String> groups, boolean allTasks, int page, int size) {
        int window = WINDOW_CAP + 1;
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        boolean truncated = false;
        for (EngineGateway gw : gateways.values()) {
            if (allTasks) {
                JsonNode all = gw.allActiveTasks(window);
                collect(byKey, gw.engine(), all);
                truncated |= arrSize(all) >= window;
            } else {
                JsonNode cand = gw.candidateTasks(username, groups, window);
                JsonNode asg = gw.assignedTasks(username, window);
                collect(byKey, gw.engine(), cand);
                collect(byKey, gw.engine(), asg);
                // Camunda 的 candidate 是 user+group 子查询拼接，达窗只说明"疑似截断"——提示性判断，宁可保守
                truncated |= arrSize(cand) >= window || arrSize(asg) >= window;
            }
        }
        List<Map<String, Object>> out = new ArrayList<>(byKey.values());
        // 前加签进行中的父任务隐藏（子任务优先，防绕过）
        out.removeIf(m -> signService.pendingParentIds(String.valueOf(m.get("engine"))).contains(String.valueOf(m.get("taskId"))));
        out.sort(Comparator.comparing(m -> String.valueOf(m.getOrDefault("createTime", "")), Comparator.reverseOrder()));
        Map<String, Object> env = pageEnvelope(out, page, size, truncated);
        List<Map<String, Object>> pageRecords = (List<Map<String, Object>>) env.get("records");
        enrichProcessNames(pageRecords);
        enrichHandlers(pageRecords);
        return env;
    }

    public Map<String, Object> done(String username, int page, int size) {
        int window = WINDOW_CAP + 1;
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        boolean truncated = false;
        for (EngineGateway gw : gateways.values()) {
            JsonNode n = gw.doneTasks(username, window);
            collect(byKey, gw.engine(), n);
            truncated |= arrSize(n) >= window;
        }
        List<Map<String, Object>> out = new ArrayList<>(byKey.values());
        out.sort(Comparator.comparing(m -> String.valueOf(m.getOrDefault("endTime", "")), Comparator.reverseOrder()));
        Map<String, Object> env = pageEnvelope(out, page, size, truncated);
        List<Map<String, Object>> pageRecords = (List<Map<String, Object>>) env.get("records");
        enrichProcessNames(pageRecords);
        enrichHandlers(pageRecords);
        return env;
    }

    private void enrichProcessNames(List<Map<String, Object>> records) {
        if (records == null || records.isEmpty()) return;
        Map<String, String> defNameCache = new java.util.HashMap<>();
        for (Map<String, Object> row : records) {
            String defId = row.get("processDefinitionId") == null ? null : String.valueOf(row.get("processDefinitionId"));
            String name = null;
            if (defId != null && !defId.isBlank()) {
                name = defNameCache.computeIfAbsent(defId, id -> {
                    BpmDefinitionInfo snap = modelService.snapshotOf(id);
                    if (snap != null && snap.getName() != null && !snap.getName().isBlank()) return snap.getName();
                    return "";
                });
                if (name.isEmpty()) name = null;
            }
            if (name == null) {
                String pid = row.get("processInstanceId") == null ? null : String.valueOf(row.get("processInstanceId"));
                String eng = row.get("engine") == null ? null : String.valueOf(row.get("engine"));
                if (pid != null && eng != null) {
                    var log = startLogMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog>()
                            .eq("engine", eng).eq("process_instance_id", pid));
                    if (log != null && log.getProcessName() != null && !log.getProcessName().isBlank()) {
                        name = log.getProcessName();
                    }
                }
            }
            if (name == null && defId != null && defId.contains(":")) {
                name = defId.substring(0, defId.indexOf(':'));
            }
            row.put("processName", name);
        }
    }

    /**
     * 为当前页待办任务补全处理人列表（handlers）：
     * <ul>
     *   <li>已指派 assignee 时直接展示本人；</li>
     *   <li>未指派（或存在多人候选/候选组）时查询引擎 identity-links，按去重保序返回全部候选人与候选组（格式 {@code 组:xxx}）。</li>
     * </ul>
     */
    private void enrichHandlers(List<Map<String, Object>> records) {
        if (records == null || records.isEmpty()) return;
        for (Map<String, Object> row : records) {
            java.util.Set<String> handlers = new java.util.LinkedHashSet<>();
            String assignee = row.get("assignee") == null ? null : String.valueOf(row.get("assignee")).trim();
            if (assignee != null && !assignee.isEmpty()) {
                handlers.add(assignee);
            } else {
                String eng = row.get("engine") == null ? null : String.valueOf(row.get("engine"));
                String tid = row.get("taskId") == null ? null : String.valueOf(row.get("taskId"));
                EngineGateway gw = eng == null ? null : gateways.get(eng);
                if (gw != null && tid != null && !tid.isBlank()) {
                    JsonNode links = gw.taskIdentityLinks(tid);
                    for (JsonNode l : unwrapArrayNode(links)) {
                        String type = l.path("type").asText("");
                        if (!"candidate".equalsIgnoreCase(type) && !"assignee".equalsIgnoreCase(type)) continue;
                        String u = firstText(l, "userId", "user");
                        String g = firstText(l, "groupId", "group");
                        if (u != null) handlers.add(u);
                        if (g != null) handlers.add("组:" + g);
                    }
                }
                if (handlers.isEmpty()) {
                    String owner = row.get("owner") == null ? null : String.valueOf(row.get("owner")).trim();
                    if (owner != null && !owner.isEmpty()) handlers.add(owner);
                }
            }
            row.put("handlers", new ArrayList<>(handlers));
        }
    }

    private static String firstText(JsonNode node, String... fields) {
        if (node == null || node.isNull() || node.isMissingNode()) return null;
        for (String f : fields) {
            JsonNode v = node.path(f);
            if (!v.isMissingNode() && !v.isNull()) {
                String s = v.asText("").trim();
                if (!s.isEmpty() && !"null".equalsIgnoreCase(s)) return s;
            }
        }
        return null;
    }

    public Map<String, Object> started(String username, int page, int size) {
        int window = WINDOW_CAP + 1;
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        boolean truncated = false;
        for (EngineGateway gw : gateways.values()) {
            JsonNode n = gw.startedInstances(username, window);
            collect(byKey, gw.engine(), n);
            truncated |= arrSize(n) >= window;
        }
        List<Map<String, Object>> out = new ArrayList<>(byKey.values());
        out.sort(Comparator.comparing(m -> String.valueOf(m.getOrDefault("startTime", "")), Comparator.reverseOrder()));
        return pageEnvelope(out, page, size, truncated);
    }

    /** 任务详情：task + 运行变量 + 意见 + 部署快照里的表单（版本自洽的渲染契约）。 */
    public Map<String, Object> detail(String engine, String taskId) {
        return detail(engine, taskId, null);
    }

    public Map<String, Object> detail(String engine, String taskId, String username) {
        EngineGateway gw = gateway(engine);
        JsonNode t = gw.task(taskId);
        if (t == null || t.path("id").isMissingNode() || t.path("id").asText().isEmpty()) {
            throw new BizException("任务不存在: " + taskId);
        }
        String pid = t.path("processInstanceId").asText();
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("task", t);
        try { resp.put("variables", unwrapMap(gw.instanceVariables(pid))); } catch (Exception e) { resp.put("variables", Map.of()); }
        try { resp.put("comments", unwrapArray(gw.processComments(pid))); } catch (Exception e) { resp.put("comments", List.of()); }
        String defId = t.path("processDefinitionId").asText(null);
        if (defId != null) {
            BpmDefinitionInfo snap = modelService.snapshotOf(defId);
            if (snap != null) {
                resp.put("formId", snap.getFormId());
                resp.put("formType", snap.getFormType() == null ? Constants.FORM_NORMAL : snap.getFormType());
                resp.put("formAdapterCode", snap.getFormAdapterCode());
                resp.put("formConf", snap.getFormConf());
                resp.put("formFields", snap.getFormFields());
                resp.put("modelKey", snap.getFlowKey());
                resp.put("fieldPerms", snap.getFieldPerms());
                if (customForms.isCustom(snap)) {
                    String bk = customForms.resolveBusinessKey(engine, pid);
                    Map<String, Object> tf = customForms.taskForm(snap, username, pid, bk, t.path("taskDefinitionKey").asText(null));
                    resp.put("formFields", tf.get("fields"));
                    resp.put("formValues", tf.get("values"));
                    resp.put("formReadonly", tf.getOrDefault("readonly", true));
                }
            }
        }
        return resp;
    }

    public void claim(String engine, String taskId, String username) { gateway(engine).claim(taskId, username); }
    public void unclaim(String engine, String taskId) { gateway(engine).unclaim(taskId); }
    public void transfer(String engine, String taskId, String to) { gateway(engine).transfer(taskId, to); }
    /** 委派：camunda 语义 delegate 只改 delegationState 不置 assignee，先认领再委派（owner=委派人，被委派人办完 resolve 归还）。 */
    public void delegate(String engine, String taskId, String from, String to) {
        EngineGateway gw = gateway(engine);
        gw.claim(taskId, from);
        gw.delegate(taskId, to);
    }
    /** resolve：camunda 需 body assignee=owner；引擎无 owner 时回落调用者。 */
    public void resolve(String engine, String taskId, String username) { gateway(engine).resolve(taskId, username); }

    /** 办结：先落意见再 complete（任务消失后 comment 就挂不上去了）；随后通知发起人审批结果。 */
    public void complete(String engine, String taskId, String username, String message, Map<String, Object> variables) {
        complete(engine, taskId, username, message, variables, null);
    }

    /**
     * 办结并可选动态指定下一节点处理人：通过 {@code _flowkit_next_assignees} 变量交由目标引擎的全局 {@code TASK_CREATED} 钩子立即指派下一节点。
     */
    public void complete(String engine, String taskId, String username, String message,
                         Map<String, Object> variables, Object nextAssignees) {
        // 后加签拦截：父任务必须等加签子任务全终态（settleParent 会代办结）
        if (signService.isAfterPending(engine, taskId)) throw new BizException("该任务存在未办完的后加签子任务，请先处理加签");
        EngineGateway gw = gateway(engine);
        if (message != null && !message.isBlank()) gw.comment(taskId, "approve", message);
        JsonNode before = gw.task(taskId);
        String pid = before == null ? null : before.path("processInstanceId").asText(null);
        String defId = before == null ? null : before.path("processDefinitionId").asText(null);
        String actId = before == null ? null : before.path("taskDefinitionKey").asText(null);
        BpmDefinitionInfo snap = defId == null ? null : modelService.snapshotOf(defId);
        if (customForms.isCustom(snap)) {
            String bk = customForms.resolveBusinessKey(engine, pid);
            variables = customForms.beforeComplete(snap, username, pid, bk, actId, variables);
        } else {
            // M14：服务端字段权限裁剪/必填校验（防绕过，前端渲染只是体验）
            variables = fieldPerms.applyToSubmit(defId, actId, variables);
        }
        String nextCsv = normalizeAssigneesCsv(nextAssignees);
        Map<String, Object> submitVars = variables == null ? new LinkedHashMap<>() : new LinkedHashMap<>(variables);
        if (nextCsv != null) {
            submitVars.put("_flowkit_next_assignees", nextCsv);
        }
        gw.complete(taskId, username, submitVars);
        if (customForms.isCustom(snap)) {
            String bk = customForms.resolveBusinessKey(engine, pid);
            customForms.afterComplete(snap, username, pid, bk, actId, variables);
        }
        signService.onSubTaskCompleted(engine, taskId, username); // 若是加签子任务 -> 触发父任务恢复/代收办结
        cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog startLog = pid == null ? null
                : startLogMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog>()
                        .eq("engine", engine).eq("process_instance_id", pid));
        if (startLog != null && !startLog.getStartUser().equals(username)) {
            boolean rejected = variables != null && Boolean.FALSE.equals(variables.get("approved"));
            notifyService.send(startLog.getStartUser(), rejected ? "bpm_process_reject" : "bpm_process_approve",
                    rejected ? "审批驳回" : "审批进展",
                    "你发起的「" + startLog.getProcessName() + "」节点由 " + username + " 办结"
                            + (message == null || message.isBlank() ? "" : "，意见：" + message));
        }
        // 办结时抄送（M13）：cc 配置读快照 XML，旁路化不拖垮办结（M5b 铁律）
        if (pid != null && before != null) {
            ccService.onTaskCompleted(engine, pid, before.path("processDefinitionId").asText(null),
                    before.path("taskDefinitionKey").asText(null), before.path("name").asText(""), username);
        }
    }

    public JsonNode rawTasks(String engine, String processInstanceId) { return gateway(engine).tasksOf(processInstanceId); }

    /** 查询指定实例当前所有在办任务（供实例运维抽屉查看并按需转办/改派处理人）。 */
    public List<Map<String, Object>> activeTasksOf(String engine, String processInstanceId) {
        Map<String, Map<String, Object>> acc = new LinkedHashMap<>();
        collect(acc, engine, gateway(engine).tasksOf(processInstanceId));
        return new ArrayList<>(acc.values());
    }

    private static String normalizeAssigneesCsv(Object raw) {
        if (raw == null) return null;
        List<String> tokens = new ArrayList<>();
        if (raw instanceof java.util.Collection<?> col) {
            for (Object item : col) {
                if (item == null) continue;
                String s = String.valueOf(item).trim();
                if (!s.isEmpty()) tokens.add(s);
            }
        } else {
            for (String part : String.valueOf(raw).split(",")) {
                String s = part.trim();
                if (!s.isEmpty()) tokens.add(s);
            }
        }
        return tokens.isEmpty() ? null : String.join(",", tokens);
    }

    private EngineGateway gateway(String engine) {
        EngineGateway gw = gateways.get(engine);
        if (gw == null) throw new BizException("未知引擎: " + engine);
        return gw;
    }

    private void collect(Map<String, Map<String, Object>> acc, String engine, JsonNode node) {
        for (JsonNode n : unwrapArrayNode(node)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("engine", engine);
            row.put("taskId", n.path("id").asText());
            row.put("name", n.path("name").asText(null));
            row.put("processInstanceId", n.path("processInstanceId").asText(null));
            row.put("processDefinitionId", n.path("processDefinitionId").asText(null));
            row.put("assignee", firstText(n, "assignee"));
            row.put("owner", firstText(n, "owner"));
            // Flowable 返回 createTime，Camunda 7 返回 created，历史任务返回 startTime
            row.put("createTime", firstText(n, "createTime", "created", "startTime"));
            row.put("endTime", firstText(n, "endTime"));
            row.put("durationInMillis", n.path("durationInMillis").asText(null));
            row.put("taskDefinitionKey", n.path("taskDefinitionKey").asText(n.path("taskDefinitionKey").asText(null)));
            row.put("claimable", n.path("assignee").isNull() || n.path("assignee").asText("").isEmpty());
            acc.putIfAbsent(engine + ":" + row.get("taskId"), row);
        }
    }

    private List<JsonNode> unwrapArrayNode(JsonNode node) {
        List<JsonNode> list = new ArrayList<>();
        if (node == null) return list;
        JsonNode arr = node.isArray() ? node : node.path("data");
        if (arr.isArray()) arr.forEach(list::add);
        return list;
    }

    private List<Map<String, Object>> unwrapArray(JsonNode node) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (JsonNode n : unwrapArrayNode(node)) {
            Map<String, Object> m = new LinkedHashMap<>();
            n.fieldNames().forEachRemaining(f -> m.put(f, n.path(f).asText()));
            out.add(m);
        }
        return out;
    }

    private Map<String, Object> unwrapMap(JsonNode node) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (JsonNode n : unwrapArrayNode(node)) {
            // flowable: {name, value, type}; camunda: 同形
            out.put(n.path("name").asText(), n.has("value") ? n.get("value").asText() : n.path("value").asText());
        }
        return out;
    }
}
