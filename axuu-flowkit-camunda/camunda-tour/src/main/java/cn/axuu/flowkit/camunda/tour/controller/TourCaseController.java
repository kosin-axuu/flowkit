package cn.axuu.flowkit.camunda.tour.controller;

import cn.axuu.flowkit.camunda.common.ApiResponse;
import cn.axuu.flowkit.camunda.common.Constants;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.camunda.bpm.engine.CaseService;
import org.camunda.bpm.engine.ProcessEngine;
import org.springframework.web.bind.annotation.*;
import cn.axuu.flowkit.camunda.common.BizException;
import org.camunda.bpm.engine.HistoryService;
import org.springframework.transaction.annotation.Transactional;

/**
 * Camunda 7 CMMN（共性双写）：CaseService（ProcessEngineServices#getCaseService）。
 * 与 Flowable 的 CmmnRuntimeService 流式 API 形成对照。
 */
@RestController
@RequestMapping("/api/tour/case")
public class TourCaseController {

    private final CaseService caseService;
    private final HistoryService historyService;

    public TourCaseController(ProcessEngine pe) {
        this.caseService = pe.getCaseService();
        this.historyService = pe.getHistoryService();
    }

    @PostMapping("/create")
    public ApiResponse<Map<String, Object>> create(@RequestBody(required = false) Map<String, Object> vars) {
        var ci = caseService.createCaseInstanceByKey(Constants.C_TOUR_MINI, vars == null ? Map.of() : vars);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("caseInstanceId", ci.getId());
        m.put("caseDefinitionId", ci.getCaseDefinitionId());
        return ApiResponse.ok(m);
    }

    @GetMapping("/executions")
    public ApiResponse<List<Map<String, Object>>> executions(@RequestParam String caseInstanceId) {
        return ApiResponse.ok(caseService.createCaseExecutionQuery().caseInstanceId(caseInstanceId).list().stream().map(e -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", e.getId());
            m.put("activityId", e.getActivityId());
            m.put("caseInstanceId", e.getCaseInstanceId());
            return m;
        }).toList());
    }

    @PostMapping("/executions/{id}/complete")
    public ApiResponse<String> complete(@PathVariable String id) {
        caseService.completeCaseExecution(id);
        return ApiResponse.ok("completed");
    }

    @PostMapping("/executions/{id}/disable")
    public ApiResponse<String> disable(@PathVariable String id) {
        caseService.disableCaseExecution(id);
        return ApiResponse.ok("disabled");
    }

    @PostMapping("/executions/{id}/enable")
    public ApiResponse<String> enable(@PathVariable String id) {
        caseService.reenableCaseExecution(id);
        return ApiResponse.ok("enabled");
    }

    @PostMapping("/executions/{id}/manual-start")
    public ApiResponse<String> manualStart(@PathVariable String id) {
        caseService.manuallyStartCaseExecution(id);
        return ApiResponse.ok("manual-started");
    }

    /**
     * 删除 CMMN 案例实例：若仍在运行则先终止，再删除历史。
     */
    @DeleteMapping("/{id}")
    @Transactional
    public ApiResponse<Map<String, Object>> delete(@PathVariable String id) {
        if (id == null || id.isBlank()) throw new BizException("caseInstanceId 不能为空");
        boolean running = caseService.createCaseInstanceQuery().caseInstanceId(id).singleResult() != null;
        if (running) {
            caseService.terminateCaseExecution(id);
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
