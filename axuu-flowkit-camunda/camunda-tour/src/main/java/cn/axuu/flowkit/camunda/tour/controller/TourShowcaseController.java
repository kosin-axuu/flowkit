package cn.axuu.flowkit.camunda.tour.controller;

import cn.axuu.flowkit.camunda.common.ApiResponse;
import cn.axuu.flowkit.camunda.common.BizException;
import cn.axuu.flowkit.camunda.common.InMemoryAudit;
import org.camunda.bpm.engine.HistoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.runtime.Execution;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.camunda.bpm.engine.task.Task;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * T20 全景综合技术巡展控制器（企业重大采购与应急熔断审批：{@code t20-full-showcase}）。
 * <p>
 * 将 ScriptTask(Groovy)、DMN 决策表、排他/并行网关、嵌入子流程、并行多实例会签、候选组认领、
 * 非中断定时边界催办、终止结束事件、中断消息边界撤单、Camunda 条件边界熔断、非中断信号事件子流程、
 * ReceiveTask 异步回执唤醒、错误边界+补偿回滚以及运行时 Modification 跳转串联在同一条可交互流程中。
 */
@RestController
@RequestMapping("/api/tour/showcase")
public class TourShowcaseController {
    public static final String PROCESS_KEY = "t20-full-showcase";

    private final RuntimeService runtimeService;
    private final TaskService taskService;
    private final HistoryService historyService;

    public TourShowcaseController(RuntimeService runtimeService, TaskService taskService,
                                  HistoryService historyService) {
        this.runtimeService = runtimeService;
        this.taskService = taskService;
        this.historyService = historyService;
    }

    /** 查看综合场景技术覆盖清单与分步调用指引。 */
    @GetMapping("/overview")
    public ApiResponse<Map<String, Object>> overview() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("processKey", PROCESS_KEY);
        info.put("scenario", "企业重大采购与应急熔断全链路审批");
        info.put("technologies", List.of(
                "ExecutionListener（流程启动审计）",
                "ScriptTask / Groovy（含税金额计算与默认值预处理）",
                "DMN BusinessRuleTask（amountTier 自动定级 SMALL/MEDIUM/LARGE）",
                "ExclusiveGateway（小额快速通道 vs 重大采购评审）",
                "Embedded SubProcess + ParallelGateway（并行拆分与汇聚）",
                "Parallel Multi-Instance UserTask + TaskListener（技术/业务多人并行会签）",
                "CandidateGroup + Non-interrupting Timer Boundary（法务候选组复核 + 超时催办）",
                "Terminate End Event（否决时立刻终止子流程/流程）",
                "Interrupting Message Boundary Event（msg-showcase-cancel 紧急撤单）",
                "Camunda Conditional Boundary Event（riskAlert=true 自动风控熔断）",
                "Non-interrupting Signal Event SubProcess（sig-showcase-audit 合规抽查不打断主干）",
                "ReceiveTask（waitPayment 等待外部财务/ERP 打款回调唤醒）",
                "Error Boundary + Compensation（triggerError=true 抛错并自动冲销台账补偿）",
                "Runtime ProcessInstanceModification（运行时任意节点跳转）"
        ));
        info.put("routes", Map.of(
                "1_start", "POST /api/tour/showcase/start  {\"amount\":800000,\"reviewers\":[\"zhang\",\"li\"]}",
                "2_status", "GET  /api/tour/showcase/{pid}/status",
                "3_auditSignal", "POST /api/tour/showcase/{pid}/audit-signal",
                "4_completeTask", "POST /api/tour/showcase/{pid}/complete-task  {\"approved\":true}",
                "5_paymentCallback", "POST /api/tour/showcase/{pid}/payment-callback  {\"triggerError\":false}",
                "alt_cancelMsg", "POST /api/tour/showcase/{pid}/cancel-message",
                "alt_riskAlert", "POST /api/tour/showcase/{pid}/risk-alert"
        ));
        return ApiResponse.ok(info);
    }

    /** 一键启动重大采购综合巡展实例（默认 amount=800000 进入重大采购并行分支；传 <500000 走小额快速通道）。 */
    @PostMapping("/start")
    public ApiResponse<Map<String, Object>> start(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> vars = new LinkedHashMap<>();
        if (body != null) vars.putAll(body);
        vars.putIfAbsent("amount", 800000.0);
        vars.putIfAbsent("taxRate", 0.06);
        vars.putIfAbsent("reviewers", List.of("zhang", "li"));
        String bk = String.valueOf(vars.getOrDefault("businessKey", "PO-" + System.currentTimeMillis()));
        ProcessInstance pi = runtimeService.startProcessInstanceByKey(PROCESS_KEY, bk, vars);
        return ApiResponse.ok(statusOf(pi.getId()));
    }

    /** 一站式查看实例状态、当前待办、事件订阅、变量与最近审计轨迹。 */
    @GetMapping("/{pid}/status")
    public ApiResponse<Map<String, Object>> status(@PathVariable String pid) {
        return ApiResponse.ok(statusOf(pid));
    }

    /** 办理一个在办任务（可指定 taskId，不传则自动取当前第一个待办；如为候选任务自动认领并办理）。 */
    @PostMapping("/{pid}/complete-task")
    public ApiResponse<Map<String, Object>> completeTask(@PathVariable String pid,
                                                         @RequestBody(required = false) Map<String, Object> body) {
        String taskId = body == null ? null : (String) body.get("taskId");
        Task task;
        if (taskId != null && !taskId.isBlank()) {
            task = taskService.createTaskQuery().processInstanceId(pid).taskId(taskId).singleResult();
        } else {
            List<Task> tasks = taskService.createTaskQuery().processInstanceId(pid).orderByTaskCreateTime().asc().list();
            task = tasks.isEmpty() ? null : tasks.get(0);
        }
        if (task == null) throw new BizException("当前实例没有可办理的任务: " + pid);
        if (task.getAssignee() == null) {
            String claimUser = (body != null && body.get("user") != null) ? String.valueOf(body.get("user")) : "fin1";
            taskService.claim(task.getId(), claimUser);
        }
        Map<String, Object> vars = new LinkedHashMap<>();
        if (body != null && body.containsKey("approved")) vars.put("approved", body.get("approved"));
        taskService.complete(task.getId(), vars);
        return ApiResponse.ok(statusOf(pid));
    }

    /** 唤醒 ReceiveTask（模拟财务/ERP 打款回调；可传 triggerError=true 演示入账抛错+补偿回滚）。 */
    @PostMapping("/{pid}/payment-callback")
    public ApiResponse<Map<String, Object>> paymentCallback(@PathVariable String pid,
                                                            @RequestBody(required = false) Map<String, Object> body) {
        Execution exec = runtimeService.createExecutionQuery()
                .processInstanceId(pid).activityId("waitPayment").singleResult();
        if (exec == null) throw new BizException("当前实例未停留在 waitPayment(ReceiveTask) 节点: " + pid);
        Map<String, Object> vars = new LinkedHashMap<>();
        if (body != null) vars.putAll(body);
        vars.putIfAbsent("paymentNo", "PAY-" + System.currentTimeMillis());
        runtimeService.signal(exec.getId(), vars);
        return ApiResponse.ok(statusOf(pid));
    }

    /** 投递紧急撤单消息（触发 reviewSubProcess 上的中断消息边界事件）。 */
    @PostMapping("/{pid}/cancel-message")
    public ApiResponse<Map<String, Object>> cancelMessage(@PathVariable String pid) {
        runtimeService.createMessageCorrelation("msg-showcase-cancel")
                .processInstanceId(pid)
                .setVariable("note", "canceled-by-message")
                .correlate();
        return ApiResponse.ok(statusOf(pid));
    }

    /** 广播合规抽查信号（触发非中断事件子流程，不打断主流程）。 */
    @PostMapping("/{pid}/audit-signal")
    public ApiResponse<Map<String, Object>> auditSignal(@PathVariable String pid) {
        runtimeService.signalEventReceived("sig-showcase-audit", Map.of("note", "audit-signal-snapshot"));
        return ApiResponse.ok(statusOf(pid));
    }

    /** Camunda 独门：写入 riskAlert=true 触发条件边界事件（condRiskCatch）自动风控熔断。 */
    @PostMapping("/{pid}/risk-alert")
    public ApiResponse<Map<String, Object>> riskAlert(@PathVariable String pid) {
        runtimeService.setVariable(pid, "note", "risk-alert-intercepted");
        runtimeService.setVariable(pid, "riskAlert", true);
        return ApiResponse.ok(statusOf(pid));
    }

    private Map<String, Object> statusOf(String pid) {
        ProcessInstance pi = runtimeService.createProcessInstanceQuery().processInstanceId(pid).singleResult();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("processInstanceId", pid);
        out.put("running", pi != null);
        if (pi != null) {
            out.put("businessKey", pi.getBusinessKey());
            out.put("tasks", taskService.createTaskQuery().processInstanceId(pid).list().stream()
                    .map(t -> Map.<String, Object>of(
                            "taskId", t.getId(),
                            "key", String.valueOf(t.getTaskDefinitionKey()),
                            "name", String.valueOf(t.getName()),
                            "assignee", String.valueOf(t.getAssignee())))
                    .toList());
            out.put("activeActivities", runtimeService.getActiveActivityIds(pid));
            out.put("variables", runtimeService.getVariables(pid));
        } else {
            var hpi = historyService.createHistoricProcessInstanceQuery().processInstanceId(pid).singleResult();
            out.put("businessKey", hpi == null ? null : hpi.getBusinessKey());
            out.put("endActivityId", hpi == null ? null : hpi.getEndActivityId());
            Map<String, Object> hvars = new LinkedHashMap<>();
            historyService.createHistoricVariableInstanceQuery().processInstanceId(pid).list()
                    .forEach(v -> hvars.put(v.getVariableName(), v.getValue()));
            out.put("variables", hvars);
        }
        out.put("recentAudit", InMemoryAudit.recent(15));
        return out;
    }
}
