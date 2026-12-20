package cn.axuu.flowkit.flowable.tour.controller;

import cn.axuu.flowkit.flowable.common.ApiResponse;
import cn.axuu.flowkit.flowable.common.BizException;
import cn.axuu.flowkit.flowable.common.Constants;
import cn.axuu.flowkit.flowable.common.InMemoryAudit;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.flowable.engine.HistoryService;
import org.flowable.engine.IdentityService;
import org.flowable.engine.ManagementService;
import org.flowable.engine.ProcessEngine;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.idm.api.Group;
import org.flowable.idm.api.User;
import org.springframework.web.bind.annotation.*;

/**
 * 部署/定义/作业(含死信)/历史/身份/迁移/审计。
 */
@RestController
@RequestMapping("/api/tour/admin")
public class TourAdminController {

    private final RepositoryService repositoryService;
    private final ManagementService managementService;
    private final HistoryService historyService;
    private final IdentityService identityService;
    private final RuntimeService runtimeService;
    private final ProcessEngine processEngine;

    public TourAdminController(RepositoryService repo, ManagementService mgmt, HistoryService hist,
                               IdentityService idm, RuntimeService rt, ProcessEngine pe) {
        this.repositoryService = repo;
        this.managementService = mgmt;
        this.historyService = hist;
        this.identityService = idm;
        this.runtimeService = rt;
        this.processEngine = pe;
    }

    /**
     * 把 tenant-demo 部署到指定租户。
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
     * @param key        可选，按流程定义 key 精确过滤，例如 g10-grain-receipt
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
     * 挂起指定流程定义。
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

    /**
     * 作业全家：定时 / 异步 / 死信，并演示挪移与重试
     */
    @GetMapping("/jobs")
    public ApiResponse<Map<String, Object>> jobs(@RequestParam(required = false) String processInstanceId) {
        Map<String, Object> out = new LinkedHashMap<>();
        var timerQ = managementService.createTimerJobQuery();
        var execQ = managementService.createJobQuery();
        var deadQ = managementService.createDeadLetterJobQuery();
        if (processInstanceId != null && !processInstanceId.isBlank()) {
            timerQ.processInstanceId(processInstanceId);
            execQ.processInstanceId(processInstanceId);
            deadQ.processInstanceId(processInstanceId);
        }
        out.put("timerJobs", timerQ.list().stream().map(j -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", j.getId());
            m.put("processInstanceId", j.getProcessInstanceId());
            m.put("elementId", j.getElementId());
            m.put("duedate", String.valueOf(j.getDuedate()));
            m.put("retries", j.getRetries());
            m.put("exception", j.getExceptionMessage());
            return m;
        }).toList());
        out.put("executableJobs", execQ.list().stream().map(j -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", j.getId());
            m.put("processInstanceId", j.getProcessInstanceId());
            m.put("elementId", j.getElementId());
            m.put("retries", j.getRetries());
            m.put("exception", j.getExceptionMessage());
            return m;
        }).toList());
        out.put("deadLetterJobs", deadQ.list().stream().map(j -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", j.getId());
            m.put("processInstanceId", j.getProcessInstanceId());
            m.put("elementId", j.getElementId());
            m.put("exception", j.getExceptionMessage());
            return m;
        }).toList());
        return ApiResponse.ok(out);
    }

    /**
     * 把作业挪到死信。
     */
    @PostMapping("/jobs/{id}/to-deadletter")
    public ApiResponse<String> toDead(@PathVariable String id) {
        managementService.moveJobToDeadLetterJob(id);
        return ApiResponse.ok("ok");
    }

    /**
     * 从死信重试作业，默认 retries=2。
     */
    @PostMapping("/dead-letter/{id}/retry")
    public ApiResponse<String> retryDead(@PathVariable String id, @RequestParam(defaultValue = "2") int retries) {
        managementService.moveDeadLetterJobToExecutableJob(id, retries);
        return ApiResponse.ok("ok");
    }

    /**
     * 定时作业“改期”：Flowable 7 的 Job 接口没有 setDuedate，公开 API 的做法是把 TimerJob
     * 提前转成可执行作业(moveTimerToExecutableJob)，或走 rescheduleTimerJob(...) 重建作业。
     */
    @PostMapping("/timer-jobs/{id}/fire-now")
    public ApiResponse<String> fireNow(@PathVariable String id) {
        var job = managementService.moveTimerToExecutableJob(id);
        return ApiResponse.ok("定时作业已转为可执行作业: " + job.getId());
    }

    /**
     * 查询历史流程实例。finished 不传表示全部。
     *
     * @param key               可选，流程定义 key
     * @param businessKey       可选，业务主键，例如收粮单号
     * @param processInstanceId 可选，按实例 id 精确查
     * @param finished          可选，是否已结束；不传则不过滤
     */
    @GetMapping("/history/instances")
    public ApiResponse<List<Map<String, Object>>> historyInstances(@RequestParam(required = false) String key,
                                                                   @RequestParam(required = false) String businessKey,
                                                                   @RequestParam(required = false) String processInstanceId,
                                                                   @RequestParam(required = false) Boolean finished) {
        var q = historyService.createHistoricProcessInstanceQuery().includeProcessVariables();
        if (Boolean.TRUE.equals(finished)) q.finished();
        else if (Boolean.FALSE.equals(finished)) q.unfinished();
        if (key != null && !key.isBlank()) q.processDefinitionKey(key);
        if (businessKey != null && !businessKey.isBlank()) q.processInstanceBusinessKey(businessKey);
        if (processInstanceId != null && !processInstanceId.isBlank()) q.processInstanceId(processInstanceId);
        return ApiResponse.ok(q.orderByProcessInstanceStartTime().desc().listPage(0, 50).stream().map(h -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", h.getId());
            m.put("name", h.getName());
            m.put("processDefinitionKey", h.getProcessDefinitionKey());
            m.put("businessKey", h.getBusinessKey());
            m.put("startUserId", h.getStartUserId());
            m.put("startTime", String.valueOf(h.getStartTime()));
            m.put("endTime", String.valueOf(h.getEndTime()));
            m.put("variables", h.getProcessVariables());
            return m;
        }).toList());
    }

    /**
     * 查询某流程实例的历史活动节点。
     */
    @GetMapping("/history/activities/{pid}")
    public ApiResponse<List<String>> activities(@PathVariable String pid) {
        return ApiResponse.ok(historyService.createHistoricActivityInstanceQuery().processInstanceId(pid)
                .orderByHistoricActivityInstanceStartTime().asc().list().stream()
                .map(a -> a.getActivityType() + "|" + a.getActivityId() + "|" + a.getStartTime()
                        + (a.getEndTime() == null ? "|RUNNING" : "|DONE")).toList());
    }

    /**
     * 查询历史任务。
     *
     * @param assignee          可选，按办理人过滤
     * @param processInstanceId 可选，按流程实例过滤
     */
    @GetMapping("/history/tasks")
    public ApiResponse<List<Map<String, Object>>> taskHistory(@RequestParam(required = false) String assignee,
                                                              @RequestParam(required = false) String processInstanceId) {
        var q = historyService.createHistoricTaskInstanceQuery();
        if (assignee != null) q.taskAssignee(assignee);
        if (processInstanceId != null && !processInstanceId.isBlank()) q.processInstanceId(processInstanceId);
        return ApiResponse.ok(q.listPage(0, 100).stream().map(t -> (Map<String, Object>) new LinkedHashMap<String, Object>(Map.<String, Object>of(
                "id", t.getId(), "name", String.valueOf(t.getName()), "assignee", String.valueOf(t.getAssignee()),
                "start", String.valueOf(t.getStartTime()), "end", String.valueOf(t.getEndTime())))).toList());
    }

    @GetMapping("/history/native")
    public ApiResponse<List<Map<String, Object>>> nativeHistory(@RequestParam String name) {
        var list = historyService.createNativeHistoricProcessInstanceQuery()
                .sql("SELECT * FROM ACT_HI_PROCINST WHERE NAME_ = #{name}").parameter("name", name).list();
        return ApiResponse.ok(list.stream().map(h -> (Map<String, Object>) new LinkedHashMap<String, Object>(Map.<String, Object>of(
                "id", h.getId(), "definition", String.valueOf(h.getProcessDefinitionId())))).toList());
    }

    /**
     * 创建引擎内置用户。
     */
    @PostMapping("/users")
    public ApiResponse<String> createUser(@RequestBody Map<String, String> b) {
        User u = identityService.newUser(b.get("id"));
        u.setFirstName(b.get("firstName"));
        u.setLastName(b.get("lastName"));
        u.setPassword(b.getOrDefault("password", "flowkit"));
        u.setEmail(b.getOrDefault("email", b.get("id") + "@flowkit.local"));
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
     * F16 流程实例迁移（Flowable 7 Process Instance Migration）
     */
    @PostMapping("/migrate")
    public ApiResponse<Map<String, Object>> migrate(@RequestBody Map<String, Object> b) {
        String piId = (String) b.get("processInstanceId");
        String targetKey = String.valueOf(b.getOrDefault("targetKey", Constants.F16_MIGRATION));
        int targetVersion = ((Number) b.getOrDefault("targetVersion", 2)).intValue();
        var target = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(targetKey).processDefinitionVersion(targetVersion).singleResult();
        if (target == null) throw new BizException("目标定义版本不存在");
        // Flowable 7 的 PIM 入口在 ProcessEngine#getProcessMigrationService()（不是 runtimeService）
        var builder = processEngine.getProcessMigrationService().createProcessInstanceMigrationBuilder()
                .migrateToProcessDefinition(target.getId(), target.getVersion());
        var validation = builder.validateMigration(piId);   // 先校验再迁移
        builder.migrate(piId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("migrationValid", validation.isMigrationValid());
        out.put("validationMessages", validation.getValidationMessages());
        var now = runtimeService.createProcessInstanceQuery().processInstanceId(piId).singleResult();
        out.put("currentDefinitionId", now == null ? "(已结束)" : now.getProcessDefinitionId());
        return ApiResponse.ok(out);
    }

    /**
     * 读取内存审计日志。
     */
    @GetMapping("/audit")
    public ApiResponse<List<String>> audit(@RequestParam(defaultValue = "50") int n) {
        return ApiResponse.ok(InMemoryAudit.recent(n));
    }

    @GetMapping("/event-subs")
    public ApiResponse<List<Map<String, Object>>> eventSubscriptions() {
        return ApiResponse.ok(runtimeService.createEventSubscriptionQuery().list().stream().map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", s.getEventType());
            m.put("eventName", s.getEventName());
            m.put("activityId", s.getActivityId());
            m.put("processInstanceId", s.getProcessInstanceId());
            return m;
        }).toList());
    }
}
