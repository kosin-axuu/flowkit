package cn.axuu.flowkit.camunda.open.service;

import cn.axuu.flowkit.camunda.open.dto.OpenRequests;
import cn.axuu.flowkit.camunda.open.engine.OpenBpmnHelper;
import cn.axuu.flowkit.camunda.open.engine.OpenEngineAdapter;
import cn.axuu.flowkit.camunda.open.engine.OpenTaskAssignPlugin;
import cn.axuu.flowkit.camunda.open.org.OpenOrgRouter;
import cn.axuu.flowkit.camunda.open.org.OrgDirectoryProvider;
import cn.axuu.flowkit.camunda.open.security.OpenContext;
import cn.axuu.flowkit.camunda.open.security.OpenOrgMode;
import cn.axuu.flowkit.camunda.open.store.OpenStore;
import cn.axuu.flowkit.camunda.common.BizException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 引擎本地开放运行服务：直调本引擎 Java API，按 (systemCode, env) 隔离，含加签状态机与办结回调。
 */
@Service
public class OpenRuntimeService {
    private static final Logger log = LoggerFactory.getLogger(OpenRuntimeService.class);

    private final OpenStore store;
    private final OpenEngineAdapter engine;
    private final OpenOrgRouter orgRouter;
    private final ObjectMapper json;
    private final RestClient http;
    private final ExecutorService notifyExecutor;
    private OpenRuntimeService self;

    @Value("${flowkit.open.tenant-fallback-public:false}")
    private boolean tenantFallbackPublic;

    public OpenRuntimeService(OpenStore store, OpenEngineAdapter engine, OpenOrgRouter orgRouter, ObjectMapper json) {
        this.store = store;
        this.engine = engine;
        this.orgRouter = orgRouter;
        this.json = json;
        this.http = OpenAccessService.buildHttp();
        this.notifyExecutor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "camunda-open-notify");
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    public void shutdown() {
        notifyExecutor.shutdownNow();
    }

    @Autowired
    public void setSelf(@Lazy OpenRuntimeService self) {
        this.self = self;
    }

    // ================= 实例 =================

    public Object start(String idemKey, Map<String, Object> body) {
        OpenContext ctx = OpenContext.get();
        String bk = str(body == null ? null : body.get("businessKey"));
        OpenContext.markBusinessKey(bk);
        if (idemKey != null) idemKey = idemKey.trim();
        if (idemKey != null && idemKey.length() > 64) idemKey = idemKey.substring(0, 64);
        if (idemKey != null && !idemKey.isBlank()) {
            String cached = store.findIdem(ctx.grantId, idemKey);
            if (cached != null) {
                try {
                    return json.readValue(cached, Map.class);
                } catch (Exception ignored) {
                    return cached;
                }
            }
        }
        String processKey = str(body == null ? null : body.get("processKey"));
        if (processKey == null || bk == null) throw new BizException("processKey、businessKey 必填");
        String callbackUrl = str(body.get("callbackUrl"));
        if (callbackUrl != null && !(callbackUrl.startsWith("http://") || callbackUrl.startsWith("https://"))) {
            throw new BizException("callbackUrl 只能是 http 或 https");
        }
        if (callbackUrl == null) callbackUrl = str(ctx.callbackUrl);

        OpenEngineAdapter.DefInfo def = engine.latestActiveDef(processKey, ctx.tenantId);
        if (def == null && ctx.tenantId != null && tenantFallbackPublic) {
            def = engine.latestActiveDef(processKey, null);
        }
        if (def == null) {
            throw new BizException(ctx.tenantId == null
                    ? "流程未发布或已挂起: " + processKey
                    : "租户[" + ctx.tenantId + "]下未找到已发布且激活的流程: " + processKey);
        }

        Map<String, Object> vars = new LinkedHashMap<>(mapArg(body.get("variables")));
        Map<String, Object> nodeAssignees = new LinkedHashMap<>(mapArg(body.get("nodeAssignees")));
        if (vars.get(OpenTaskAssignPlugin.VAR_NODE_ASSIGNEES) instanceof Map<?, ?> varNa) {
            Map<String, Object> merged = new LinkedHashMap<>(mapArg(varNa));
            merged.putAll(nodeAssignees);
            nodeAssignees = merged;
        }
        if (!nodeAssignees.isEmpty()) {
            vars.put(OpenTaskAssignPlugin.VAR_NODE_ASSIGNEES, nodeAssignees);
        }

        String startDeptCode = null;
        if (useOrgDirectory(ctx)) {
            OrgDirectoryProvider directory = orgRouter.resolve(ctx);
            directory.assertUserValid(ctx.tenantId, ctx.operator, "发起流程");
            startDeptCode = directory.resolveUserDept(ctx.tenantId, ctx.operator);
            if (startDeptCode != null) vars.put("_flowkit_start_dept", startDeptCode);
            String deptLeader = directory.resolveActiveDeptLeader(ctx.tenantId, ctx.operator);
            if (deptLeader != null) vars.put("_flowkit_start_dept_leader", deptLeader);
            if (orgRouter.shouldValidateOnStart()) {
                directory.assertNodeAssigneesValid(ctx.tenantId, nodeAssignees, "启动预校验 nodeAssignees");
                validateBpmnAssigneeVarsOnStart(ctx.tenantId, def.id(), vars, ctx.orgMode);
            }
        } else if (vars.get("_flowkit_start_dept") != null) {
            startDeptCode = str(vars.get("_flowkit_start_dept"));
        }

        vars.put("_flowkit_start_by", ctx.operator);
        vars.put("_flowkit_system", ctx.systemCode);
        vars.put("_flowkit_org_mode", ctx.orgMode.name());
        if (ctx.tenantId != null) vars.put("_flowkit_tenant", ctx.tenantId);
        OpenEngineAdapter.StartedInfo started = engine.startProcess(def.id(), bk, vars);
        store.insertBizInstance(ctx.grantId, ctx.systemCode, ctx.env, ctx.tenantId, started.processInstanceId(),
                processKey, def.name(), bk, ctx.operator, startDeptCode, callbackUrl);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("engine", engine.engineName());
        out.put("tenantId", ctx.tenantId);
        out.put("processKey", processKey);
        out.put("businessKey", bk);
        out.put("processInstanceId", started.processInstanceId());
        out.put("definitionId", def.id());
        if (idemKey != null && !idemKey.isBlank()) {
            try {
                store.saveIdem(ctx.grantId, idemKey, json.writeValueAsString(out));
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    public List<Map<String, Object>> byBusinessKey(String businessKey) {
        if (businessKey == null || businessKey.isBlank()) throw new BizException("businessKey 必填");
        String bk = businessKey.trim();
        OpenContext ctx = OpenContext.get();
        OpenContext.markBusinessKey(bk);
        List<Map<String, Object>> rows = store.listBizBySystemAndBk(ctx.systemCode, ctx.env, bk);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            if (!isVisibleByDataScope(r, ctx)) continue;
            out.add(toBizSummary(r));
        }
        return out;
    }

    /** 按当前操作人数据权限分页查询开放业务实例（{@code managed} 模式下按数据权限 + 参与关系过滤）。 */
    public Map<String, Object> pageVisibleInstances(int page, int size, String status, String businessKey) {
        OpenContext ctx = OpenContext.get();
        int p = Math.max(1, page);
        int s = Math.max(1, Math.min(200, size));
        List<Map<String, Object>> all = store.listBizBySystemEnv(ctx.systemCode, ctx.env, status, businessKey, 1000);
        List<Map<String, Object>> visible = new ArrayList<>();
        for (Map<String, Object> r : all) {
            if (isVisibleByDataScope(r, ctx)) visible.add(toBizSummary(r));
        }
        int total = visible.size();
        int from = Math.min((p - 1) * s, total);
        int to = Math.min(from + s, total);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("records", visible.subList(from, to));
        out.put("total", total);
        out.put("current", p);
        out.put("size", s);
        return out;
    }

    private Map<String, Object> toBizSummary(Map<String, Object> r) {
        String pid = str(r.get("processInstanceId"));
        boolean running = "RUNNING".equals(r.get("status")) && engine.isInstanceRunning(pid);
        List<Map<String, Object>> currentNodes = new ArrayList<>();
        if (running) {
            for (Map<String, Object> t : engine.tasksOfInstance(pid)) {
                Map<String, Object> n = new LinkedHashMap<>();
                n.put("taskId", t.get("taskId"));
                n.put("key", t.get("taskDefinitionKey"));
                n.put("name", t.get("name"));
                n.put("assignee", t.get("assignee"));
                currentNodes.add(n);
            }
        }
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("engine", engine.engineName());
        item.put("tenantId", r.get("tenantId"));
        item.put("processInstanceId", pid);
        item.put("processKey", r.get("processKey"));
        item.put("processName", r.get("processName"));
        item.put("businessKey", r.get("businessKey"));
        item.put("startUser", r.get("startUser"));
        item.put("startDeptCode", r.get("startDeptCode"));
        item.put("running", running);
        item.put("status", r.get("status"));
        item.put("approved", r.get("approved") == null ? null : ((Number) r.get("approved")).intValue() == 1);
        item.put("currentNodes", currentNodes);
        item.put("callbackStatus", r.get("callbackStatus"));
        item.put("finishedAt", r.get("finishedAt"));
        item.put("createdAt", r.get("createdAt"));
        return item;
    }

    public List<Map<String, Object>> tasksOf(String pid) {
        Map<String, Object> biz = assertOwnedInstance(pid);
        String bk = str(biz.get("businessKey"));
        return engine.tasksOfInstance(pid).stream().peek(t -> t.put("businessKey", bk)).toList();
    }

    public List<Map<String, Object>> tasksByBusinessKey(String businessKey) {
        if (businessKey == null || businessKey.isBlank()) throw new BizException("businessKey 必填");
        String bk = businessKey.trim();
        OpenContext ctx = OpenContext.get();
        OpenContext.markBusinessKey(bk);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : store.listBizBySystemAndBk(ctx.systemCode, ctx.env, bk)) {
            if (!"RUNNING".equals(r.get("status"))) continue;
            String pid = str(r.get("processInstanceId"));
            for (Map<String, Object> t : engine.tasksOfInstance(pid)) {
                t.put("businessKey", bk);
                out.add(t);
            }
        }
        return out;
    }

    public Map<String, Object> trace(String pid) {
        Map<String, Object> biz = assertOwnedInstance(pid);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("running", engine.isInstanceRunning(pid));
        out.put("processInstanceId", pid);
        out.put("businessKey", biz.get("businessKey"));
        out.put("processName", biz.get("processName"));
        out.put("startUser", biz.get("startUser"));
        out.put("activities", engine.activityTrace(pid));
        out.put("comments", engine.comments(pid));
        return out;
    }

    public Map<String, Object> getVariables(String pid) {
        assertOwnedInstance(pid);
        Map<String, Object> raw = engine.isInstanceRunning(pid)
                ? engine.runtimeVariables(pid)
                : engine.historyVariables(pid);
        return cleanVars(raw);
    }

    public Map<String, Object> setVariables(String pid, Map<String, Object> body) {
        assertOwnedInstance(pid);
        if (!engine.isInstanceRunning(pid)) throw new BizException("实例已办结，不能修改变量");
        Map<String, Object> vars = mapArg(body != null && body.containsKey("variables") ? body.get("variables") : body);
        if (vars.isEmpty()) throw new BizException("没有要修改的变量");
        OpenContext vctx = OpenContext.get();
        if (useOrgDirectory(vctx)
                && vars.get(OpenTaskAssignPlugin.VAR_NODE_ASSIGNEES) instanceof Map<?, ?> na) {
            orgRouter.resolve(vctx).assertNodeAssigneesValid(vctx.tenantId, mapArg(na), "修改变量 nodeAssignees");
        }
        engine.setVariables(pid, vars);
        return cleanVars(engine.runtimeVariables(pid));
    }

    @Transactional
    public void withdraw(String pid) {
        Map<String, Object> biz = assertOwnedInstance(pid);
        String op = OpenContext.get().operator;
        List<Map<String, Object>> myDone = engine.doneTasks(op, 100).stream()
                .filter(t -> pid.equals(t.get("processInstanceId"))).toList();
        if (myDone.isEmpty()) throw new BizException("你在该实例上没有已办结任务，无法撤回");
        String myKey = str(myDone.get(0).get("taskDefinitionKey"));
        List<Map<String, Object>> open = engine.tasksOfInstance(pid);
        if (open.isEmpty()) throw new BizException("流程已结束或无在办任务，无法撤回");
        for (Map<String, Object> o : open) {
            if (str(o.get("assignee")) != null) throw new BizException("后继任务已有人认领或办理，不能撤回");
        }
        String openKey = str(open.get(0).get("taskDefinitionKey"));
        if (myKey.equals(openKey)) throw new BizException("当前在办节点就是你办过的节点，无需撤回");
        String defId = str(open.get(0).get("processDefinitionId"));
        if (defId != null) OpenBpmnHelper.assertReachable(engine.modelXml(defId), myKey, openKey);
        List<String> cancelKeys = open.stream().map(o -> str(o.get("taskDefinitionKey"))).distinct().toList();
        engine.moveActivityState(pid, cancelKeys, myKey);
        dispatchNotifyCallback(biz, op, List.of(op), "bpm_process_withdraw", "任务已撤回",
                "节点[" + myKey + "]已被本人撤回重办");
    }

    /**
     * 管理员运维撤销（仅 /api/open/admin 调用，不暴露给普通业务系统）。
     */
    @Transactional
    public void adminCancel(String pid, String reason) {
        if (!engine.isInstanceRunning(pid)) throw new BizException("实例不存在或已结束");
        engine.deleteInstance(pid, reason == null ? "管理员撤销" : reason);
        Map<String, Object> biz = store.findBizByPid(pid);
        if (biz != null && "RUNNING".equals(biz.get("status"))) {
            String cbStatus = str(biz.get("callbackUrl")) == null ? "NONE" : null;
            store.finishBiz(((Number) biz.get("id")).longValue(), "COMPLETED", 0, cbStatus);
        }
    }

    // ================= 任务 =================

    public List<Map<String, Object>> todo(String businessKey) {
        OpenContext ctx = OpenContext.get();
        OrgDirectoryProvider directory = useOrgDirectory(ctx) ? orgRouter.resolve(ctx) : null;
        List<String> groups = directory != null
                ? directory.resolveUserGroups(ctx.tenantId, ctx.operator)
                : engine.userGroups(ctx.operator);
        Set<String> hiddenParents = store.pendingSignParentIds();
        Map<String, Map<String, Object>> bizCache = new HashMap<>();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> t : engine.todoTasks(ctx.operator, groups)) {
            if (hiddenParents.contains(str(t.get("taskId")))) continue;
            String pid = resolveTaskPid(t);
            if (pid == null) continue;
            Map<String, Object> biz = bizCache.computeIfAbsent(pid, store::findBizByPid);
            if (!isOwned(biz, ctx)) continue;
            String bk = str(biz.get("businessKey"));
            if (businessKey != null && !businessKey.isBlank() && !businessKey.trim().equals(bk)) continue;
            t.put("processInstanceId", pid);
            t.put("businessKey", bk);
            t.put("processKey", biz.get("processKey"));
            t.put("processName", biz.get("processName"));
            out.add(t);
        }
        return out;
    }

    public List<Map<String, Object>> done(String businessKey) {
        OpenContext ctx = OpenContext.get();
        Map<String, Map<String, Object>> bizCache = new HashMap<>();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> t : engine.doneTasks(ctx.operator, 200)) {
            String pid = resolveTaskPid(t);
            if (pid == null) continue;
            Map<String, Object> biz = bizCache.computeIfAbsent(pid, store::findBizByPid);
            if (!isOwned(biz, ctx)) continue;
            String bk = str(biz.get("businessKey"));
            if (businessKey != null && !businessKey.isBlank() && !businessKey.trim().equals(bk)) continue;
            t.put("processInstanceId", pid);
            t.put("businessKey", bk);
            t.put("processKey", biz.get("processKey"));
            t.put("processName", biz.get("processName"));
            out.add(t);
        }
        return out;
    }

    public void claim(String taskId) {
        assertOwnedTask(taskId);
        engine.claim(taskId, OpenContext.get().operator);
    }

    public void unclaim(String taskId) {
        assertOwnedTask(taskId);
        engine.unclaim(taskId);
    }

    @Transactional
    public void complete(String taskId, Map<String, Object> body) {
        TaskRef ref = assertOwnedTask(taskId);
        if (store.isAfterSignPending(taskId))
            throw new BizException("当前任务存在未完成的后加签子任务，请等待加签人办理");
        OpenContext ctx = OpenContext.get();
        String op = ctx.operator;
        String message = body == null ? null : str(body.get("message"));
        Map<String, Object> vars = new LinkedHashMap<>(mapArg(body == null ? null : body.get("variables")));
        Map<String, Object> nextNodeAssignees = body == null ? Map.of() : mapArg(body.get("nextNodeAssignees"));
        List<String> nextAssignees = body == null ? List.of() : toStringList(body.get("nextAssignees"));
        List<String> ccUsers = (body != null && body.get("ccUsers") instanceof List<?> ccList) ? toStringList(ccList) : List.of();

        if (useOrgDirectory(ctx)) {
            OrgDirectoryProvider directory = orgRouter.resolve(ctx);
            directory.assertNodeAssigneesValid(ctx.tenantId, nextNodeAssignees, "审批动态指定下一节点处理人");
            directory.assertTokensValid(ctx.tenantId, nextAssignees, "审批动态指定下一节点处理人");
            directory.assertTokensValid(ctx.tenantId, ccUsers, "办理抄送");
        }
        if (!nextNodeAssignees.isEmpty() && ref.pid != null) {
            Map<String, Object> runtimeVars = engine.runtimeVariables(ref.pid);
            Map<String, Object> mergedNa = new LinkedHashMap<>(mapArg(runtimeVars.get(OpenTaskAssignPlugin.VAR_NODE_ASSIGNEES)));
            mergedNa.putAll(nextNodeAssignees);
            vars.put(OpenTaskAssignPlugin.VAR_NODE_ASSIGNEES, mergedNa);
            Set<String> overrides = new LinkedHashSet<>();
            if (runtimeVars.get(OpenTaskAssignPlugin.VAR_OVERRIDE_KEYS) instanceof Collection<?> existing) {
                for (Object item : existing) if (item != null) overrides.add(String.valueOf(item));
            }
            overrides.addAll(nextNodeAssignees.keySet());
            vars.put(OpenTaskAssignPlugin.VAR_OVERRIDE_KEYS, new ArrayList<>(overrides));
        }
        if (!nextAssignees.isEmpty()) {
            vars.put(OpenTaskAssignPlugin.VAR_NEXT_ASSIGNEES, nextAssignees);
        }

        if (message != null && ref.pid != null) engine.addComment(taskId, ref.pid, "comment", message, op);
        engine.complete(taskId, op, vars);
        settleSubTaskIfAny(taskId, op);
        if (!ccUsers.isEmpty()) {
            doCc(ref.biz, ccUsers, message);
        }
    }

    public List<Map<String, String>> returnableNodes(String taskId) {
        TaskRef ref = assertOwnedTask(taskId);
        if (ref.task == null) throw new BizException("任务不存在或已办结");
        String currentKey = str(ref.task.get("taskDefinitionKey"));
        String defId = str(ref.task.get("processDefinitionId"));
        if (currentKey == null || defId == null) return List.of();
        List<Map<String, String>> upstream = OpenBpmnHelper.upstreamUserTasks(engine.modelXml(defId), currentKey);
        if (upstream.isEmpty()) return List.of();
        Set<String> completed = new HashSet<>();
        for (Map<String, Object> a : engine.activityTrace(ref.pid)) {
            if (str(a.get("endTime")) != null && str(a.get("activityId")) != null) {
                completed.add(str(a.get("activityId")));
            }
        }
        return upstream.stream().filter(n -> completed.contains(n.get("key"))).toList();
    }

    @Transactional
    public void returnTask(String taskId, Map<String, Object> body) {
        TaskRef ref = assertOwnedTask(taskId);
        if (ref.task == null) throw new BizException("任务不存在或已办结");
        String toKey = str(body == null ? null : body.get("toKey"));
        String reason = str(body == null ? null : body.get("reason"));
        if (toKey == null) throw new BizException("toKey 必填");
        String currentKey = str(ref.task.get("taskDefinitionKey"));
        if (toKey.equals(currentKey)) throw new BizException("退回目标不能是当前节点");
        String defId = str(ref.task.get("processDefinitionId"));
        OpenBpmnHelper.assertReachable(engine.modelXml(defId), toKey, currentKey);
        String op = OpenContext.get().operator;
        engine.addComment(taskId, ref.pid, "return", "退回至[" + toKey + "]" + (reason == null ? "" : "：" + reason), op);
        engine.moveActivityState(ref.pid, List.of(currentKey), toKey);
        String startUser = str(ref.biz.get("startUser"));
        if (startUser != null) {
            dispatchNotifyCallback(ref.biz, op, List.of(startUser), "bpm_task_return", "流程被退回",
                    op + " 将任务从[" + currentKey + "]退回至[" + toKey + "]" + (reason == null ? "" : "，原因：" + reason));
        }
    }

    public void transfer(String taskId, Map<String, Object> body) {
        assertOwnedTask(taskId);
        String to = str(body == null ? null : body.get("to"));
        if (to == null) throw new BizException("目标用户 to 必填");
        OpenContext tctx = OpenContext.get();
        if (useOrgDirectory(tctx)) orgRouter.resolve(tctx).assertUserValid(tctx.tenantId, to, "任务转办");
        engine.setAssignee(taskId, to);
    }

    public void delegate(String taskId, Map<String, Object> body) {
        assertOwnedTask(taskId);
        String to = str(body == null ? null : body.get("to"));
        if (to == null) throw new BizException("目标用户 to 必填");
        OpenContext dctx = OpenContext.get();
        if (useOrgDirectory(dctx)) orgRouter.resolve(dctx).assertUserValid(dctx.tenantId, to, "任务委派");
        engine.delegate(taskId, to);
    }

    public void resolve(String taskId) {
        assertOwnedTask(taskId);
        engine.resolve(taskId);
    }

    public int urge(String taskId) {
        TaskRef ref = assertOwnedTask(taskId);
        if (ref.task == null) throw new BizException("任务不存在或已办结");
        String op = OpenContext.get().operator;
        Set<String> targets = new LinkedHashSet<>();
        String assignee = str(ref.task.get("assignee"));
        if (assignee != null) targets.add(assignee);
        else targets.addAll(engine.taskCandidateUsers(taskId));
        targets.remove(op);
        String name = str(ref.task.get("name"));
        dispatchNotifyCallback(ref.biz, op, targets, "bpm_task_urge", "催办提醒",
                op + " 催办任务「" + (name == null ? taskId : name) + "」，请尽快办理");
        return targets.size();
    }

    @Transactional
    public List<Map<String, Object>> sign(String taskId, Map<String, Object> body) {
        TaskRef ref = assertOwnedTask(taskId);
        if (ref.task == null) throw new BizException("父任务不存在");
        String assignee = str(ref.task.get("assignee"));
        if (assignee == null) throw new BizException("父任务尚未被认领，不能加签");
        String type = str(body == null ? null : body.get("type"));
        if (type == null) type = "before";
        if (!"before".equals(type) && !"after".equals(type)) throw new BizException("type 只能是 before 或 after");
        List<Map<String, Object>> active = store.listActiveSignsByParent(taskId);
        if (!active.isEmpty() && !type.equals(active.get(0).get("signType"))) {
            throw new BizException("前加签与后加签不可混用");
        }
        List<String> users = toStringList(body == null ? null : body.get("users"));
        if (users.isEmpty()) throw new BizException("加签用户 users 不能为空");
        OpenContext sctx = OpenContext.get();
        if (useOrgDirectory(sctx)) orgRouter.resolve(sctx).assertTokensValid(sctx.tenantId, users, "任务加签");
        String reason = str(body.get("reason"));
        String pname = str(ref.task.get("name"));
        if (pname == null) pname = taskId;
        String op = OpenContext.get().operator;
        List<String> createdUsers = new ArrayList<>();
        for (String u : users) {
            if (u.equals(assignee)) continue;
            String subName = ("before".equals(type) ? "[加签-前] " : "[加签-后] ") + pname + "-" + u;
            String subId = engine.createSubTask(subName, u, taskId, reason);
            store.insertSign(ref.pid, taskId, pname, subId, type, assignee, u, reason, op);
            createdUsers.add(u);
        }
        if (createdUsers.isEmpty()) throw new BizException("有效加签人为空（不能加给自己）");
        if ("before".equals(type)) engine.unclaim(taskId);
        dispatchNotifyCallback(ref.biz, op, createdUsers, "bpm_task_sign", "加签待办",
                op + " 邀你会办「" + pname + "」");
        return store.listSignsByParent(taskId);
    }

    @Transactional
    public void signRemove(String subTaskId) {
        Map<String, Object> row = store.findSignBySubTask(subTaskId);
        if (row == null) throw new BizException("加签子任务不存在");
        assertOwnedInstance(str(row.get("processInstanceId")));
        if (!"WAIT".equals(row.get("status"))) throw new BizException("子任务已是终态: " + row.get("status"));
        engine.deleteTask(subTaskId);
        store.updateSignStatus(((Number) row.get("id")).longValue(), "CANCELED");
        settleParentSign(row, OpenContext.get().operator);
    }

    public List<Map<String, Object>> signRows(String taskId) {
        assertOwnedTask(taskId);
        return store.listSignsByParent(taskId);
    }

    public int cc(String pid, Map<String, Object> body) {
        Map<String, Object> biz = assertOwnedInstance(pid);
        List<String> users = toStringList(body == null ? null : body.get("users"));
        if (users.isEmpty()) throw new BizException("抄送用户 users 不能为空");
        OpenContext cctx = OpenContext.get();
        if (useOrgDirectory(cctx)) orgRouter.resolve(cctx).assertTokensValid(cctx.tenantId, users, "流程抄送");
        return doCc(biz, users, str(body.get("reason")));
    }

    private int doCc(Map<String, Object> biz, List<String> users, String reason) {
        String op = OpenContext.get().operator;
        String sys = str(biz.get("systemCode"));
        String env = str(biz.get("env"));
        String pid = str(biz.get("processInstanceId"));
        String bk = str(biz.get("businessKey"));
        String pname = str(biz.get("processName"));
        Set<String> uniqueUsers = new LinkedHashSet<>(users);
        String titleName = pname == null ? pid : pname;
        store.insertCcBatch(sys, env, pid, bk, titleName, uniqueUsers, op, reason);
        dispatchNotifyCallback(biz, op, uniqueUsers, "bpm_process_cc", "抄送通知",
                op + " 向你抄送了「" + titleName + "」");
        return uniqueUsers.size();
    }

    private void settleSubTaskIfAny(String subTaskId, String operator) {
        Map<String, Object> row = store.findSignBySubTask(subTaskId);
        if (row == null) return;
        store.updateSignStatus(((Number) row.get("id")).longValue(), "DONE");
        settleParentSign(row, operator);
    }

    private void settleParentSign(Map<String, Object> row, String operator) {
        String parentId = str(row.get("parentTaskId"));
        if (!store.listActiveSignsByParent(parentId).isEmpty()) return;
        if ("before".equals(row.get("signType"))) {
            String orig = str(row.get("originalAssignee"));
            if (orig != null && engine.task(parentId) != null) engine.setAssignee(parentId, orig);
        } else if ("after".equals(row.get("signType"))) {
            if (engine.task(parentId) != null) engine.complete(parentId, operator, Map.of());
        }
    }

    // ================= 业务流办结轮询与通用回调 =================

    public Map<String, Object> pageInstances(int page, int size, String systemCode, String env, String tenantId, String status, String businessKey) {
        return store.pageBizInstances(page, size, systemCode, env, tenantId, status, businessKey);
    }

    /**
     * 管理员通过原生 Java API 部署 BPMN（支持可选 tenantId，供 /api/open/admin/deploy 调用）。
     */
    public Map<String, Object> adminDeploy(OpenRequests.DeployReq req) {
        if (req == null || req.xml() == null || req.xml().isBlank()) throw new BizException("xml 必填");
        OpenEngineAdapter.DeployInfo info = engine.deploy(req.name(), req.tenantId(), req.resourceName(), req.xml());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("deploymentId", info.deploymentId());
        out.put("definitionId", info.definitionId());
        out.put("version", info.version());
        out.put("tenantId", (req.tenantId() == null || req.tenantId().isBlank()) ? null : req.tenantId().trim());
        return out;
    }

    public void retryInstanceCallback(long id) {
        Map<String, Object> r = store.findBizById(id);
        if (r == null) throw new BizException("业务实例记录不存在");
        if (!"COMPLETED".equals(r.get("status"))) throw new BizException("流程尚未办结，暂无需回调");
        if (str(r.get("callbackUrl")) == null) throw new BizException("该实例未配置回调地址");
        deliverBiz(r);
    }

    public void settlePending() {
        for (Map<String, Object> row : store.listRunningBiz(30)) {
            try {
                self.settleOneBiz(((Number) row.get("id")).longValue());
            } catch (Exception e) {
                log.warn("业务流办结检测跳过 {}: {}", row.get("processInstanceId"), e.getMessage());
            }
        }
        for (Map<String, Object> row : store.listRetryableBiz(20)) {
            deliverBiz(row);
        }
    }

    @Transactional
    public void settleOneBiz(long id) {
        Map<String, Object> r = store.findBizById(id);
        if (r == null || !"RUNNING".equals(r.get("status"))) return;
        String pid = str(r.get("processInstanceId"));
        String created = str(r.get("createdAt"));
        if (created != null && LocalDateTime.parse(created).isAfter(LocalDateTime.now().minusSeconds(5))) return;
        if (engine.isInstanceRunning(pid)) return;
        Boolean approved = OpenAccessService.extractApproved(engine.historyVariables(pid));
        String cbStatus = str(r.get("callbackUrl")) == null ? "NONE" : null;
        store.finishBiz(id, "COMPLETED", approved == null ? null : (approved ? 1 : 0), cbStatus);
    }

    private void deliverBiz(Map<String, Object> r) {
        long id = ((Number) r.get("id")).longValue();
        String url = str(r.get("callbackUrl"));
        int retries = r.get("callbackRetries") == null ? 0 : ((Number) r.get("callbackRetries")).intValue();
        if (url == null) {
            store.updateBizCallback(id, "NONE", retries, null);
            return;
        }
        try {
            String pid = str(r.get("processInstanceId"));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("event", "process.completed");
            body.put("engine", engine.engineName());
            body.put("processKey", r.get("processKey"));
            body.put("processName", r.get("processName"));
            body.put("processInstanceId", pid);
            body.put("businessKey", r.get("businessKey"));
            body.put("systemCode", r.get("systemCode"));
            body.put("env", r.get("env"));
            body.put("tenantId", r.get("tenantId"));
            body.put("startUser", r.get("startUser"));
            body.put("status", r.get("status"));
            body.put("approved", r.get("approved") == null ? null : ((Number) r.get("approved")).intValue() == 1);
            body.put("finishedAt", r.get("finishedAt"));
            body.put("variables", cleanVars(engine.historyVariables(pid)));

            http.post().uri(url).contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(body)).retrieve().toBodilessEntity();
            store.updateBizCallback(id, "OK", retries, null);
        } catch (Exception e) {
            String msg = e.getMessage() == null ? "callback failed" : e.getMessage();
            store.updateBizCallback(id, "FAIL", retries + 1, OpenStore.trunc(msg, 250));
            log.warn("业务流办结回调失败 {}/{}: {}", r.get("systemCode"), r.get("businessKey"), msg);
        }
    }

    // ================= 异步事件通知回调（替代原 open_notify_record 表） =================

    private void dispatchNotifyCallback(Map<String, Object> biz, String operator, Collection<String> receivers,
                                        String notifyType, String title, String content) {
        if (biz == null || receivers == null || receivers.isEmpty()) return;
        String url = str(biz.get("callbackUrl"));
        if (url == null) {
            log.debug("未配置 callbackUrl，跳过通知回调 type={} pid={}", notifyType, biz.get("processInstanceId"));
            return;
        }
        Set<String> cleanReceivers = new LinkedHashSet<>();
        for (String r : receivers) {
            String s = str(r);
            if (s != null) cleanReceivers.add(s);
        }
        if (cleanReceivers.isEmpty()) return;

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", "process.notify");
        payload.put("notifyType", notifyType);
        payload.put("engine", engine.engineName());
        payload.put("systemCode", biz.get("systemCode"));
        payload.put("env", biz.get("env"));
        payload.put("tenantId", biz.get("tenantId"));
        payload.put("processInstanceId", biz.get("processInstanceId"));
        payload.put("processKey", biz.get("processKey"));
        payload.put("processName", biz.get("processName"));
        payload.put("businessKey", biz.get("businessKey"));
        payload.put("operator", operator);
        payload.put("receivers", List.copyOf(cleanReceivers));
        payload.put("title", title);
        payload.put("content", content);
        payload.put("occurredAt", LocalDateTime.now().toString());

        final String bodyJson;
        try {
            bodyJson = json.writeValueAsString(payload);
        } catch (Exception e) {
            log.warn("通知回调载荷序列化失败 type={}: {}", notifyType, e.getMessage());
            return;
        }
        String sys = str(biz.get("systemCode"));
        String bk = str(biz.get("businessKey"));
        Runnable job = () -> postNotifyWithRetry(url, notifyType, sys, bk, bodyJson);
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notifyExecutor.submit(job);
                }
            });
        } else {
            notifyExecutor.submit(job);
        }
    }

    private void postNotifyWithRetry(String url, String notifyType, String systemCode, String businessKey, String bodyJson) {
        long[] backoffs = {0L, 1000L, 3000L};
        for (int attempt = 0; attempt < backoffs.length; attempt++) {
            if (backoffs[attempt] > 0L) {
                try {
                    Thread.sleep(backoffs[attempt]);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            try {
                http.post().uri(url).contentType(MediaType.APPLICATION_JSON)
                        .body(bodyJson).retrieve().toBodilessEntity();
                return;
            } catch (Exception e) {
                if (attempt == backoffs.length - 1) {
                    log.warn("通知回调失败 type={} {}/{}: {}", notifyType, systemCode, businessKey, e.getMessage());
                }
            }
        }
    }

    // ================= 归属校验与工具 =================

    private record TaskRef(String pid, Map<String, Object> task, Map<String, Object> biz) {
    }

    private Map<String, Object> assertOwnedInstance(String pid) {
        OpenContext ctx = OpenContext.get();
        Map<String, Object> biz = store.findBizByPid(pid);
        if (!isOwned(biz, ctx)) throw new BizException("流程实例不存在或无权访问");
        if (!isVisibleByDataScope(biz, ctx)) throw new BizException("按当前数据权限范围，无权访问该流程实例");
        OpenContext.markBusinessKey(str(biz.get("businessKey")));
        return biz;
    }

    private void validateBpmnAssigneeVarsOnStart(String tenantId, String defId, Map<String, Object> vars, OpenOrgMode orgMode) {
        Set<String> varNames = OpenBpmnHelper.extractAssigneeVarNames(engine.modelXml(defId));
        if (varNames.isEmpty()) return;
        List<String> toCheck = new ArrayList<>();
        for (String vn : varNames) {
            if (vars.containsKey(vn) && vars.get(vn) != null) {
                toCheck.addAll(OpenOrgService.extractTokens(vars.get(vn)));
            }
        }
        orgRouter.resolve(tenantId, orgMode).assertTokensValid(tenantId, toCheck, "启动预校验 BPMN 处理人变量");
    }

    /** identity.mode=managed 时，按 orgMode 路由到本地自有组织或公司公共人事 OA。 */
    private boolean useOrgDirectory(OpenContext ctx) {
        return ctx != null && orgRouter.isManaged();
    }

    private boolean isVisibleByDataScope(Map<String, Object> biz, OpenContext ctx) {
        if (!useOrgDirectory(ctx)) return true;
        OrgDirectoryProvider directory = orgRouter.resolve(ctx);
        OrgDirectoryProvider.DataScope scope = directory.resolveDataScope(ctx.tenantId, ctx.operator);
        if (scope.allows(str(biz.get("startUser")), str(biz.get("startDeptCode")))) return true;
        String pid = str(biz.get("processInstanceId"));
        if (store.isCcRecipient(pid, ctx.operator)) return true;
        List<String> groups = directory.resolveUserGroups(ctx.tenantId, ctx.operator);
        return engine.isUserParticipant(pid, ctx.operator, groups);
    }

    private TaskRef assertOwnedTask(String taskId) {
        Map<String, Object> t = engine.task(taskId);
        String pid = t == null ? null : str(t.get("processInstanceId"));
        if (pid == null) {
            Map<String, Object> sub = store.findSignBySubTask(taskId);
            if (sub != null) pid = str(sub.get("processInstanceId"));
            else {
                List<Map<String, Object>> children = store.listSignsByParent(taskId);
                if (!children.isEmpty()) pid = str(children.get(0).get("processInstanceId"));
            }
        }
        if (pid == null) throw new BizException("任务不存在或已办结");
        Map<String, Object> biz = assertOwnedInstance(pid);
        return new TaskRef(pid, t, biz);
    }

    private String resolveTaskPid(Map<String, Object> t) {
        String pid = str(t.get("processInstanceId"));
        if (pid != null) return pid;
        Map<String, Object> sub = store.findSignBySubTask(str(t.get("taskId")));
        return sub == null ? null : str(sub.get("processInstanceId"));
    }

    private static boolean isOwned(Map<String, Object> biz, OpenContext ctx) {
        return biz != null && ctx.systemCode.equals(biz.get("systemCode")) && ctx.env.equals(biz.get("env"));
    }

    private static Map<String, Object> cleanVars(Map<String, Object> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (raw != null) raw.forEach((k, v) -> {
            if (k != null && !k.startsWith("_flowkit_")) out.put(k, v);
        });
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapArg(Object o) {
        return o instanceof Map<?, ?> ? (Map<String, Object>) o : Map.of();
    }

    private static List<String> toStringList(Object o) {
        if (!(o instanceof List<?> list)) return List.of();
        List<String> out = new ArrayList<>();
        for (Object x : list) {
            String s = str(x);
            if (s != null) out.add(s);
        }
        return out;
    }

    private static String str(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }
}
