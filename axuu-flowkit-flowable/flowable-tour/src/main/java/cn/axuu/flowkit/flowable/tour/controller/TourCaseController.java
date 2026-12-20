package cn.axuu.flowkit.flowable.tour.controller;

import cn.axuu.flowkit.flowable.common.ApiResponse;
import cn.axuu.flowkit.flowable.common.Constants;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.flowable.cmmn.api.CmmnManagementService;
import org.flowable.cmmn.api.CmmnRuntimeService;
import org.flowable.cmmn.api.CmmnTaskService;
import org.flowable.cmmn.api.runtime.CaseInstance;
import org.flowable.cmmn.engine.CmmnEngine;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.*;
import cn.axuu.flowkit.flowable.common.BizException;
import org.flowable.cmmn.api.CmmnHistoryService;
import org.springframework.transaction.annotation.Transactional;

/**
 * F19 CMMN 迷你案例（与 Camunda 侧 c-tour-mini 对照双写）。
 * Flowable 7 的 CMMN 真实 API：CmmnEngine#getCmmnRuntimeService()/getCmmnTaskService()，
 * 人工任务型计划项要走 CmmnTaskService.complete(taskId)，自动/里程碑型计划项走 triggerPlanItemInstance，
 * 手动激活用 startPlanItemInstance（Flowable 7 已无 completePlanItemInstance/manualStartPlanItemInstance）。
 */
@RestController
@RequestMapping("/api/tour/case")
public class TourCaseController {

    private final CmmnRuntimeService runtimeService;
    private final CmmnManagementService managementService;
    private final CmmnTaskService taskService;
    private final CmmnHistoryService historyService;

    public TourCaseController(ObjectProvider<CmmnEngine> cmmnEngineProvider) {
        CmmnEngine engine = cmmnEngineProvider.getIfAvailable();
        if (engine == null) {
            this.runtimeService = null;
            this.managementService = null;
            this.taskService = null;
            this.historyService = null;
        } else {
            this.runtimeService = engine.getCmmnRuntimeService();
            this.managementService = engine.getCmmnManagementService();
            this.taskService = engine.getCmmnTaskService();
            this.historyService = engine.getCmmnHistoryService();
        }
    }

    private void require() {
        if (runtimeService == null)
            throw new IllegalStateException("CmmnEngine 未启用（检查 flowable-spring-boot-starter 的 CMMN 自动配置）");
    }

    @PostMapping("/create")
    public ApiResponse<Map<String, Object>> create(@RequestBody(required = false) Map<String, Object> vars) {
        require();
        var builder = runtimeService.createCaseInstanceBuilder().caseDefinitionKey(Constants.F19_MINI_CASE);
        if (vars != null) builder.variables(vars);
        CaseInstance ci = builder.start();
        return ApiResponse.ok(Map.of("caseInstanceId", ci.getId(), "caseDefinitionId", ci.getCaseDefinitionId()));
    }

    @GetMapping("/executions")
    public ApiResponse<List<Map<String, Object>>> planItems(@RequestParam String caseInstanceId) {
        require();
        return ApiResponse.ok(runtimeService.createPlanItemInstanceQuery().caseInstanceId(caseInstanceId).list().stream().map(p -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.getId());
            m.put("name", p.getName());
            m.put("definitionId", p.getPlanItemDefinitionId());
            m.put("definitionType", p.getPlanItemDefinitionType());
            m.put("state", p.getState());
            m.put("elementId", p.getElementId());
            return m;
        }).toList());
    }

    /**
     * 案例里的人工任务（TaskInfo#getScopeId == caseInstanceId）
     */
    @GetMapping("/tasks")
    public ApiResponse<List<Map<String, Object>>> tasks(@RequestParam String caseInstanceId) {
        require();
        return ApiResponse.ok(taskService.createTaskQuery().list().stream()
                .filter(t -> caseInstanceId.equals(t.getScopeId())).map(t -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("taskId", t.getId());
                    m.put("name", t.getName());
                    m.put("assignee", String.valueOf(t.getAssignee()));
                    m.put("taskDefinitionKey", t.getTaskDefinitionKey());
                    return m;
                }).toList());
    }

    @PostMapping("/tasks/{taskId}/complete")
    public ApiResponse<String> completeTask(@PathVariable String taskId, @RequestBody(required = false) Map<String, Object> vars) {
        require();
        if (vars == null || vars.isEmpty()) taskService.complete(taskId);
        else taskService.complete(taskId, vars);
        return ApiResponse.ok("case-task-completed");
    }

    /**
     * 自动/里程碑/计时器型计划项：直接触发（完成）该计划项实例
     */
    @PostMapping("/executions/{id}/trigger")
    public ApiResponse<String> trigger(@PathVariable String id) {
        require();
        runtimeService.triggerPlanItemInstance(id);
        return ApiResponse.ok("triggered");
    }

    @PostMapping("/executions/{id}/disable")
    public ApiResponse<String> disable(@PathVariable String id) {
        require();
        runtimeService.disablePlanItemInstance(id);
        return ApiResponse.ok("disabled");
    }

    @PostMapping("/executions/{id}/enable")
    public ApiResponse<String> enable(@PathVariable String id) {
        require();
        runtimeService.enablePlanItemInstance(id);
        return ApiResponse.ok("enabled");
    }

    /**
     * manualActivationRule 计划项的手动激活（Flowable 7 名为 startPlanItemInstance）
     */
    @PostMapping("/executions/{id}/manual-start")
    public ApiResponse<String> manualStart(@PathVariable String id) {
        require();
        runtimeService.startPlanItemInstance(id);
        return ApiResponse.ok("started");
    }

    @PostMapping("/executions/{id}/terminate")
    public ApiResponse<String> terminate(@PathVariable String id) {
        require();
        runtimeService.terminatePlanItemInstance(id);
        return ApiResponse.ok("terminated");
    }

    /**
     * 删除 CMMN 案例实例：若仍在运行则先终止，再删除历史。
     */
    @DeleteMapping("/{id}")
    @Transactional
    public ApiResponse<Map<String, Object>> delete(@PathVariable String id) {
        require();
        if (id == null || id.isBlank()) throw new BizException("caseInstanceId 不能为空");
        boolean running = runtimeService.createCaseInstanceQuery().caseInstanceId(id).singleResult() != null;
        if (running) {
            runtimeService.terminateCaseInstance(id);
        }
        boolean historic = historyService.createHistoricCaseInstanceQuery().caseInstanceId(id).singleResult() != null;
        if (historic) {
            historyService.deleteHistoricCaseInstance(id);
        }
        if (!running && !historic) throw new BizException("案例实例不存在: " + id);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("caseInstanceId", id);
        out.put("terminated", running);
        out.put("deletedHistory", historic);
        return ApiResponse.ok(out);
    }
}
