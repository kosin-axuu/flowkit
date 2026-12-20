package cn.axuu.flowkit.flowable.tour.controller;

import cn.axuu.flowkit.flowable.common.ApiResponse;
import cn.axuu.flowkit.flowable.tour.dto.Reqs;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.flowable.engine.FormService;
import org.flowable.engine.TaskService;
import org.flowable.engine.form.FormProperty;
import org.flowable.engine.task.Comment;
import org.flowable.task.api.Task;
import org.springframework.web.bind.annotation.*;

/**
 * 用户任务全套 + 动态表单（F11/F22）。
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
        m.put("formKey", t.getFormKey());
        return m;
    }

    /**
     * 查询待办任务。返回字段里任务 id 名为 id。
     *
     * @param assignee 可选，办理人
     * @param candidate 可选，候选人
     * @param candidateGroup 可选，候选组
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
    public ApiResponse<String> complete(@PathVariable String id, @RequestBody(required = false) Reqs.Complete req) {
        Map<String, Object> vars = new LinkedHashMap<>();
        if (req != null && req.variables() != null) vars.putAll(req.variables());
        if (req != null && req.outcome() != null) vars.put("outcome", req.outcome());
        if (req != null && req.userId() != null) taskService.setAssignee(id, req.userId());
        taskService.complete(id, vars);
        return ApiResponse.ok("completed");
    }

    /**
     * 任务批注（Flowable 特色：Comment 与附件）
     */
    @PostMapping("/{id}/comment")
    public ApiResponse<String> comment(@PathVariable String id, @RequestBody Map<String, String> b) {
        taskService.addComment(id, null, b.get("text"));
        return ApiResponse.ok("ok");
    }

    /**
     * 查询任务评论。
     */
    @GetMapping("/{id}/comments")
    public ApiResponse<List<String>> comments(@PathVariable String id) {
        Task t = taskService.createTaskQuery().taskId(id).singleResult();
        String pi = t == null ? null : t.getProcessInstanceId();
        return ApiResponse.ok(pi == null ? List.of()
                : taskService.getProcessInstanceComments(pi).stream().map(Comment::getFullMessage).toList());
    }

    /**
     * 经典 FormService：表单字段定义（F11 用 BPMN 内嵌 formProperty；F22 用 formKey 动态表单）
     */
    @GetMapping("/{id}/form-properties")
    public ApiResponse<List<Map<String, String>>> formProperties(@PathVariable String id) {
        var fd = formService.getTaskFormData(id);
        return ApiResponse.ok(fd.getFormProperties().stream().map(p -> Map.of(
                "id", p.getId(), "name", String.valueOf(p.getName()),
                "type", p.getType().getName(), "required", String.valueOf(p.isRequired()),
                "value", String.valueOf(p.getValue()))).toList());
    }

    /**
     * 提交任务表单并完成任务。
     */
    @PostMapping("/{id}/submit-form")
    public ApiResponse<String> submitForm(@PathVariable String id, @RequestBody Map<String, String> props) {
        formService.submitTaskFormData(id, props);
        return ApiResponse.ok("form-submitted");
    }

    /**
     * 读取流程启动表单字段。
     */
    @GetMapping("/start-form/{processDefinitionId}")
    public ApiResponse<List<Map<String, String>>> startForm(@PathVariable String processDefinitionId) {
        var fd = formService.getStartFormData(processDefinitionId);
        return ApiResponse.ok(fd.getFormProperties().stream().map(p -> Map.of(
                "id", p.getId(), "name", String.valueOf(p.getName()),
                "type", p.getType().getName(), "required", String.valueOf(p.isRequired()))).toList());
    }

    /**
     * 提交启动表单并创建流程实例。
     */
    @PostMapping("/start-form/{processDefinitionId}/submit")
    public ApiResponse<Map<String, Object>> submitStartForm(@PathVariable String processDefinitionId,
                                                            @RequestBody Map<String, String> props) {
        var pi = formService.submitStartFormData(processDefinitionId, props);
        return ApiResponse.ok(Map.of("processInstanceId", pi.getId()));
    }
}
