package cn.axuu.flowkit.open.client;

import cn.axuu.flowkit.open.client.OpenModels.DeployResult;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * FlowKit 开放接入管理接口客户端（HMAC-SHA256 验签，兼容 JDK 8+，直调 {@code /api/open/admin/**}）。
 * <p>
 * 适用于单引擎运维脚本或无 {@code axuu-flowkit-admin} 部署场景；共享密钥取引擎端
 * {@code flowkit.open.admin-secret}（或 {@code flowkit.bridge.hook-secret}）。
 */
public class FlowkitOpenAdminClient {
    private static final TypeReference<List<String>> STR_LIST = new TypeReference<List<String>>() {
    };

    private final String baseUrl;
    private final String secret;
    private final Duration connectTimeout;
    private final Duration readTimeout;
    private final ObjectMapper json;

    public FlowkitOpenAdminClient(String baseUrl, String secret) {
        this(baseUrl, secret, Duration.ofSeconds(5), Duration.ofSeconds(15), new ObjectMapper());
    }

    public FlowkitOpenAdminClient(String baseUrl, String secret, Duration connectTimeout,
                                  Duration readTimeout, ObjectMapper objectMapper) {
        this.baseUrl = FlowkitOpenClient.trimSlash(Objects.requireNonNull(baseUrl, "baseUrl 不能为空"));
        this.secret = Objects.requireNonNull(secret, "secret 不能为空");
        this.connectTimeout = connectTimeout != null ? connectTimeout : Duration.ofSeconds(5);
        this.readTimeout = readTimeout != null ? readTimeout : Duration.ofSeconds(15);
        this.json = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    public JsonNode getBinding() {
        return call("GET", "/api/open/admin/binding", null, null);
    }

    public JsonNode saveBinding(String processKey, String remark) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("processKey", processKey);
        if (remark != null) b.put("remark", remark);
        return call("PUT", "/api/open/admin/binding", null, b);
    }

    public JsonNode listApplies(int page, int size, String status, String systemCode, String env, String tenantId) {
        Map<String, Object> q = new LinkedHashMap<String, Object>();
        q.put("page", page);
        q.put("size", size);
        q.put("status", status);
        q.put("systemCode", systemCode);
        q.put("env", env);
        q.put("tenantId", tenantId);
        return call("GET", "/api/open/admin/applies", q, null);
    }

    public void revokeApply(long id) {
        call("POST", "/api/open/admin/applies/" + id + "/revoke", null, null);
    }

    public void markDelivered(long id) {
        call("POST", "/api/open/admin/applies/" + id + "/delivered", null, null);
    }

    public void retryApplyCallback(long id) {
        call("POST", "/api/open/admin/applies/" + id + "/retry-callback", null, null);
    }

    public JsonNode listAudits(int page, int size, String systemCode, String action) {
        Map<String, Object> q = new LinkedHashMap<String, Object>();
        q.put("page", page);
        q.put("size", size);
        q.put("systemCode", systemCode);
        q.put("action", action);
        return call("GET", "/api/open/admin/audits", q, null);
    }

    public JsonNode listInstances(int page, int size, String systemCode, String env, String tenantId, String status, String businessKey) {
        Map<String, Object> q = new LinkedHashMap<String, Object>();
        q.put("page", page);
        q.put("size", size);
        q.put("systemCode", systemCode);
        q.put("env", env);
        q.put("tenantId", tenantId);
        q.put("status", status);
        q.put("businessKey", businessKey);
        return call("GET", "/api/open/admin/instances", q, null);
    }

    public void retryInstanceCallback(long id) {
        call("POST", "/api/open/admin/instances/" + id + "/retry-callback", null, null);
    }

    public void cancelInstance(String processInstanceId, String reason) {
        Map<String, Object> b = reason == null ? null : Collections.<String, Object>singletonMap("reason", reason);
        call("POST", "/api/open/admin/instances/" + FlowkitOpenClient.enc(processInstanceId) + "/cancel", null, b);
    }

    public List<String> listScopes() {
        JsonNode d = call("GET", "/api/open/admin/scopes", null, null);
        return d == null || d.isNull() ? Collections.<String>emptyList() : json.convertValue(d, STR_LIST);
    }

    /**
     * 使用引擎原生 Java API 部署 BPMN XML（支持可选 {@code tenantId}）。
     */
    public DeployResult deploy(String name, String tenantId, String resourceName, String xml) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("name", name);
        b.put("tenantId", tenantId);
        b.put("resourceName", resourceName);
        b.put("xml", xml);
        JsonNode d = call("POST", "/api/open/admin/deploy", null, b);
        return d == null || d.isNull() ? null : json.convertValue(d, DeployResult.class);
    }

    private JsonNode call(String method, String path, Map<String, Object> query, Object body) {
        String ts = String.valueOf(System.currentTimeMillis());
        String sig = hmac(ts + "." + method.toUpperCase() + "." + path);
        StringBuilder url = new StringBuilder(baseUrl).append(path);
        if (query != null) {
            boolean first = true;
            for (Map.Entry<String, Object> e : query.entrySet()) {
                if (e.getValue() == null || FlowkitOpenClient.isBlank(String.valueOf(e.getValue()))) continue;
                url.append(first ? '?' : '&').append(e.getKey()).append('=').append(FlowkitOpenClient.enc(String.valueOf(e.getValue())));
                first = false;
            }
        }
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("X-FK-Timestamp", ts);
        headers.put("X-FK-Signature", sig);
        return FlowkitOpenClient.send(json, url.toString(), method, connectTimeout, readTimeout, body, headers);
    }

    private String hmac(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] dig = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new FlowkitOpenException(0, "HMAC 签名失败", e);
        }
    }
}
