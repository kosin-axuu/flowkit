package cn.axuu.flowkit.camunda.boot.worker;

import java.util.concurrent.atomic.AtomicBoolean;

import org.camunda.bpm.engine.ExternalTaskService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 内嵌 External Task Worker（Q16 决策：内嵌+配置开关 flowkit.external-worker.enabled）。
 * 独立线程每 poll-seconds 拉取 topic=audit-report 并完成任务——即“拉任务模式”的标准形态。
 */
@Component
public class AuditReportWorker {
    private static final Logger log = LoggerFactory.getLogger(AuditReportWorker.class);
    private final ExternalTaskService externalTaskService;
    private final AtomicBoolean started = new AtomicBoolean(false);
    @Value("${flowkit.external-worker.enabled:true}")
    boolean enabled;
    @Value("${flowkit.external-worker.poll-seconds:5}")
    int pollSeconds;

    public AuditReportWorker(ExternalTaskService ets) {
        this.externalTaskService = ets;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (!enabled || !started.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    var tasks = externalTaskService.fetchAndLock(3, "embedded-worker")
                            .topic("audit-report", 15_000L).execute();
                    for (var task : tasks) {
                        Thread.sleep(800); // 模拟外部耗时工作
                        externalTaskService.complete(task.getId(), "embedded-worker",
                                java.util.Map.of("echo", "audit-report-generated"));
                        log.info("外部任务完成: {}", task.getId());
                    }
                    Thread.sleep(pollSeconds * 1000L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Exception e) {
                    log.warn("worker 轮询异常(下个周期继续): {}", e.getMessage());
                }
            }
        }, "external-task-worker");
        t.setDaemon(true);
        t.start();
        log.info("External Task worker 已启动 (poll={}s)", pollSeconds);
    }
}
