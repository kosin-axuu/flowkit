package cn.axuu.flowkit.flowable.tour.controller;

import cn.axuu.flowkit.flowable.common.ApiResponse;
import cn.axuu.flowkit.flowable.common.BizException;
import cn.axuu.flowkit.flowable.tour.dto.Reqs;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.flowable.engine.HistoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.variable.api.history.HistoricVariableInstance;
import org.flowable.engine.runtime.ProcessInstance;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;

/**
 * 实例类端点：通用启动、变量、挂起、消息/信号、动态跳转(F20 独门)、DMN 评估。
 */
@RestController
@RequestMapping("/api/tour/process")
public class TourProcessController {

    private final RuntimeService runtimeService;
    private final HistoryService historyService;

    private final org.flowable.engine.ProcessEngine processEngine;

    public TourProcessController(RuntimeService rt, HistoryService hs, org.flowable.engine.ProcessEngine pe) {
        this.runtimeService = rt;
        this.historyService = hs;
        this.processEngine = pe;
    }

    /**
     * 按流程定义 key 启动实例，可带 tenantId、businessKey 与变量。
     */
    @PostMapping("/start")
    public ApiResponse<Map<String, Object>> start(@RequestBody Reqs.Start req) {
        var b = runtimeService.createProcessInstanceBuilder().processDefinitionKey(req.key());
        if (req.tenantId() != null && !req.tenantId().isBlank()) b.tenantId(req.tenantId());
        if (req.variables() != null) b.variables(req.variables());
        return ApiResponse.ok(partial(b.start()));
    }

    /**
     * 一次启动多个流程实例（tour 演示）。
     */
    @PostMapping("/t07/start-multi")
    public ApiResponse<Map<String, Object>> multi(@RequestBody Map<String, Object> body) {
        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("members", body.getOrDefault("members", List.of("zhang", "li", "wang")));
        vars.put("loopCardinality", body.getOrDefault("loopCardinality", 3));
        var b = runtimeService.createProcessInstanceBuilder().processDefinitionKey("f07-multi-instance").variables(vars);
        return ApiResponse.ok(partial(b.start()));
    }

    /**
     * F10 DMN：启动 wrapper 流程后读回历史变量(judgeOut)
     */
    @PostMapping("/t10/evaluate-dmn")
    public ApiResponse<Map<String, Object>> evaluateDmn(@RequestBody Map<String, Object> body) {
        var pi = runtimeService.startProcessInstanceByKey("f10-dmn", body);
        Map<String, Object> out = new LinkedHashMap<>();
        for (HistoricVariableInstance v : historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(pi.getId()).list()) {
            out.put(v.getVariableName(), v.getValue());
        }
        return ApiResponse.ok(out);
    }

    /**
     * F02 消息：先查捕获执行(executionId)再投递（可带 payload）；也支持按 businessKey 的消息启动。
     */
    @PostMapping("/message-event")
    public ApiResponse<String> messageEvent(@RequestBody Map<String, Object> body) {
        String name = (String) body.get("name");
        String execId = (String) body.get("executionId");
        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) body.get("payload");
        if (execId != null) {
            if (payload != null) runtimeService.messageEventReceived(name, execId, payload);
            else runtimeService.messageEventReceived(name, execId);
            return ApiResponse.ok("已投递到执行: " + execId);
        }
        try {   // Flowable 7 无 correlateMessage(与 Camunda 的差异点)：消息启动事件用 startProcessInstanceByMessage 触发
            var pi = runtimeService.startProcessInstanceByMessage(name);
            return ApiResponse.ok("消息启动事件命中, 新实例: " + pi.getId());
        } catch (org.flowable.common.engine.api.FlowableObjectNotFoundException e) {
            return ApiResponse.ok("无匹配(没有订阅该消息的启动事件/执行): " + name);
        }
    }

    /**
     * F04 / F20 信号广播（触发所有捕获该信号的中间事件或事件子流程）
     */
    @PostMapping("/signal")
    public ApiResponse<String> signal(@RequestBody Map<String, Object> body) {
        String name = String.valueOf(body.get("name"));
        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) body.get("payload");
        if (payload != null && !payload.isEmpty()) runtimeService.signalEventReceived(name, payload);
        else runtimeService.signalEventReceived(name);
        return ApiResponse.ok("信号已广播: " + name);
    }

    /**
     * 唤醒等待中的 ReceiveTask（Flowable 使用 runtimeService.trigger(executionId, vars)）。
     */
    @PostMapping("/receive/{executionId}/trigger")
    public ApiResponse<String> triggerReceive(@PathVariable String executionId,
                                              @RequestBody(required = false) Map<String, Object> vars) {
        if (vars != null && !vars.isEmpty()) runtimeService.trigger(executionId, vars);
        else runtimeService.trigger(executionId);
        return ApiResponse.ok("ReceiveTask 已唤醒: " + executionId);
    }

    /**
     * F20 独门：changeActivityState 任意节点跳转（回退/快进）
     */
    @PostMapping("/{id}/jump")
    public ApiResponse<String> jump(@PathVariable String id, @RequestBody Reqs.Jump jump) {
        runtimeService.createChangeActivityStateBuilder()
                .processInstanceId(id)
                .moveActivityIdTo(jump.fromActivityId(), jump.toActivityId())
                .changeState();
        return ApiResponse.ok("已跳转 " + jump.fromActivityId() + " -> " + jump.toActivityId());
    }

    /**
     * F21 独门：历史清理（引擎内置 History Cleaning，非自建定时脚本）。
     * Flowable 7 真实入口：ProcessEngineConfiguration#getHistoryCleaningManager()
     * -> createHistoricProcessInstanceCleaningQuery()（就是个 HistoricProcessInstanceQuery，
     * 实现 DeleteQuery / BatchDeleteQuery），同步 delete() 或异步 deleteSequentiallyUsingBatch()。
     * 另可在配置里开 enableHistoryCleaning + historyCleaningTimeCycleConfig 让引擎自己按 cron 清理。
     */
    @PostMapping("/history-clean")
    public ApiResponse<String> historyClean(@RequestParam(defaultValue = "0") long olderThanMillis) {
        Date cutoff = new Date(System.currentTimeMillis() - olderThanMillis);
        var cleaning = processEngine.getProcessEngineConfiguration().getHistoryCleaningManager();
        cleaning.createHistoricProcessInstanceCleaningQuery().finished().finishedBefore(cutoff).delete();
        String batchId = cleaning.createHistoricProcessInstanceCleaningQuery()
                .finished().finishedBefore(cutoff).deleteSequentiallyUsingBatch(100, "flowkit-history-cleaning");
        return ApiResponse.ok("已同步清理至 " + cutoff + "；批量清理批次号=" + batchId);
    }

    /**
     * 挂起指定流程实例。
     */
    @PostMapping("/{id}/suspend")
    public ApiResponse<String> suspend(@PathVariable String id) {
        runtimeService.suspendProcessInstanceById(id);
        return ApiResponse.ok("suspended");
    }

    /**
     * 激活已挂起的流程实例。
     */
    @PostMapping("/{id}/activate")
    public ApiResponse<String> activate(@PathVariable String id) {
        runtimeService.activateProcessInstanceById(id);
        return ApiResponse.ok("activated");
    }

    /**
     * 查询指定运行实例的流程变量。
     */
    @GetMapping("/{id}/variables")
    public ApiResponse<List<Map<String, Object>>> variables(@PathVariable String id) {
        return ApiResponse.ok(runtimeService.getVariables(id).entrySet().stream()
                .map(e -> Map.<String, Object>of("name", e.getKey(), "value", String.valueOf(e.getValue())))
                .toList());
    }

    /**
     * 向指定运行实例写入流程变量。
     */
    @PutMapping("/{id}/variables")
    public ApiResponse<String> putVariable(@PathVariable String id, @RequestBody Map<String, Object> body) {
        runtimeService.setVariables(id, body);
        return ApiResponse.ok("ok");
    }

    /**
     * 查询运行中的流程实例。
     * 返回字段含 processInstanceId（不是 id）、processDefinitionKey、name、suspended、businessKey。
     *
     * @param key 可选，流程定义 key
     * @param businessKey 可选，业务主键
     */
    @GetMapping("/instances")
    public ApiResponse<List<Map<String, Object>>> instances(@RequestParam(required = false) String key,
                                                           @RequestParam(required = false) String businessKey) {
        var q = runtimeService.createProcessInstanceQuery();
        if (key != null && !key.isBlank()) q.processDefinitionKey(key);
        if (businessKey != null && !businessKey.isBlank()) q.processInstanceBusinessKey(businessKey);
        return ApiResponse.ok(q.list().stream().map(this::partial).toList());
    }

    @PostMapping("/t05/start-with-error")
    public ApiResponse<Map<String, Object>> t05(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> vars = body == null ? new LinkedHashMap<>() : new LinkedHashMap<>(body);
        vars.put("triggerError", true);
        return ApiResponse.ok(partial(runtimeService.startProcessInstanceByKey("f05-error-compensation", vars)));
    }


    /**
     * 删除流程实例。默认同时删除历史（含子流程历史）；deleteHistory=false 时只终止运行实例、保留历史。
     *
     * @param id 流程实例 id，与查询接口返回的 processInstanceId 相同
     * @param reason 删除原因，缺省为“手动删除”
     * @param deleteHistory 是否一并删除历史，默认 true
     */
    @DeleteMapping("/instances/{id}")
    @Transactional
    public ApiResponse<Map<String, Object>> deleteInstance(@PathVariable String id,
                                                           @RequestParam(required = false) String reason,
                                                           @RequestParam(defaultValue = "true") boolean deleteHistory) {
        return ApiResponse.ok(deleteProcess(id, reason, deleteHistory, true));
    }

    private Map<String, Object> deleteProcess(String id, String reason, boolean deleteHistory, boolean failIfMissing) {
        if (id == null || id.isBlank()) throw new BizException("processInstanceId 不能为空");
        String r = (reason == null || reason.isBlank()) ? "手动删除" : reason;
        boolean running = runtimeService.createProcessInstanceQuery().processInstanceId(id).singleResult() != null;
        if (running) {
            runtimeService.deleteProcessInstance(id, r);
        }
        boolean deletedHistory = false;
        if (deleteHistory) {
            deletedHistory = deleteHistoricTree(id);
        }
        if (!running && !deletedHistory) {
            if (failIfMissing) throw new BizException("流程实例不存在: " + id);
            return Map.of("processInstanceId", id, "deletedRuntime", false, "deletedHistory", false);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("processInstanceId", id);
        out.put("deletedRuntime", running);
        out.put("deletedHistory", deletedHistory);
        return out;
    }

    private boolean deleteHistoricTree(String id) {
        for (var child : historyService.createHistoricProcessInstanceQuery().superProcessInstanceId(id).list()) {
            deleteHistoricTree(child.getId());
        }
        if (historyService.createHistoricProcessInstanceQuery().processInstanceId(id).singleResult() == null) {
            return false;
        }
        historyService.deleteHistoricProcessInstance(id);
        return true;
    }

    private Map<String, Object> partial(ProcessInstance pi) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("processInstanceId", pi.getId());
        m.put("processDefinitionId", pi.getProcessDefinitionId());
        m.put("processDefinitionKey", pi.getProcessDefinitionKey());
        m.put("businessKey", pi.getBusinessKey());
        m.put("name", pi.getName());
        m.put("suspended", pi.isSuspended());
        return m;
    }
}
