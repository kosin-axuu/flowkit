package cn.axuu.flowkit.camunda.boot.worker;

import cn.axuu.flowkit.camunda.common.ApiResponse;

import java.util.List;
import java.util.Map;

import org.camunda.bpm.engine.ExternalTaskService;
import org.springframework.web.bind.annotation.*;

/**
 * External Task 协议的手工 REST 演示面（生产可用 camunda-external-task-client 对 camunda-run 的 /engine-rest）：
 * 本端点内部用 ExternalTaskService 复刻 fetchAndLock / complete / handleFailure 三步语义。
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
