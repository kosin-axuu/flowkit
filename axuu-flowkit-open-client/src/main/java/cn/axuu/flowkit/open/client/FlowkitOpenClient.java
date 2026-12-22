package cn.axuu.flowkit.open.client;

import cn.axuu.flowkit.open.client.OpenModels.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * FlowKit 开放接口 Java 客户端（零引擎依赖、零 Spring 依赖、线程安全）。
 * <p>
 * 面向 Camunda / Flowable 任一单引擎实例的 {@code /api/open/**}：
 * <ul>
 *   <li>接入申请与状态查询免鉴权（{@link #submitApply}、{@link #getApplyStatus}）；</li>
 *   <li>运行接口统一携带 {@code X-FK-App}、{@code X-FK-Client} 与 {@code X-FK-Operator}，适合作为单例 Bean 复用，每次调用传入当前 {@code operator}。</li>
 * </ul>
 */
public class FlowkitOpenClient {
    private static final TypeReference<List<InstanceInfo>> INST_LIST = new TypeReference<>() {
    };
    private static final TypeReference<List<ReturnableNode>> NODE_LIST = new TypeReference<>() {
    };
    private static final TypeReference<List<Map<String, Object>>> MAP_LIST = new TypeReference<>() {
    };
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final String baseUrl;
    private final String authCode;
    private final String client;
    private final Duration readTimeout;
    private final HttpClient http;
    private final ObjectMapper json;

    private FlowkitOpenClient(String baseUrl, String authCode, String client, Duration readTimeout,
                              HttpClient http, ObjectMapper json) {
        this.baseUrl = trimSlash(Objects.requireNonNull(baseUrl, "baseUrl 不能为空"));
        this.authCode = authCode == null ? "" : authCode.trim();
        this.client = (client == null || client.isBlank()) ? OpenScopes.CLIENT_SERVER : client.trim();
        this.readTimeout = readTimeout;
        this.http = http;
        this.json = json;
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * 复用底层 {@link HttpClient} 与 {@link ObjectMapper}，切换授权码或调用端。
     */
    public FlowkitOpenClient withAuth(String authCode, String client) {
        return new FlowkitOpenClient(this.baseUrl, authCode, client == null ? this.client : client,
                this.readTimeout, this.http, this.json);
    }

    // ================= 接入申请（免鉴权） =================

    /**
     * 提交接入申请（{@code POST /api/open/access-applications}）。
     */
    public ApplyResult submitApply(AccessApplyReq req) {
        return convert(callPublic("POST", "/api/open/access-applications", req), ApplyResult.class);
    }

    /**
     * 查询接入申请状态（不含明文授权码，{@code GET /api/open/access-applications/{applyNo}}）。
     */
    public ApplyStatus getApplyStatus(String applyNo) {
        return convert(callPublic("GET", "/api/open/access-applications/" + enc(applyNo), null), ApplyStatus.class);
    }

    // ================= 实例（需授权码） =================

    /**
     * 发起流程实例（所需权限：{@code instance:start}；支持可选幂等键）。
     */
    public StartResult startInstance(String operator, StartInstanceReq req, String idempotencyKey) {
        return convert(call("POST", "/api/open/instances/start", operator, idempotencyKey, req), StartResult.class);
    }

    /**
     * 发起流程实例（无幂等键）。
     */
    public StartResult startInstance(String operator, StartInstanceReq req) {
        return startInstance(operator, req, null);
    }

    /**
     * 按业务单号查询流程实例列表（所需权限：{@code instance:query}）。
     */
    public List<InstanceInfo> queryInstances(String operator, String businessKey) {
        return convert(call("GET", "/api/open/instances?businessKey=" + enc(businessKey), operator, null, null), INST_LIST);
    }

    /**
     * 按操作人数据权限分页查询开放业务实例（所需权限：{@code instance:query}）。
     */
    public JsonNode pageInstances(String operator, int page, int size, String status, String businessKey) {
        StringBuilder path = new StringBuilder("/api/open/instances/page?page=" + page + "&size=" + size);
        if (status != null && !status.isBlank()) path.append("&status=").append(enc(status));
        if (businessKey != null && !businessKey.isBlank()) path.append("&businessKey=").append(enc(businessKey));
        return call("GET", path.toString(), operator, null, null);
    }

    // ================= 引擎自治组织与权限同步（需 org:query / org:sync） =================

    public JsonNode getIdentityConfig(String operator) {
        return call("GET", "/api/open/org/identity-config", operator, null, null);
    }

    public JsonNode listOrgDepts(String operator) {
        return call("GET", "/api/open/org/depts", operator, null, null);
    }

    public JsonNode listOrgUsers(String operator, String deptCode, Integer status, String keyword) {
        StringBuilder path = new StringBuilder("/api/open/org/users?");
        if (deptCode != null && !deptCode.isBlank()) path.append("deptCode=").append(enc(deptCode)).append("&");
        if (status != null) path.append("status=").append(status).append("&");
        if (keyword != null && !keyword.isBlank()) path.append("keyword=").append(enc(keyword)).append("&");
        return call("GET", path.toString(), operator, null, null);
    }

    public JsonNode listOrgRoles(String operator) {
        return call("GET", "/api/open/org/roles", operator, null, null);
    }

    public JsonNode syncOrgDepts(String operator, String mode, List<Map<String, Object>> items) {
        return call("POST", "/api/open/org/sync/depts", operator, null, Map.of("mode", mode == null ? "INCREMENTAL" : mode, "items", items));
    }

    public JsonNode syncOrgUsers(String operator, String mode, List<Map<String, Object>> items) {
        return call("POST", "/api/open/org/sync/users", operator, null, Map.of("mode", mode == null ? "INCREMENTAL" : mode, "items", items));
    }

    public JsonNode syncOrgRoles(String operator, String mode, List<Map<String, Object>> items) {
        return call("POST", "/api/open/org/sync/roles", operator, null, Map.of("mode", mode == null ? "INCREMENTAL" : mode, "items", items));
    }

    /**
     * 查询指定实例当前在办任务（所需权限：{@code task:query}）。
     */
    public List<Map<String, Object>> getInstanceTasks(String operator, String processInstanceId) {
        return convert(call("GET", "/api/open/instances/" + enc(processInstanceId) + "/tasks", operator, null, null), MAP_LIST);
    }

    /**
     * 查询流程实例流转轨迹与审批意见（所需权限：{@code instance:query}）。
     */
    public JsonNode getInstanceTrace(String operator, String processInstanceId) {
        return call("GET", "/api/open/instances/" + enc(processInstanceId) + "/trace", operator, null, null);
    }

    /**
     * 读取流程实例变量（在途读运行变量，已办结读历史变量；所需权限：{@code instance:query}）。
     */
    public Map<String, Object> getVariables(String operator, String processInstanceId) {
        return convert(call("GET", "/api/open/instances/" + enc(processInstanceId) + "/variables", operator, null, null), MAP_TYPE);
    }

    /**
     * 写入/覆盖在途实例变量（所需权限：{@code instance:variable}）。
     */
    public Map<String, Object> setVariables(String operator, String processInstanceId, Map<String, Object> variables) {
        return convert(call("PUT", "/api/open/instances/" + enc(processInstanceId) + "/variables",
                operator, null, Map.of("variables", variables == null ? Map.of() : variables)), MAP_TYPE);
    }

    /**
     * 撤回本人在该实例最近办结的节点（要求后继未认领；所需权限：{@code instance:withdraw}）。
     */
    public void withdraw(String operator, String processInstanceId) {
        call("POST", "/api/open/instances/" + enc(processInstanceId) + "/withdraw", operator, null, null);
    }

    /**
     * 手动抄送流程实例（所需权限：{@code task:cc}），返回实际抄送人数。
     */
    public int cc(String operator, String processInstanceId, CcReq req) {
        JsonNode d = call("POST", "/api/open/instances/" + enc(processInstanceId) + "/cc", operator, null, req);
        return d == null || d.isNull() ? 0 : d.asInt();
    }

    // ================= 任务（需授权码） =================

    /**
     * 查询当前操作人待办任务（所需权限：{@code task:query}；{@code businessKey} 可空）。
     */
    public List<Map<String, Object>> todoTasks(String operator, String businessKey) {
        String q = (businessKey == null || businessKey.isBlank()) ? "" : "?businessKey=" + enc(businessKey);
        return convert(call("GET", "/api/open/tasks/todo" + q, operator, null, null), MAP_LIST);
    }

    /**
     * 查询当前操作人已办任务（所需权限：{@code task:query}；{@code businessKey} 可空）。
     */
    public List<Map<String, Object>> doneTasks(String operator, String businessKey) {
        String q = (businessKey == null || businessKey.isBlank()) ? "" : "?businessKey=" + enc(businessKey);
        return convert(call("GET", "/api/open/tasks/done" + q, operator, null, null), MAP_LIST);
    }

    /**
     * 按业务单号查询所有在途实例当前任务（所需权限：{@code task:query}）。
     */
    public List<Map<String, Object>> tasksByBusinessKey(String operator, String businessKey) {
        return convert(call("GET", "/api/open/tasks?businessKey=" + enc(businessKey), operator, null, null), MAP_LIST);
    }

    /**
     * 认领候选任务（所需权限：{@code task:claim}）。
     */
    public void claimTask(String operator, String taskId) {
        call("POST", "/api/open/tasks/" + enc(taskId) + "/claim", operator, null, null);
    }

    /**
     * 取消认领任务（所需权限：{@code task:claim}）。
     */
    public void unclaimTask(String operator, String taskId) {
        call("POST", "/api/open/tasks/" + enc(taskId) + "/unclaim", operator, null, null);
    }

    /**
     * 办理（完成）任务（所需权限：{@code task:complete}；{@code req} 可空）。
     */
    public void completeTask(String operator, String taskId, CompleteTaskReq req) {
        call("POST", "/api/open/tasks/" + enc(taskId) + "/complete", operator, null, req);
    }

    /**
     * 查询当前任务可退回的上游节点列表（所需权限：{@code task:query}）。
     */
    public List<ReturnableNode> returnableNodes(String operator, String taskId) {
        return convert(call("GET", "/api/open/tasks/" + enc(taskId) + "/returnable-nodes", operator, null, null), NODE_LIST);
    }

    /**
     * 退回任务至指定上游节点（所需权限：{@code task:return}）。
     */
    public void returnTask(String operator, String taskId, ReturnTaskReq req) {
        call("POST", "/api/open/tasks/" + enc(taskId) + "/return", operator, null, req);
    }

    /**
     * 转办任务（所需权限：{@code task:transfer}）。
     */
    public void transferTask(String operator, String taskId, String toUser) {
        call("POST", "/api/open/tasks/" + enc(taskId) + "/transfer", operator, null, Map.of("to", toUser));
    }

    /**
     * 委派任务（所需权限：{@code task:delegate}）。
     */
    public void delegateTask(String operator, String taskId, String toUser) {
        call("POST", "/api/open/tasks/" + enc(taskId) + "/delegate", operator, null, Map.of("to", toUser));
    }

    /**
     * 归还被委派的任务（所需权限：{@code task:delegate}）。
     */
    public void resolveTask(String operator, String taskId) {
        call("POST", "/api/open/tasks/" + enc(taskId) + "/resolve", operator, null, null);
    }

    /**
     * 催办当前在办任务（所需权限：{@code task:urge}），返回实际通知人数。
     */
    public int urgeTask(String operator, String taskId) {
        JsonNode d = call("POST", "/api/open/tasks/" + enc(taskId) + "/urge", operator, null, null);
        return d == null || d.isNull() ? 0 : d.asInt();
    }

    /**
     * 前加签 / 后加签（所需权限：{@code task:sign}），返回该父任务全部加签记录。
     */
    public List<Map<String, Object>> signTask(String operator, String taskId, SignTaskReq req) {
        return convert(call("POST", "/api/open/tasks/" + enc(taskId) + "/sign", operator, null, req), MAP_LIST);
    }

    /**
     * 减签：取消尚未办理的加签子任务（所需权限：{@code task:sign}）。
     */
    public void removeSign(String operator, String subTaskId) {
        call("POST", "/api/open/tasks/" + enc(subTaskId) + "/sign-remove", operator, null, null);
    }

    /**
     * 查询父任务下的全部加签记录（所需权限：{@code task:query}）。
     */
    public List<Map<String, Object>> signRecords(String operator, String taskId) {
        return convert(call("GET", "/api/open/tasks/" + enc(taskId) + "/signs", operator, null, null), MAP_LIST);
    }

    // ================= 底层 HTTP =================

    private JsonNode callPublic(String method, String path, Object body) {
        return send(http, json, baseUrl + path, method, readTimeout, body, Map.of());
    }

    private JsonNode call(String method, String path, String operator, String idemKey, Object body) {
        if (authCode.isBlank()) throw new FlowkitOpenException(0, "未配置 authCode（X-FK-App）");
        if (operator == null || operator.isBlank())
            throw new FlowkitOpenException(0, "operator（X-FK-Operator）不能为空");
        Map<String, String> headers = new java.util.LinkedHashMap<>();
        headers.put("X-FK-App", authCode);
        headers.put("X-FK-Client", client);
        headers.put("X-FK-Operator", operator.trim());
        if (idemKey != null && !idemKey.isBlank()) headers.put("Idempotency-Key", idemKey.trim());
        return send(http, json, baseUrl + path, method, readTimeout, body, headers);
    }

    static JsonNode send(HttpClient http, ObjectMapper json, String url, String method,
                         Duration readTimeout, Object body, Map<String, String> headers) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                    .timeout(readTimeout)
                    .header("Accept", "application/json");
            headers.forEach(b::header);
            if (body != null) {
                b.header("Content-Type", "application/json; charset=UTF-8");
                b.method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body), StandardCharsets.UTF_8));
            } else {
                b.method(method, HttpRequest.BodyPublishers.noBody());
            }
            HttpResponse<String> resp = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int code = resp.statusCode();
            String raw = resp.body();
            JsonNode tree = (raw == null || raw.isBlank()) ? null : tryRead(json, raw);
            if (code >= 400) {
                String msg = (tree != null && tree.hasNonNull("error")) ? tree.get("error").asText() : ("HTTP " + code + ": " + raw);
                throw new FlowkitOpenException(code, msg);
            }
            if (tree != null && !tree.path("ok").asBoolean(true)) {
                throw new FlowkitOpenException(code, tree.path("error").asText("引擎返回失败"));
            }
            return tree == null ? null : tree.get("data");
        } catch (FlowkitOpenException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FlowkitOpenException(0, "请求被中断: " + url, e);
        } catch (IOException e) {
            throw new FlowkitOpenException(0, "请求 FlowKit 失败(" + url + "): " + e.getMessage(), e);
        }
    }

    private static JsonNode tryRead(ObjectMapper json, String raw) {
        try {
            return json.readTree(raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    private <T> T convert(JsonNode node, Class<T> type) {
        return (node == null || node.isNull()) ? null : json.convertValue(node, type);
    }

    private <T> T convert(JsonNode node, TypeReference<T> type) {
        return (node == null || node.isNull()) ? null : json.convertValue(node, type);
    }

    static String enc(String s) {
        return URLEncoder.encode(Objects.requireNonNull(s, "参数不能为空"), StandardCharsets.UTF_8);
    }

    static String trimSlash(String s) {
        String u = s.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    public static final class Builder {
        private String baseUrl;
        private String authCode;
        private String client = OpenScopes.CLIENT_SERVER;
        private Duration connectTimeout = Duration.ofSeconds(5);
        private Duration readTimeout = Duration.ofSeconds(15);
        private ObjectMapper objectMapper;

        /**
         * 目标引擎根地址，例如 {@code http://localhost:10082} 或 {@code http://localhost:10081}（不含 {@code /api/open}）。
         */
        public Builder baseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
            return this;
        }

        /**
         * 应用授权码（格式 {@code fk_...}）；仅调用接入申请/状态查询时可不填。
         */
        public Builder authCode(String authCode) {
            this.authCode = authCode;
            return this;
        }

        /**
         * 调用端标识（默认 {@code server}）：{@code web} / {@code app} / {@code server}。
         */
        public Builder client(String client) {
            this.client = client;
            return this;
        }

        public Builder connectTimeout(Duration timeout) {
            this.connectTimeout = timeout;
            return this;
        }

        public Builder readTimeout(Duration timeout) {
            this.readTimeout = timeout;
            return this;
        }

        public Builder objectMapper(ObjectMapper mapper) {
            this.objectMapper = mapper;
            return this;
        }

        public FlowkitOpenClient build() {
            HttpClient hc = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
            ObjectMapper om = objectMapper != null ? objectMapper : new ObjectMapper();
            return new FlowkitOpenClient(baseUrl, authCode, client, readTimeout, hc, om);
        }
    }
}
