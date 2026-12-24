package cn.axuu.flowkit.admin.model.controller;

import com.fasterxml.jackson.databind.JsonNode;
import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.model.service.TaskService;
import cn.axuu.flowkit.admin.security.LoginPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 任务工作台（M4a）：双引擎聚合待办/已办/我发起 + 认领/转办/委派/办结。 */
@RestController
@RequestMapping("/api/admin/bpm/tasks")
public class TaskController {
    private final TaskService service;
    private final cn.axuu.flowkit.admin.model.service.InstanceService instanceService;
    private final cn.axuu.flowkit.admin.model.service.SignService signService;

    public TaskController(TaskService service, cn.axuu.flowkit.admin.model.service.InstanceService instanceService,
                          cn.axuu.flowkit.admin.model.service.SignService signService) {
        this.service = service;
        this.instanceService = instanceService;
        this.signService = signService;
    }

    @GetMapping("/todo")
    @PreAuthorize("@perm.has('bpm:task:list')")
    public ApiResponse<Map<String, Object>> todo(@AuthenticationPrincipal LoginPrincipal p,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(service.todo(p.username(), service.groupsFor(p.roleCodes(), p.deptId()), p.superAdmin(), page, size));
    }

    @GetMapping("/done")
    @PreAuthorize("@perm.has('bpm:task:list')")
    public ApiResponse<Map<String, Object>> done(@AuthenticationPrincipal LoginPrincipal p,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(service.done(p.username(), page, size));
    }

    @GetMapping("/started")
    @PreAuthorize("@perm.has('bpm:task:list')")
    public ApiResponse<Map<String, Object>> started(@AuthenticationPrincipal LoginPrincipal p,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(service.started(p.username(), page, size));
    }

    @GetMapping("/of/{engine}/{processInstanceId}")
    @PreAuthorize("@perm.has('bpm:instance:list') or @perm.has('bpm:task:list')")
    public ApiResponse<List<Map<String, Object>>> activeTasksOf(@PathVariable String engine,
                                                                @PathVariable String processInstanceId) {
        return ApiResponse.ok(service.activeTasksOf(engine, processInstanceId));
    }

    @GetMapping("/{engine}/{taskId}")
    @PreAuthorize("@perm.has('bpm:task:list')")
    public ApiResponse<Map<String, Object>> detail(@PathVariable String engine, @PathVariable String taskId,
                                                    @AuthenticationPrincipal LoginPrincipal p) {
        return ApiResponse.ok(service.detail(engine, taskId, p == null ? null : p.username()));
    }

    @PostMapping("/{engine}/{taskId}/claim")
    @PreAuthorize("@perm.has('bpm:task:handle')")
    public ApiResponse<Void> claim(@PathVariable String engine, @PathVariable String taskId,
                                   @AuthenticationPrincipal LoginPrincipal p) {
        service.claim(engine, taskId, p.username());
        return ApiResponse.ok(null);
    }

    @PostMapping("/{engine}/{taskId}/unclaim")
    @PreAuthorize("@perm.has('bpm:task:handle')")
    public ApiResponse<Void> unclaim(@PathVariable String engine, @PathVariable String taskId) {
        service.unclaim(engine, taskId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/{engine}/{taskId}/transfer")
    @PreAuthorize("@perm.has('bpm:task:handle')")
    public ApiResponse<Void> transfer(@PathVariable String engine, @PathVariable String taskId,
                                      @RequestBody Map<String, String> body) {
        service.transfer(engine, taskId, body.get("to"));
        return ApiResponse.ok(null);
    }

    @PostMapping("/{engine}/{taskId}/delegate")
    @PreAuthorize("@perm.has('bpm:task:handle')")
    public ApiResponse<Void> delegate(@PathVariable String engine, @PathVariable String taskId,
                                      @AuthenticationPrincipal LoginPrincipal p,
                                      @RequestBody Map<String, String> body) {
        service.delegate(engine, taskId, p.username(), body.get("to"));
        return ApiResponse.ok(null);
    }

    @PostMapping("/{engine}/{taskId}/resolve")
    @PreAuthorize("@perm.has('bpm:task:handle')")
    public ApiResponse<Void> resolve(@PathVariable String engine, @PathVariable String taskId,
                                     @AuthenticationPrincipal LoginPrincipal p) {
        service.resolve(engine, taskId, p.username());
        return ApiResponse.ok(null);
    }

    @GetMapping("/{engine}/{taskId}/returnable-nodes")
    @PreAuthorize("@perm.has('bpm:task:list')")
    public ApiResponse<List<Map<String, String>>> returnableNodes(@PathVariable String engine, @PathVariable String taskId) {
        return ApiResponse.ok(instanceService.returnableNodes(engine, taskId));
    }

    @PostMapping("/{engine}/{taskId}/return")
    @PreAuthorize("@perm.has('bpm:task:return')")
    public ApiResponse<Void> returnTask(@PathVariable String engine, @PathVariable String taskId,
                                        @AuthenticationPrincipal LoginPrincipal p,
                                        @RequestBody Map<String, String> body) {
        instanceService.returnTask(engine, taskId, body.get("toKey"), body.get("reason"), p.username());
        return ApiResponse.ok(null);
    }

    @PostMapping("/{engine}/{taskId}/urge")
    @PreAuthorize("@perm.has('bpm:task:handle')")
    public ApiResponse<Integer> urge(@PathVariable String engine, @PathVariable String taskId,
                                     @AuthenticationPrincipal LoginPrincipal p) {
        return ApiResponse.ok(service.urge(engine, taskId, p.username()));
    }

    @PostMapping("/{engine}/{taskId}/sign")
    @PreAuthorize("@perm.has('bpm:task:sign')")
    public ApiResponse<Object> signCreate(@PathVariable String engine, @PathVariable String taskId,
                                          @AuthenticationPrincipal LoginPrincipal p,
                                          @RequestBody Map<String, Object> body) {
        String type = String.valueOf(body.getOrDefault("type", "before"));
        @SuppressWarnings("unchecked")
        java.util.List<String> users = (java.util.List<String>) body.get("users");
        String reason = body.get("reason") == null ? null : String.valueOf(body.get("reason"));
        return ApiResponse.ok(signService.signCreate(engine, taskId, type, users, reason, p.username()));
    }

    @PostMapping("/{engine}/{subTaskId}/sign-remove")
    @PreAuthorize("@perm.has('bpm:task:sign')")
    public ApiResponse<Void> signRemove(@PathVariable String engine, @PathVariable String subTaskId,
                                        @AuthenticationPrincipal LoginPrincipal p) {
        signService.signRemove(engine, subTaskId, p.username());
        return ApiResponse.ok(null);
    }

    @GetMapping("/{engine}/{taskId}/signs")
    @PreAuthorize("@perm.has('bpm:task:list')")
    public ApiResponse<Object> signs(@PathVariable String engine, @PathVariable String taskId) {
        return ApiResponse.ok(signService.rowsOfParent(engine, taskId));
    }

    @PostMapping("/{engine}/{taskId}/complete")
    @PreAuthorize("@perm.has('bpm:task:handle')")
    public ApiResponse<Void> complete(@PathVariable String engine, @PathVariable String taskId,
                                      @AuthenticationPrincipal LoginPrincipal p,
                                      @RequestBody(required = false) Map<String, Object> body) {
        String message = body == null ? null : (String) body.get("message");
        @SuppressWarnings("unchecked")
        Map<String, Object> vars = body == null ? Map.of() : (Map<String, Object>) body.getOrDefault("variables", Map.of());
        Object nextAssignees = body == null ? null : body.get("nextAssignees");
        service.complete(engine, taskId, p.username(), message, vars, nextAssignees);
        return ApiResponse.ok(null);
    }
}