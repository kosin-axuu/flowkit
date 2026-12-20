package cn.axuu.flowkit.camunda.tour.controller;

import cn.axuu.flowkit.camunda.common.ApiResponse;
import cn.axuu.flowkit.camunda.tour.dto.TaskActionReq;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.camunda.bpm.engine.FormService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.form.FormField;
import org.camunda.bpm.engine.task.Task;
import org.springframework.web.bind.annotation.*;

/**
 * 用户任务全套：列表(受理人/候选人/候选组)、认领/取消认领、完成、委派、解决、嵌入表单字段。
 */
@RestController
@RequestMapping("/api/tour/task")
public class TourTaskController {

    private final TaskService taskService;
    private final FormService formService;

    public TourTaskController(TaskService ts, FormService fs) {
        this.taskService = ts;
        this.formService = fs;
    }

    private Map<String, Object> brief(Task t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.getId());
        m.put("name", t.getName());
        m.put("assignee", t.getAssignee());
        m.put("processInstanceId", t.getProcessInstanceId());
        m.put("taskDefinitionKey", t.getTaskDefinitionKey());
        m.put("suspended", t.isSuspended());
        return m;
    }

    /**
     * 查询待办任务。返回字段里任务 id 名为 id。
     *
     * @param assignee 可选，办理人
     * @param candidate 可选，候选人
     * @param candidateGroup 可选，候选组，例如 resource-admin
     * @param processInstanceId 可选，按流程实例过滤
     * @param businessKey 可选，按业务主键过滤
     */
    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list(@RequestParam(required = false) String assignee,
                                                       @RequestParam(required = false) String candidate,
                                                       @RequestParam(required = false) String candidateGroup,
                                                       @RequestParam(required = false) String processInstanceId,
                                                       @RequestParam(required = false) String businessKey) {
        var q = taskService.createTaskQuery();
        if (assignee != null) q.taskAssignee(assignee);
        if (candidate != null) q.taskCandidateUser(candidate);
        if (candidateGroup != null) q.taskCandidateGroup(candidateGroup);
        if (processInstanceId != null && !processInstanceId.isBlank()) q.processInstanceId(processInstanceId);
        if (businessKey != null && !businessKey.isBlank()) q.processInstanceBusinessKey(businessKey);
        return ApiResponse.ok(q.list().stream().map(this::brief).toList());
    }

    /**
     * 将候选任务认领给指定用户。body: {"userId":"..."}。
     */
    @PostMapping("/{id}/claim")
    public ApiResponse<String> claim(@PathVariable String id, @RequestBody Map<String, String> b) {
        taskService.claim(id, b.get("userId"));
        return ApiResponse.ok("claimed");
    }

    /**
     * 取消认领。
     */
    @PostMapping("/{id}/unclaim")
    public ApiResponse<String> unclaim(@PathVariable String id) {
        taskService.setAssignee(id, null);
        return ApiResponse.ok("unclaimed");
    }

    /**
     * 将任务委派给其他用户。
     */
    @PostMapping("/{id}/delegate")
    public ApiResponse<String> delegate(@PathVariable String id, @RequestBody Map<String, String> b) {
        taskService.delegateTask(id, b.get("userId"));
        return ApiResponse.ok("delegated");
    }

    /**
     * 被委派人完成处理后归还任务。
     */
    @PostMapping("/{id}/resolve")
    public ApiResponse<String> resolve(@PathVariable String id) {
        taskService.resolveTask(id);
        return ApiResponse.ok("resolved");
    }

    /**
     * 完成任务，可附带 outcome 与 variables。
     */
    @PostMapping("/{id}/complete")
    public ApiResponse<String> complete(@PathVariable String id, @RequestBody(required = false) TaskActionReq req) {
        Map<String, Object> vars = new LinkedHashMap<>();
        if (req != null) {
            if (req.variables() != null) vars.putAll(req.variables());
            if (req.outcome() != null) vars.put("outcome", req.outcome());
            if (req.rejectTo() != null) vars.put("rejectTo", req.rejectTo());
            if (req.userId() != null) {
                taskService.setAssignee(id, req.userId());
                taskService.complete(id, vars);
                return ApiResponse.ok("completed-with-assignee");
            }
        }
        taskService.complete(id, vars);
        return ApiResponse.ok("completed");
    }

    /**
     * T11 嵌入表单：读取任务表单字段定义
     */
    @GetMapping("/{id}/form")
    public ApiResponse<List<Map<String, String>>> taskForm(@PathVariable String id) {
        var fd = formService.getTaskFormData(id);
        return ApiResponse.ok(fd.getFormFields().stream().map(f -> Map.of(
                "id", f.getId(), "label", String.valueOf(f.getLabel()),
                "type", f.getType().getName(), "defaultValue", String.valueOf(f.getValue()))).toList());
    }

    /**
     * 开始表单 + 提交开始表单（表单直启流程实例）
     */
    @GetMapping("/start-form/{processDefinitionId}")
    public ApiResponse<List<Map<String, String>>> startForm(@PathVariable String processDefinitionId) {
        var fd = formService.getStartFormData(processDefinitionId);
        return ApiResponse.ok(fd.getFormFields().stream().map(f -> Map.of(
                "id", f.getId(), "label", String.valueOf(f.getLabel()),
                "type", f.getType().getName(), "defaultValue", String.valueOf(f.getValue()))).toList());
    }

    /**
     * 提交启动表单并创建流程实例。
     */
    @PostMapping("/start-form/{processDefinitionId}/submit")
    public ApiResponse<Map<String, Object>> submitStartForm(@PathVariable String processDefinitionId,
                                                            @RequestBody Map<String, Object> props) {
        var pi = formService.submitStartForm(processDefinitionId, props);
        return ApiResponse.ok(Map.of("processInstanceId", pi.getId()));
    }

    /**
     * 提交任务表单并完成任务。
     */
    @PostMapping("/{id}/submit-form")
    public ApiResponse<String> submitTaskForm(@PathVariable String id, @RequestBody Map<String, Object> props) {
        formService.submitTaskForm(id, props);
        return ApiResponse.ok("form-submitted");
    }
}
