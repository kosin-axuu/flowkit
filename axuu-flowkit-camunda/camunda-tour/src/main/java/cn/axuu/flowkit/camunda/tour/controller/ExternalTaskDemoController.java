package cn.axuu.flowkit.camunda.tour.controller;

import cn.axuu.flowkit.camunda.common.ApiResponse;

import java.util.List;
import java.util.Map;

import org.camunda.bpm.engine.ExternalTaskService;
import org.springframework.web.bind.annotation.*;

/**
 * External Task 协议的手工 REST 演示面（归属 {@code camunda-tour}；打包移除 {@code -PincludeTour=false} 时随模块一并移除）。
 * 跨语言独立进程 Worker 示例见 {@code axuu-flowkit-camunda/camunda-external-worker-python/}。
 */
@RestController
@RequestMapping("/api/tour/ext-task")
public class ExternalTaskDemoController {

    private final ExternalTaskService externalTaskService;

    public ExternalTaskDemoController(ExternalTaskService ets) {
        this.externalTaskService = ets;
    }

    /**
     * {"workerId":"w-1","fail":true} 取回并锁定 topic=audit-report 的任务；fail=true 则报故障留 2 次重试/30s 退避
     */
    @PostMapping("/fetch")
    public ApiResponse<List<Map<String, Object>>> fetch(@RequestBody Map<String, Object> body) {
        String worker = String.valueOf(body.getOrDefault("workerId", "w-1"));
        boolean fail = Boolean.TRUE.equals(body.get("fail"));
        var tasks = externalTaskService.fetchAndLock(5, worker)
                .topic("audit-report", 10_000L)
                .execute();
        tasks.forEach(t -> {
            if (fail) {
                externalTaskService.handleFailure(t.getId(), worker,
                        "模拟外部服务故障", "stacktrace...", 2, 30_000L);
            } else {
                externalTaskService.complete(t.getId(), worker,
                        Map.of("echo", "external-done-by-" + worker));
            }
        });
        return ApiResponse.ok(tasks.stream().map(t -> Map.<String, Object>of(
                "id", t.getId(), "topic", String.valueOf(t.getTopicName()),
                "retries", String.valueOf(t.getRetries()), "priority", String.valueOf(t.getPriority()))).toList());
    }

    /**
     * 带异常的历史作业（死信视角：retries 耗尽）
     */
    @GetMapping("/failed")
    public ApiResponse<List<String>> failed() {
        return ApiResponse.ok(externalTaskService.createExternalTaskQuery().noRetriesLeft().list().stream()
                .map(t -> t.getId() + " retries=" + t.getRetries() + " err=" + t.getErrorMessage()).toList());
    }
}
