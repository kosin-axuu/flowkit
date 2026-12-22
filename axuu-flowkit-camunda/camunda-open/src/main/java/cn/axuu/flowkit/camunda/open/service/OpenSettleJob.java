package cn.axuu.flowkit.camunda.open.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 轮询接入审批与开放业务流是否办结，办结后发码/回调（互不阻塞）。
 */
@Component
public class OpenSettleJob {
    private final OpenAccessService access;
    private final OpenRuntimeService runtime;

    public OpenSettleJob(OpenAccessService access, OpenRuntimeService runtime) {
        this.access = access;
        this.runtime = runtime;
    }

    @Scheduled(fixedDelay = 8000)
    public void tick() {
        try {
            access.settlePending();
        } catch (Exception ignored) {
        }
        try {
            runtime.settlePending();
        } catch (Exception ignored) {
        }
    }
}
