package cn.axuu.flowkit.open.client;

import cn.axuu.flowkit.open.client.OpenModels.DeployResult;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * FlowKit 开放接入管理接口客户端（HMAC-SHA256 验签，直调 {@code /api/open/admin/**}）。
 * <p>
 * 适用于单引擎运维脚本或无 {@code axuu-flowkit-admin} 部署场景；共享密钥取引擎端
 * {@code flowkit.open.admin-secret}（或 {@code flowkit.bridge.hook-secret}）。
 */
public class FlowkitOpenAdminClient {
    private static final TypeReference<List<String>> STR_LIST = new TypeReference<>() {
    };

    private final String baseUrl;
    private final String secret;
    private final Duration readTimeout;
    private final HttpClient http;
    private final ObjectMapper json;

    public FlowkitOpenAdminClient(String baseUrl, String secret) {
        this(baseUrl, secret, Duration.ofSeconds(5), Duration.ofSeconds(15), new ObjectMapper());
    }

    public FlowkitOpenAdminClient(String baseUrl, String secret, Duration connectTimeout,
                                  Duration readTimeout, ObjectMapper objectMapper) {
        this.baseUrl = FlowkitOpenClient.trimSlash(Objects.requireNonNull(baseUrl, "baseUrl 不能为空"));
        this.secret = Objects.requireNonNull(secret, "secret 不能为空");
        this.readTimeout = readTimeout;
        this.http = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
        this.json = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    public JsonNode getBinding() {
        return call("GET", "/api/open/admin/binding", null, null);
    }

    public JsonNode saveBinding(String processKey, String remark) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("processKey", processKey);
        if (remark != null) b.put("remark", remark);
        return call("PUT", "/api/open/admin/binding", null, b);
    }

    public JsonNode listApplies(int page, int size, String status, String systemCode, String env, String tenantId) {
        Map<String, Object> q = new LinkedHashMap<>();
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
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("page", page);
        q.put("size", size);
        q.put("systemCode", systemCode);
        q.put("action", action);
        return call("GET", "/api/open/admin/audits", q, null);
    }

    public JsonNode listInstances(int page, int size, String systemCode, String env, String tenantId, String status, String businessKey) {
        Map<String, Object> q = new LinkedHashMap<>();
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
        Map<String, Object> b = reason == null ? null : Map.of("reason", reason);
        call("POST", "/api/open/admin/instances/" + FlowkitOpenClient.enc(processInstanceId) + "/cancel", null, b);
    }

    public List<String> listScopes() {
        JsonNode d = call("GET", "/api/open/admin/scopes", null, null);
        return d == null || d.isNull() ? List.of() : json.convertValue(d, STR_LIST);
    }

    // ================= 引擎自治组织与数据权限管理（HMAC） =================

    public JsonNode getOrgConfig() {
        return call("GET", "/api/open/admin/org/config", null, null);
    }

    public JsonNode listOrgDepts(String tenantId) {
        return call("GET", "/api/open/admin/org/depts", tenantId == null ? null : Map.of("tenantId", tenantId), null);
    }

    public JsonNode saveOrgDept(String tenantId, Map<String, Object> dept) {
        return call("POST", "/api/open/admin/org/depts", tenantId == null ? null : Map.of("tenantId", tenantId), dept);
    }

    public void deleteOrgDept(String tenantId, String deptCode) {
        call("DELETE", "/api/open/admin/org/depts/" + FlowkitOpenClient.enc(deptCode),
                tenantId == null ? null : Map.of("tenantId", tenantId), null);
    }

    public JsonNode listOrgUsers(String tenantId, String deptCode, Integer status, String keyword) {
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("tenantId", tenantId);
        q.put("deptCode", deptCode);
        q.put("status", status);
        q.put("keyword", keyword);
        return call("GET", "/api/open/admin/org/users", q, null);
    }

    public JsonNode saveOrgUser(String tenantId, Map<String, Object> user) {
        return call("POST", "/api/open/admin/org/users", tenantId == null ? null : Map.of("tenantId", tenantId), user);
    }

    public void deleteOrgUser(String tenantId, String username) {
        call("DELETE", "/api/open/admin/org/users/" + FlowkitOpenClient.enc(username),
                tenantId == null ? null : Map.of("tenantId", tenantId), null);
    }

    public JsonNode listOrgRoles(String tenantId) {
        return call("GET", "/api/open/admin/org/roles", tenantId == null ? null : Map.of("tenantId", tenantId), null);
    }

    public JsonNode saveOrgRole(String tenantId, Map<String, Object> role) {
        return call("POST", "/api/open/admin/org/roles", tenantId == null ? null : Map.of("tenantId", tenantId), role);
    }

    public void deleteOrgRole(String tenantId, String roleCode) {
        call("DELETE", "/api/open/admin/org/roles/" + FlowkitOpenClient.enc(roleCode),
                tenantId == null ? null : Map.of("tenantId", tenantId), null);
    }

    /**
     * 使用引擎原生 Java API 部署 BPMN XML（支持可选 {@code tenantId}）。
     */
    public DeployResult deploy(String name, String tenantId, String resourceName, String xml) {
        Map<String, Object> b = new LinkedHashMap<>();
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
                if (e.getValue() == null || String.valueOf(e.getValue()).isBlank()) continue;
                url.append(first ? '?' : '&').append(e.getKey()).append('=').append(FlowkitOpenClient.enc(String.valueOf(e.getValue())));
                first = false;
            }
        }
        return FlowkitOpenClient.send(http, json, url.toString(), method, readTimeout, body,
                Map.of("X-FK-Timestamp", ts, "X-FK-Signature", sig));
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
