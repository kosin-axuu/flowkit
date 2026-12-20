package cn.axuu.flowkit.camunda.tour.controller;

import cn.axuu.flowkit.camunda.common.ApiResponse;
import cn.axuu.flowkit.camunda.common.Constants;
import cn.axuu.flowkit.camunda.common.InMemoryAudit;
import cn.axuu.flowkit.camunda.tour.MigrationDemoService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.camunda.bpm.engine.HistoryService;
import org.camunda.bpm.engine.IdentityService;
import org.camunda.bpm.engine.ManagementService;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.ExternalTaskService;
import org.camunda.bpm.engine.authorization.Authorization;
import org.camunda.bpm.engine.authorization.Permissions;
import org.camunda.bpm.engine.authorization.Resources;
import org.camunda.bpm.engine.identity.Group;
import org.camunda.bpm.engine.identity.User;
import org.camunda.bpm.engine.repository.ProcessDefinition;
import org.springframework.web.bind.annotation.*;

/**
 * 引擎管理面：定义/租户部署、作业、身份、授权、历史(full)、挂起、迁移、外部任务查看、审计日志。
 */
@RestController
@RequestMapping("/api/tour/admin")
public class TourAdminController {

    private final RepositoryService repositoryService;
    private final ManagementService managementService;
    private final HistoryService historyService;
    private final IdentityService identityService;
    private final ExternalTaskService externalTaskService;
    private final MigrationDemoService migrationDemo;
    private final org.camunda.bpm.engine.AuthorizationService authorizationService;

    public TourAdminController(RepositoryService repo, ManagementService mgmt, HistoryService hist,
                               IdentityService idm, ExternalTaskService ext, MigrationDemoService mig,
                               org.camunda.bpm.engine.ProcessEngine pe) {
        this.repositoryService = repo;
        this.managementService = mgmt;
        this.historyService = hist;
        this.identityService = idm;
        this.externalTaskService = ext;
        this.migrationDemo = mig;
        this.authorizationService = pe.getAuthorizationService();
    }

    // ---------- 部署与定义 ----------

    /**
     * 程序化部署 + 多租户：把 tour/tenant-demo.bpmn 部署到指定租户
     */
    @PostMapping("/deploy-tenant")
    public ApiResponse<String> deployTenant(@RequestBody Map<String, String> body) {
        var dep = repositoryService.createDeployment()
                .name("tenant-demo-" + body.get("tenantId"))
                .tenantId(body.get("tenantId"))
                .addClasspathResource("tour/tenant-demo.bpmn")
                .deploy();
        return ApiResponse.ok("deploymentId=" + dep.getId());
    }

    /**
     * 查询已部署的流程定义。
     *
     * @param latestOnly 默认 true，只返回每个 key 的最新版本
     * @param key 可选，按流程定义 key 精确过滤，例如 biz-initiation
     */
    @GetMapping("/definitions")
    public ApiResponse<List<Map<String, Object>>> definitions(@RequestParam(defaultValue = "true") boolean latestOnly,
                                                             @RequestParam(required = false) String key) {
        var q = repositoryService.createProcessDefinitionQuery().orderByProcessDefinitionKey().asc();
        if (latestOnly) q.latestVersion();
        if (key != null && !key.isBlank()) q.processDefinitionKey(key);
        return ApiResponse.ok(q.list().stream().map(d -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", d.getId());
            m.put("key", d.getKey());
            m.put("version", d.getVersion());
            m.put("name", d.getName());
            m.put("suspended", d.isSuspended());
            m.put("tenantId", d.getTenantId());
            return m;
        }).toList());
    }

    /**
     * 挂起指定流程定义，之后不能再按该定义启动新实例。
     */
    @PostMapping("/definitions/{id}/suspend")
    public ApiResponse<String> suspendDef(@PathVariable String id) {
        repositoryService.suspendProcessDefinitionById(id);
        return ApiResponse.ok("ok");
    }

    /**
     * 激活已挂起的流程定义。
     */
    @PostMapping("/definitions/{id}/activate")
    public ApiResponse<String> activateDef(@PathVariable String id) {
        repositoryService.activateProcessDefinitionById(id);
        return ApiResponse.ok("ok");
    }

    // ---------- 作业（定时/异步/失败重试状态） ----------
    /**
     * 查询作业（定时、异步延续、失败重试）。
     * processInstanceId 与旧参数 pid 等价，前者优先。
     *
     * @param pid 可选，按流程实例过滤（兼容旧参数名）
     * @param processInstanceId 可选，按流程实例过滤，优先于 pid
     */
    @GetMapping("/jobs")
    public ApiResponse<List<Map<String, Object>>> jobs(@RequestParam(required = false) String pid,
                                                       @RequestParam(required = false) String processInstanceId) {
        var q = managementService.createJobQuery();
        String filter = (processInstanceId != null && !processInstanceId.isBlank()) ? processInstanceId : pid;
        if (filter != null && !filter.isBlank()) q.processInstanceId(filter);
        return ApiResponse.ok(q.list().stream().map(j -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", j.getId());
            m.put("processInstanceId", j.getProcessInstanceId());
            m.put("failedActivity", String.valueOf(j.getFailedActivityId()));
            m.put("retries", j.getRetries());
            m.put("processDefinitionId", j.getProcessDefinitionId());
            m.put("duedate", String.valueOf(j.getDuedate()));
            m.put("suspended", j.isSuspended());
            m.put("exceptionMessage", j.getExceptionMessage());
            return m;
        }).toList());
    }

    /**
     * 设置作业剩余重试次数。
     */
    @PostMapping("/jobs/{id}/retries")
    public ApiResponse<String> setRetries(@PathVariable String id, @RequestParam int retries) {
        managementService.setJobRetries(id, retries);
        return ApiResponse.ok("retries=" + retries);
    }

    /**
     * 删除指定作业。
     */
    @DeleteMapping("/jobs/{id}")
    public ApiResponse<String> deleteJob(@PathVariable String id) {
        managementService.deleteJob(id);
        return ApiResponse.ok("deleted");
    }

    // ---------- 历史（history-level=full 才有 details） ----------
    /**
     * 查询历史流程实例。
     * finished 不传表示全部；true 只返回已结束，false 只返回未结束。
     *
     * @param key 可选，流程定义 key
     * @param businessKey 可选，业务主键，例如立项单号
     * @param processInstanceId 可选，按实例 id 精确查一条
     * @param finished 可选，是否已结束；不传则不过滤
     */
    @GetMapping("/history/instances")
    public ApiResponse<List<Map<String, Object>>> historyInstances(@RequestParam(required = false) String key,
                                                                  @RequestParam(required = false) String businessKey,
                                                                  @RequestParam(required = false) String processInstanceId,
                                                                  @RequestParam(required = false) Boolean finished) {
        // Camunda 的 HistoricProcessInstanceQuery 没有 includeProcessVariables()（那是 Flowable 的写法），
        // 变量要用 HistoricVariableInstanceQuery 单独取。finished 为空时返回运行中+已结束。
        var q = historyService.createHistoricProcessInstanceQuery();
        if (Boolean.TRUE.equals(finished)) q.finished();
        else if (Boolean.FALSE.equals(finished)) q.unfinished();
        if (key != null && !key.isBlank()) q.processDefinitionKey(key);
        if (businessKey != null && !businessKey.isBlank()) q.processInstanceBusinessKey(businessKey);
        if (processInstanceId != null && !processInstanceId.isBlank()) q.processInstanceId(processInstanceId);
        return ApiResponse.ok(q.orderByProcessInstanceStartTime().desc().listPage(0, 50).stream().map(h -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", h.getId()); // Camunda 7 无“流程实例名”概念，这里取定义名 + 业务键（对照 Flowable 的 h.getName()）
            m.put("processDefinitionKey", h.getProcessDefinitionKey());
            m.put("processDefinitionName", h.getProcessDefinitionName());
            m.put("businessKey", h.getBusinessKey());
            m.put("state", h.getState());
            m.put("startTime", String.valueOf(h.getStartTime()));
            m.put("endTime", String.valueOf(h.getEndTime()));
            m.put("startUserId", h.getStartUserId());
            Map<String, Object> vars = new LinkedHashMap<>();
            historyService.createHistoricVariableInstanceQuery().processInstanceId(h.getId()).list()
                    .forEach(v -> vars.put(v.getVariableName(), v.getValue()));
            m.put("variables", vars);
            return m;
        }).toList());
    }

    /**
     * 查询某流程实例的历史活动节点。
     */
    @GetMapping("/history/activities/{pid}")
    public ApiResponse<List<String>> activities(@PathVariable String pid) {
        return ApiResponse.ok(historyService.createHistoricActivityInstanceQuery().processInstanceId(pid).list().stream()
                .map(a -> a.getActivityType() + "|" + a.getActivityId() + "|" + a.getStartTime() + (a.getEndTime() == null ? "|RUNNING" : "|DONE")).toList());
    }

    /**
     * 查询某流程实例的历史变量明细（需要 history-level=full）。
     */
    @GetMapping("/history/details/{pid}")
    public ApiResponse<List<Map<String, Object>>> details(@PathVariable String pid) {
        return ApiResponse.ok(historyService.createHistoricDetailQuery().processInstanceId(pid).list().stream().map(d -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", d.getClass().getSimpleName());
            if (d instanceof org.camunda.bpm.engine.history.HistoricVariableUpdate vu) {
                m.put("var", vu.getVariableName());
                m.put("value", String.valueOf(vu.getValue()));
            }
            m.put("time", String.valueOf(d.getTime()));
            return m;
        }).toList());
    }

    /**
     * 查询历史任务。
     *
     * @param assignee 可选，按办理人过滤
     * @param processInstanceId 可选，按流程实例过滤
     */
    @GetMapping("/history/tasks")
    public ApiResponse<List<Map<String, Object>>> taskHistory(@RequestParam(required = false) String assignee,
                                                              @RequestParam(required = false) String processInstanceId) {
        var q = historyService.createHistoricTaskInstanceQuery();
        if (assignee != null) q.taskAssignee(assignee);
        if (processInstanceId != null && !processInstanceId.isBlank()) q.processInstanceId(processInstanceId);
        return ApiResponse.ok(q.list().stream().map(t -> (Map<String, Object>) new LinkedHashMap<String, Object>(Map.<String, Object>of(
                "id", t.getId(), "name", String.valueOf(t.getName()), "assignee", String.valueOf(t.getAssignee()),
                "start", String.valueOf(t.getStartTime()), "end", String.valueOf(t.getEndTime())))).toList());
    }

    /**
     * 原生历史查询（MyBatis 直写 SQL 的高级用法，库表 ACT_HI_）
     */
    @GetMapping("/history/native")
    public ApiResponse<List<Map<String, Object>>> nativeHistory(@RequestParam String name) {
        var list = historyService.createNativeHistoricProcessInstanceQuery()
                .sql("SELECT * FROM ${history} ACT_HI_PROCINST WHERE NAME_ = #{name}").parameter("name", name).list();
        return ApiResponse.ok(list.stream().map(h -> (Map<String, Object>) new LinkedHashMap<String, Object>(Map.<String, Object>of(
                "id", h.getId(), "definition", String.valueOf(h.getProcessDefinitionId())))).toList());
    }

    // ---------- 身份与授权（Camunda 独门：细粒度 Authorization） ----------
    /**
     * 创建引擎内置用户。
     */
    @PostMapping("/users")
    public ApiResponse<String> createUser(@RequestBody Map<String, String> b) {
        User u = identityService.newUser(b.get("id"));
        u.setFirstName(b.get("firstName"));
        u.setLastName(b.get("lastName"));
        u.setEmail(b.getOrDefault("email", b.get("id") + "@flowkit.local"));
        u.setPassword(b.getOrDefault("password", "flowkit"));
        identityService.saveUser(u);
        return ApiResponse.ok("user=" + u.getId());
    }

    /**
     * 创建引擎内置组。
     */
    @PostMapping("/groups")
    public ApiResponse<String> createGroup(@RequestBody Map<String, String> b) {
        Group g = identityService.newGroup(b.get("id"));
        g.setName(b.getOrDefault("name", b.get("id")));
        g.setType(b.getOrDefault("type", "WORKFLOW"));
        identityService.saveGroup(g);
        if (b.get("member") != null) identityService.createMembership(b.get("member"), b.get("id"));
        return ApiResponse.ok("group=" + g.getId());
    }

    /**
     * 列出引擎内置用户 id。
     */
    @GetMapping("/users")
    public ApiResponse<List<String>> users() {
        return ApiResponse.ok(identityService.createUserQuery().list().stream().map(User::getId).toList());
    }

    /**
     * 创建 Camunda 细粒度授权记录。
     */
    @PostMapping("/authorizations")
    public ApiResponse<String> createAuthorization(@RequestBody Map<String, String> b) {
        // Camunda 7.24：授权类型是 Authorization 接口上的 int 常量（AUTH_TYPE_GLOBAL/GRANT/REVOKE），不是枚举
        Authorization auth = authorizationService.createNewAuthorization(Authorization.AUTH_TYPE_GLOBAL);
        auth.setUserId(b.get("userId"));
        auth.setResource(Resources.PROCESS_DEFINITION);
        auth.setResourceId(b.getOrDefault("resourceId", "*"));
        auth.addPermission(Permissions.READ);
        auth.addPermission(Permissions.UPDATE);
        authorizationService.saveAuthorization(auth);
        return ApiResponse.ok("authz=" + auth.getId() + " (引擎需开 authorizationEnabled 才强制生效, 见 README)");
    }

    /**
     * 列出已配置的授权。
     */
    @GetMapping("/authorizations")
    public ApiResponse<List<String>> listAuthorizations() {
        return ApiResponse.ok(authorizationService.createAuthorizationQuery().list().stream()
                .map(a -> a.getId() + " user=" + a.getUserId() + " resourceType=" + a.getResourceType()
                        + " resourceId=" + a.getResourceId()).toList());
    }
    // 说明：Camunda 的 AuthorizationService 来自 ProcessEngine(ProcessEngineServices)；
    // ManagementService 上并没有 getProcessEngineConfiguration()，所以走构造器注入的 processEngine。

    // ---------- 外部任务（Camunda 独门）：引擎侧视角 ----------
    /**
     * 从引擎侧查看外部任务，可按 topic 过滤。
     */
    @GetMapping("/external-tasks")
    public ApiResponse<List<Map<String, Object>>> externalTasks(@RequestParam(required = false) String topic) {
        var q = externalTaskService.createExternalTaskQuery();
        if (topic != null) q.topicName(topic);
        return ApiResponse.ok(q.list().stream().map(t -> (Map<String, Object>) new LinkedHashMap<String, Object>(Map.<String, Object>of(
                "id", t.getId(), "topic", String.valueOf(t.getTopicName()),
                "retries", String.valueOf(t.getRetries()), "lockExpiration", String.valueOf(t.getLockExpirationTime()),
                "worker", String.valueOf(t.getWorkerId())))).toList());
    }

    // ---------- 迁移与审计 ----------
    /**
     * 把运行中的流程实例迁移到目标版本（tour 迁移演示）。
     */
    @PostMapping("/migrate")
    public ApiResponse<Map<String, Object>> migrate(@RequestBody Map<String, Object> b) {
        return ApiResponse.ok(migrationDemo.migrate((String) b.get("processInstanceId"),
                ((Number) b.getOrDefault("fromVersion", 1)).intValue(),
                ((Number) b.getOrDefault("toVersion", 2)).intValue()));
    }

    /**
     * 读取内存审计日志。
     */
    @GetMapping("/audit")
    public ApiResponse<List<String>> audit(@RequestParam(defaultValue = "50") int n) {
        return ApiResponse.ok(InMemoryAudit.recent(n));
    }
}
