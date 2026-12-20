package cn.axuu.flowkit.flowable.tour.dto;

import java.util.Map;

/**
 * Flowable tour 请求体合集。
 */
public final class Reqs {
    private Reqs() {
    }

    /**
     * 启动流程请求：定义 key、可选租户与变量。
     */
    public record Start(String key, String tenantId, Map<String, Object> variables) {
    }

    /**
     * 完成任务请求：可选认领人、办理结果与变量。
     */
    public record Complete(String userId, String outcome, Map<String, Object> variables) {
    }

    /**
     * 任意跳转请求：从 fromActivityId 跳到 toActivityId。
     */
    public record Jump(String fromActivityId, String toActivityId) {
    }
}
