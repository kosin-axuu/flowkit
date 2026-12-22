package cn.axuu.flowkit.camunda.tour.controller;

import cn.axuu.flowkit.camunda.common.ApiResponse;
import cn.axuu.flowkit.camunda.tour.dto.StartProcessReq;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.camunda.bpm.engine.HistoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.history.HistoricVariableInstance;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.springframework.web.bind.annotation.*;
import cn.axuu.flowkit.camunda.common.BizException;
import org.springframework.transaction.annotation.Transactional;

/**
 * 流程实例类端点（README 矩阵行：网关/事件/子流程/多实例/异步/脚本/DMN/消息/挂起…）。
 * 注意：Camunda 7 没有 Flowable 式 createProcessInstanceBuilder，启动用
 * startProcessInstanceByKey(key[,tenantId|businessKey][,vars]) + 后置 updateBusinessKey/setName。
 */
@RestController
@RequestMapping("/api/tour/process")
public class TourProcessController {

    private final RuntimeService runtimeService;
    private final HistoryService historyService;

    public TourProcessController(RuntimeService rs, HistoryService hs) {
        this.runtimeService = rs;
        this.historyService = hs;
    }

    /**
     * 按流程定义 key 启动实例，可带 tenantId、businessKey 与变量。
     */
    private ProcessInstance start(String key, String tenantId, Map<String, Object> vars) {
        Map<String, Object> v = vars == null ? Map.of() : vars;
        if (tenantId != null && !tenantId.isBlank()) {
            return runtimeService.startProcessInstanceByKey(key, tenantId, v);
        }
        return runtimeService.startProcessInstanceByKey(key, v);
    }

    /**
     * T01~T16 通用启动入口。body: {"key":"t01-gateways","tenantId":null,"variables":{...}}
     */
    @PostMapping("/start")
    public ApiResponse<Map<String, Object>> start(@RequestBody StartProcessReq req) {
        return ApiResponse.ok(partial(start(req.key(), req.tenantId(), req.variables())));
    }

    /**
     * T07 多实例：传入 members 集合 + loopCardinality
     */
    @PostMapping("/t07/start-multi")
    public ApiResponse<Map<String, Object>> multi(@RequestBody Map<String, Object> body) {
        Map<String, Object> vars = new HashMap<>();
        vars.put("members", body.getOrDefault("members", List.of("zhang", "li", "wang")));
        vars.put("loopCardinality", body.getOrDefault("loopCardinality", 3));
        return ApiResponse.ok(partial(start("t07-multi-instance", null, vars)));
    }

    /**
     * T10 DMN 评估：启动 wrapper 流程，读回决策表输出
     */
    @PostMapping("/t10/evaluate-dmn")
    public ApiResponse<Map<String, Object>> evaluateDmn(@RequestBody Map<String, Object> body) {
        ProcessInstance pi = start("t10-dmn", null, body);
        Map<String, Object> out = new LinkedHashMap<>();
        for (HistoricVariableInstance v : historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(pi.getId()).list()) {
            out.put(v.getVariableName(), v.getValue());
        }
        return ApiResponse.ok(out);
    }

    /**
     * 消息相关：correlate 到消息捕获事件或消息启动事件（T02、biz-budget 也用此入口）
     */
    @PostMapping("/correlate-message")
    public ApiResponse<String> correlateMessage(@RequestBody Map<String, Object> body) {
        String name = (String) body.get("name");
        var corr = runtimeService.createMessageCorrelation(name);
        Object pi = body.get("processInstanceId");
        if (pi != null) corr = corr.processInstanceId((String) pi);
        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) body.get("payload");
        if (payload != null) corr = corr.setVariables(payload);
        corr.correlate();
        return ApiResponse.ok("已投递消息: " + name);
    }

    /**
     * T04 / T20 信号外部广播（触发所有捕获该信号的中间事件或事件子流程）。
     */
    @PostMapping("/signal")
    public ApiResponse<String> signal(@RequestBody Map<String, Object> body) {
        String name = String.valueOf(body.get("name"));
        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) body.get("payload");
        if (payload != null && !payload.isEmpty())
            runtimeService.signalEventReceived(name, payload);
        else
            runtimeService.signalEventReceived(name);
        return ApiResponse.ok("信号已广播: " + name);
    }

    /**
     * 唤醒等待中的 ReceiveTask（Camunda 使用 runtimeService.signal(executionId, vars)）。
     */
    @PostMapping("/receive/{executionId}/trigger")
    public ApiResponse<String> triggerReceive(@PathVariable String executionId,
                                              @RequestBody(required = false) Map<String, Object> vars) {
        if (vars != null && !vars.isEmpty())
            runtimeService.signal(executionId, vars);
        else
            runtimeService.signal(executionId);
        return ApiResponse.ok("ReceiveTask 已唤醒: " + executionId);
    }

    /**
     * Camunda 运行时流程实例修改（createProcessInstanceModification：取消原活动 token 并跳转至目标节点前）。
     */
    @PostMapping("/{id}/modify")
    public ApiResponse<String> modify(@PathVariable String id, @RequestBody Map<String, Object> body) {
        String from = String.valueOf(body.get("fromActivityId"));
        String to = String.valueOf(body.get("toActivityId"));
        runtimeService.createProcessInstanceModification(id)
                .cancelAllForActivity(from)
                .startBeforeActivity(to)
                .execute();
        return ApiResponse.ok("已通过 Modification 跳转 " + from + " -> " + to);
    }

    /**
     * T04 信号：查询消息/事件订阅
     */
    @GetMapping("/message-subscriptions")
    public ApiResponse<List<Map<String, Object>>> messageSubscriptions() {
        return ApiResponse.ok(runtimeService.createEventSubscriptionQuery().list().stream()
                .map(s -> Map.<String, Object>of("type", s.getEventType(), "name", String.valueOf(s.getEventName()),
                        "activity", String.valueOf(s.getActivityId()), "procInst", String.valueOf(s.getProcessInstanceId())))
                .toList());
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
        return ApiResponse.ok(runtimeService.createVariableInstanceQuery().processInstanceIdIn(id).list().stream()
                .map(v -> Map.<String, Object>of("name", String.valueOf(v.getName()), "value", String.valueOf(v.getValue())))
                .toList());
    }

    /**
     * 向指定运行实例写入流程变量。
     */
    @PutMapping("/{id}/variables")
    public ApiResponse<String> putVariable(@PathVariable String id, @RequestBody Map<String, Object> body) {
        body.forEach((k, v) -> runtimeService.setVariable(id, k, v));
        return ApiResponse.ok("ok");
    }

    /**
     * 查询运行中的流程实例。
     * 返回字段含 processInstanceId（不是 id）、processDefinitionKey、suspended、businessKey。
     *
     * @param key         可选，流程定义 key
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

    /**
     * T05 补偿/错误：triggerError=true
     */
    @PostMapping("/t05/start-with-error")
    public ApiResponse<Map<String, Object>> t05(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> vars = body == null ? new HashMap<>() : new HashMap<>(body);
        vars.put("triggerError", true);
        return ApiResponse.ok(partial(start("t05-error-compensation", null, vars)));
    }


    /**
     * 删除流程实例。默认同时删除历史（含子流程历史）；deleteHistory=false 时只终止运行实例、保留历史。
     *
     * @param id            流程实例 id，与查询接口返回的 processInstanceId 相同
     * @param reason        删除原因，缺省为“手动删除”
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
            runtimeService.deleteProcessInstance(id, r, true, true, false, false);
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
        m.put("suspended", pi.isSuspended());
        return m;
    }
}
