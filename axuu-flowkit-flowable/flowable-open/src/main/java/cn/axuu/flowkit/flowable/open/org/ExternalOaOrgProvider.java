package cn.axuu.flowkit.flowable.open.org;

import cn.axuu.flowkit.flowable.common.BizException;
import cn.axuu.flowkit.flowable.open.config.OpenOrgDirectoryProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * PUBLIC_OA 的组织目录提供者：HTTP 调公司公共人事 OA，短 TTL 缓存，失败即阻断（fail-closed）。
 * <p>与 axuu-flowkit-oa-mock 的 /api/oa/** 契约对齐；可选 HMAC-SHA256 签名，签名串包含原始查询串。</p>
 */
@Component
public class ExternalOaOrgProvider implements OrgDirectoryProvider {
    private static final int MAX_CACHE_ENTRIES = 2048;

    private final OpenOrgDirectoryProperties props;
    private final ObjectMapper json;
    private final RestClient http;
    private final String baseUrl;
    private final ConcurrentHashMap<String, CacheEntry> cache = new ConcurrentHashMap<>();
    private final Object loadLock = new Object();

    public ExternalOaOrgProvider(OpenOrgDirectoryProperties props, ObjectMapper json) {
        this.props = props;
        this.json = json;
        String raw = props.getBaseUrl() == null ? "" : props.getBaseUrl().trim();
        while (raw.endsWith("/")) raw = raw.substring(0, raw.length() - 1);
        this.baseUrl = raw;
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(props.getConnectTimeoutMs());
        rf.setReadTimeout(props.getReadTimeoutMs());
        this.http = RestClient.builder().requestFactory(rf).build();
    }

    public void clearCache() { cache.clear(); }

    @Override
    public boolean isUserActive(String tenantId, String username) {
        return user(username).map(u -> rowActive(u)).orElse(false);
    }

    @Override
    public boolean isRoleActive(String tenantId, String roleCode) {
        String code = text(roleCode);
        if (code == null) return false;
        return listRoles(tenantId).stream().anyMatch(r -> code.equalsIgnoreCase(text(r.get("roleCode"))) && rowActive(r));
    }

    @Override
    public boolean isDeptActive(String tenantId, String deptCode) {
        String code = text(deptCode);
        if (code == null) return false;
        return listDepts(tenantId).stream().anyMatch(d -> code.equalsIgnoreCase(text(d.get("deptCode"))) && rowActive(d));
    }

    @Override
    public boolean isPositionActive(String tenantId, String positionCode) {
        String code = text(positionCode);
        if (code == null) return false;
        return listPositions(tenantId).stream().anyMatch(p -> code.equalsIgnoreCase(text(p.get("positionCode"))) && rowActive(p));
    }

    @Override
    public String resolveUserDept(String tenantId, String username) {
        return user(username).map(u -> text(u.get("deptCode"))).orElse(null);
    }

    @Override
    public String resolveActiveDeptLeader(String tenantId, String username) {
        String u = text(username);
        if (u == null) return null;
        Optional<String> leader = cached("leader:" + u, () -> {
            Map<String, Object> data = mapData("GET", "/api/oa/users/" + enc(u) + "/dept-leader", null);
            return Optional.ofNullable(text(data.get("leaderUser")));
        });
        return leader.orElse(null);
    }

    @Override
    public DataScope resolveDataScope(String tenantId, String username) {
        return user(username).map(u -> {
            boolean all = bool(u.get("allData")) || "ALL".equalsIgnoreCase(text(u.get("dataScope")));
            LinkedHashSet<String> depts = new LinkedHashSet<>();
            Object raw = u.get("visibleDeptCodes");
            if (raw instanceof Collection<?> col) {
                for (Object item : col) {
                    String dc = text(item);
                    if (dc != null) depts.add(dc);
                }
            }
            return new DataScope(all, depts, text(username));
        }).orElseGet(() -> new DataScope(false, Set.of(), text(username)));
    }

    @Override
    public List<String> resolveUserGroups(String tenantId, String username) {
        Optional<Map<String, Object>> found = user(username);
        if (found.isEmpty()) return List.of();
        Map<String, Object> u = found.get();
        LinkedHashSet<String> groups = new LinkedHashSet<>();
        Object rawRoles = u.get("roles");
        if (rawRoles instanceof Collection<?> col) {
            for (Object item : col) {
                String rc = text(item);
                if (rc != null) groups.add(rc);
            }
        }
        String dept = text(u.get("deptCode"));
        if (dept != null) groups.add("dept-" + dept);
        String post = text(u.get("positionCode"));
        if (post != null) groups.add("post-" + post);
        return new ArrayList<>(groups);
    }

    /** 批量校验走 OA 的批量接口，避免发起预校验产生 N+1 HTTP。 */
    @Override
    public void assertTokensValid(String tenantId, Collection<String> tokens, String scene) {
        if (tokens == null || tokens.isEmpty()) return;
        List<String> normalized = new ArrayList<>(new LinkedHashSet<>(OrgDirectoryProvider.extractTokens(tokens)));
        if (normalized.isEmpty()) return;
        Map<String, Object> body = Map.of("tokens", normalized);
        Map<String, Object> data = mapData("POST", "/api/oa/users/batch-check", body);
        LinkedHashSet<String> invalid = new LinkedHashSet<>();
        Object tokenRows = data.get("tokens");
        if (tokenRows instanceof Collection<?> rows && !rows.isEmpty()) {
            for (Object item : rows) {
                if (!(item instanceof Map<?, ?> m)) continue;
                if (!bool(m.get("valid"))) invalid.add(text(m.get("token")));
            }
        } else {
            collectTexts(data.get("invalidUsers"), invalid);
            collectTexts(data.get("invalidRoles"), invalid);
            collectTexts(data.get("invalidDepts"), invalid);
        }
        if (!invalid.isEmpty()) {
            throw new BizException(scene + "：存在无效或已停用的处理人/角色/部门 " + new ArrayList<>(invalid));
        }
    }

    @Override
    public List<Map<String, Object>> listDepts(String tenantId) {
        return cached("list:depts", () -> listData("GET", "/api/oa/depts", null));
    }

    @Override
    public List<Map<String, Object>> listUsers(String tenantId, String deptCode, Integer status, String keyword) {
        StringBuilder path = new StringBuilder("/api/oa/users");
        char sep = '?';
        if (text(deptCode) != null) { path.append(sep).append("deptCode=").append(enc(deptCode)); sep = '&'; }
        if (status != null) { path.append(sep).append("status=").append(status); sep = '&'; }
        if (text(keyword) != null) { path.append(sep).append("keyword=").append(enc(keyword)); }
        String uri = path.toString();
        return cached("http:" + uri, () -> listData("GET", uri, null));
    }

    @Override
    public List<Map<String, Object>> listRoles(String tenantId) {
        return cached("list:roles", () -> listData("GET", "/api/oa/roles", null));
    }

    @Override
    public List<Map<String, Object>> listPositions(String tenantId) {
        return cached("list:positions", () -> listData("GET", "/api/oa/positions", null));
    }

    private Optional<Map<String, Object>> user(String username) {
        String u = text(username);
        if (u == null) return Optional.empty();
        return cached("user:" + u, () -> {
            try {
                return Optional.of(mapData("GET", "/api/oa/users/" + enc(u), null));
            } catch (BizException e) {
                String msg = e.getMessage() == null ? "" : e.getMessage();
                if (msg.contains("人员不存在") || msg.contains("404")) return Optional.empty();
                throw e;
            }
        });
    }

    private Map<String, Object> mapData(String method, String pathAndQuery, Object body) {
        JsonNode data = callData(method, pathAndQuery, body);
        if (data == null || data.isNull()) return new LinkedHashMap<>();
        return json.convertValue(data, new TypeReference<Map<String, Object>>() {});
    }

    private List<Map<String, Object>> listData(String method, String pathAndQuery, Object body) {
        JsonNode data = callData(method, pathAndQuery, body);
        if (data == null || !data.isArray()) return List.of();
        return json.convertValue(data, new TypeReference<List<Map<String, Object>>>() {});
    }

    private JsonNode callData(String method, String pathAndQuery, Object body) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new BizException("公共人事 OA 未配置（flowkit.open.org-directory.base-url 为空），PUBLIC_OA 校验 fail-closed");
        }
        String verb = method == null ? "GET" : method.trim().toUpperCase(Locale.ROOT);
        try {
            URI uri = URI.create(baseUrl + pathAndQuery);
            RestClient.RequestBodySpec spec = http.method(HttpMethod.valueOf(verb)).uri(uri);
            String secret = props.getAuthSecret();
            if (secret != null && !secret.isBlank()) {
                String ts = String.valueOf(System.currentTimeMillis());
                spec.header("X-FK-Timestamp", ts);
                spec.header("X-FK-Signature", sign(secret, ts + "." + verb + "." + pathAndQuery));
                spec.header("X-FK-Client", "server");
            }
            JsonNode root = body == null
                    ? spec.retrieve().body(JsonNode.class)
                    : spec.contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
            if (root == null) throw new BizException("公共人事 OA 返回空响应");
            if (!root.path("ok").asBoolean(false)) {
                throw new BizException(root.path("error").asText("公共人事 OA 返回失败"));
            }
            return root.path("data");
        } catch (BizException e) {
            throw e;
        } catch (RestClientResponseException e) {
            String raw = e.getResponseBodyAsString();
            String msg = null;
            try {
                JsonNode n = json.readTree(raw);
                if (n != null && n.hasNonNull("error")) msg = n.get("error").asText();
            } catch (Exception ignored) { }
            if (msg != null && !msg.isBlank()) throw new BizException(msg);
            throw new BizException("公共人事 OA 返回 " + e.getStatusCode().value() + ": " + raw);
        } catch (Exception e) {
            String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            if (detail.length() > 300) detail = detail.substring(0, 300);
            throw new BizException("公共人事 OA 不可用（fail-closed）: " + detail);
        }
    }

    private <T> T cached(String key, Supplier<T> loader) {
        Duration ttl = props.getCacheTtl();
        long ttlNanos = ttl == null ? 0L : ttl.toNanos();
        if (ttlNanos <= 0L) return loader.get();
        CacheEntry hit = cache.get(key);
        if (hit != null && hit.expiresAtNanos - System.nanoTime() > 0L) {
            @SuppressWarnings("unchecked") T value = (T) hit.value;
            return value;
        }
        synchronized (loadLock) {
            hit = cache.get(key);
            if (hit != null && hit.expiresAtNanos - System.nanoTime() > 0L) {
                @SuppressWarnings("unchecked") T value = (T) hit.value;
                return value;
            }
            T loaded = loader.get();
            if (cache.size() >= MAX_CACHE_ENTRIES) cache.clear();
            cache.put(key, new CacheEntry(loaded, System.nanoTime() + ttlNanos));
            return loaded;
        }
    }

    private static String sign(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(raw.length * 2);
            for (byte b : raw) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new BizException("公共人事 OA HMAC 签名失败: " + e.getMessage());
        }
    }

    private static boolean rowActive(Map<?, ?> row) {
        if (row == null) return false;
        Object active = row.get("active");
        if (active instanceof Boolean b) return b;
        return intVal(row.get("status"), 0) == 1;
    }

    private static boolean bool(Object raw) {
        if (raw instanceof Boolean b) return b;
        if (raw instanceof Number n) return n.intValue() != 0;
        String s = raw == null ? "" : String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
        return "true".equals(s) || "1".equals(s) || "yes".equals(s);
    }

    private static int intVal(Object raw, int def) {
        if (raw instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(raw)); } catch (Exception e) { return def; }
    }

    private static void collectTexts(Object raw, Set<String> out) {
        if (raw instanceof Collection<?> col) {
            for (Object item : col) {
                String s = text(item);
                if (s != null) out.add(s);
            }
        }
    }

    private static String text(Object raw) {
        if (raw == null) return null;
        String s = String.valueOf(raw).trim();
        return s.isEmpty() ? null : s;
    }

    private static String enc(String raw) {
        return URLEncoder.encode(raw == null ? "" : raw, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private record CacheEntry(Object value, long expiresAtNanos) {}
}
