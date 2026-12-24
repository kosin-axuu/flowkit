package cn.axuu.flowkit.flowable.open.engine;

import cn.axuu.flowkit.flowable.common.BizException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 开放流程节点级回调调度器（Flowable 侧，与 Camunda {@code OpenTaskHookService} 完全对称）：
 * <ul>
 *   <li>{@code task.created}：任务创建到达某节点时，异步推送通知给业务方 {@code callbackUrl}（不影响引擎事务）；</li>
 *   <li>{@code task.before_complete}：任务办理（含业务端 SDK 与 Admin 后台点击同意/办理）前，同步请求业务方校验门禁；
 *       返回 {@code {"allow": false, "reason": "..."}} 时抛出 {@link BizException} 回滚事务，任务停留在当前节点。</li>
 * </ul>
 */
@Component
public class OpenTaskHookService {
    private static final Logger log = LoggerFactory.getLogger(OpenTaskHookService.class);

    /** 流程变量键：实例级/授权级回调地址（为空时不触发节点回调与门禁） */
    public static final String VAR_CALLBACK_URL = "_flowkit_callback_url";
    /** 流程变量键：开放接口发起时记录的流程定义 key */
    public static final String VAR_PROCESS_KEY = "_flowkit_process_key";
    /** 流程变量键：开放接口发起时记录的业务单号 */
    public static final String VAR_BUSINESS_KEY = "_flowkit_business_key";

    private final ObjectMapper json;
    private final HttpClient http;
    private final ExecutorService asyncPool;

    /** 是否开启任务创建到达节点时的异步回调（event=task.created），默认开启 */
    @Value("${flowkit.open.task-created-callback-enabled:true}")
    private boolean taskCreatedEnabled = true;

    /** 是否开启任务办理前的同步业务门禁校验（event=task.before_complete），默认开启 */
    @Value("${flowkit.open.task-guard-enabled:true}")
    private boolean taskGuardEnabled = true;

    /** 业务门禁服务不可达或超时时的兜底策略：false=默认拦截防绕过，true=放行并记警告 */
    @Value("${flowkit.open.task-guard-fail-open:false}")
    private boolean taskGuardFailOpen = false;

    /** 同步门禁 HTTP 请求超时时间（毫秒），默认 5000ms */
    @Value("${flowkit.open.task-guard-timeout-ms:5000}")
    private long taskGuardTimeoutMs = 5000L;

    public OpenTaskHookService(ObjectMapper json) {
        this.json = json;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        this.asyncPool = Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "fk-flowable-task-hook");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * 异步推送 {@code event = "task.created"} 节点到达事件（最佳努力，不阻塞或回滚引擎事务）。
     */
    public void onTaskCreatedAsync(String callbackUrl, String processKey, String businessKey,
                                   String processInstanceId, String taskId, String nodeKey,
                                   String nodeName, String assignee,
                                   List<String> candidateUsers, List<String> candidateGroups) {
        if (!taskCreatedEnabled || callbackUrl == null || callbackUrl.isBlank()) return;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", "task.created");
        payload.put("engine", "flowable");
        payload.put("processKey", processKey);
        payload.put("businessKey", businessKey);
        payload.put("processInstanceId", processInstanceId);
        payload.put("taskId", taskId);
        payload.put("nodeKey", nodeKey);
        payload.put("nodeName", nodeName);
        payload.put("assignee", assignee);
        payload.put("candidateUsers", candidateUsers == null ? List.of() : candidateUsers);
        payload.put("candidateGroups", candidateGroups == null ? List.of() : candidateGroups);

        CompletableFuture.runAsync(() -> {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(callbackUrl))
                        .timeout(Duration.ofSeconds(5))
                        .header("Content-Type", "application/json; charset=UTF-8")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload), StandardCharsets.UTF_8))
                        .build();
                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() >= 400) {
                    log.warn("推送 task.created 回调返回非 2xx status={} url={} nodeKey={} bk={}",
                            resp.statusCode(), callbackUrl, nodeKey, businessKey);
                }
            } catch (Exception e) {
                log.warn("推送 task.created 回调失败 url={} nodeKey={} bk={} err={}",
                        callbackUrl, nodeKey, businessKey, e.getMessage());
            }
        }, asyncPool);
    }

    /**
     * 同步调用业务方 {@code event = "task.before_complete"} 前置门禁校验。
     * <p>
     * 兼容旧回调端点：仅当业务方显式返回 {@code {"allow": false, "reason": "..."}}（或非 2xx 且 fail-open=false）时拦截。
     */
    public void checkBeforeComplete(String callbackUrl, String processKey, String businessKey,
                                    String processInstanceId, String taskId, String nodeKey,
                                    String nodeName, String assignee, Boolean approved,
                                    Map<String, Object> variables) {
        if (!taskGuardEnabled || callbackUrl == null || callbackUrl.isBlank()) return;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", "task.before_complete");
        payload.put("engine", "flowable");
        payload.put("processKey", processKey);
        payload.put("businessKey", businessKey);
        payload.put("processInstanceId", processInstanceId);
        payload.put("taskId", taskId);
        payload.put("nodeKey", nodeKey);
        payload.put("nodeName", nodeName);
        payload.put("assignee", assignee);
        payload.put("approved", approved);
        payload.put("variables", sanitizeVariables(variables));

        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(callbackUrl))
                    .timeout(Duration.ofMillis(Math.max(1000L, taskGuardTimeoutMs)))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            String raw = resp.body();
            JsonNode tree = (raw == null || raw.isBlank()) ? null : tryRead(raw);
            if (resp.statusCode() >= 400) {
                String msg = extractReason(tree, "HTTP " + resp.statusCode());
                if (!taskGuardFailOpen) {
                    throw new BizException("节点[" + nodeKey + "]前置校验拒绝: " + msg);
                }
                log.warn("节点前置校验返回非 2xx（已配置 fail-open 放行）nodeKey={} bk={} msg={}", nodeKey, businessKey, msg);
                return;
            }
            if (tree != null && tree.has("allow") && !tree.get("allow").asBoolean(true)) {
                String reason = extractReason(tree, "前置业务校验未通过，节点[" + nodeKey + "]暂不能审批通过");
                throw new BizException(reason);
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            if (!taskGuardFailOpen) {
                throw new BizException("节点[" + nodeKey + "]前置校验调用失败: " + e.getMessage());
            }
            log.warn("节点前置校验调用异常（已配置 fail-open 放行）url={} nodeKey={} bk={} err={}",
                    callbackUrl, nodeKey, businessKey, e.getMessage());
        }
    }

    private JsonNode tryRead(String raw) {
        try {
            return json.readTree(raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String extractReason(JsonNode tree, String fallback) {
        if (tree == null) return fallback;
        for (String field : List.of("reason", "error", "message")) {
            if (tree.hasNonNull(field)) {
                String s = tree.get(field).asText("").trim();
                if (!s.isEmpty()) return s;
            }
        }
        return fallback;
    }

    private static Map<String, Object> sanitizeVariables(Map<String, Object> vars) {
        if (vars == null || vars.isEmpty()) return Map.of();
        Map<String, Object> clean = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : vars.entrySet()) {
            String k = entry.getKey();
            if (k == null || k.startsWith("_flowkit_")) continue;
            Object v = entry.getValue();
            if (v == null || v instanceof String || v instanceof Number || v instanceof Boolean
                    || v instanceof List<?> || v instanceof Map<?, ?>) {
                clean.put(k, v);
            } else {
                clean.put(k, String.valueOf(v));
            }
        }
        return clean;
    }
}
