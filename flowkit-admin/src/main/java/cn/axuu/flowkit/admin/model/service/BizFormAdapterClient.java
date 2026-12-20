package cn.axuu.flowkit.admin.model.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmFormAdapter;
import cn.axuu.flowkit.admin.model.mapper.BpmFormAdapterMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * 调用外部业务适配器 HTTP（ADR-0018）。admin 不依赖任何业务坐标。
 */
@Component
public class BizFormAdapterClient {
    private static final Logger log = LoggerFactory.getLogger(BizFormAdapterClient.class);
    private final BpmFormAdapterMapper adapterMapper;
    private final ObjectMapper json = new ObjectMapper();

    public BizFormAdapterClient(BpmFormAdapterMapper adapterMapper) {
        this.adapterMapper = adapterMapper;
    }

    public BpmFormAdapter requireEnabled(String code) {
        if (code == null || code.isBlank()) throw new BizException("CUSTOM 模型未配置 formAdapterCode");
        BpmFormAdapter a = adapterMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<BpmFormAdapter>()
                .eq("code", code));
        if (a == null) throw new BizException("表单适配器不存在: " + code);
        if (!Constants.STATUS_ENABLED.equals(a.getStatus())) throw new BizException("表单适配器已停用: " + code);
        if (a.getBaseUrl() == null || a.getBaseUrl().isBlank()) throw new BizException("适配器 baseUrl 为空: " + code);
        return a;
    }

    public JsonNode get(String code, String path, String username, Map<String, ?> query) {
        BpmFormAdapter a = requireEnabled(code);
        StringBuilder uri = new StringBuilder(path.startsWith("/") ? path : "/" + path);
        if (query != null && !query.isEmpty()) {
            uri.append('?');
            boolean first = true;
            for (Map.Entry<String, ?> e : query.entrySet()) {
                if (e.getValue() == null) continue;
                if (!first) uri.append('&');
                first = false;
                uri.append(e.getKey()).append('=').append(encode(String.valueOf(e.getValue())));
            }
        }
        try {
            return client(a).get().uri(uri.toString())
                    .headers(h -> sign(h, a, username, ""))
                    .retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            throw new BizException("适配器 GET 失败 " + a.getCode() + ": " + e.getStatusCode().value() + " " + truncate(e.getResponseBodyAsString()));
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("适配器 GET 失败 " + a.getCode() + ": " + e.getMessage());
        }
    }

    public JsonNode post(String code, String path, String username, Object body) {
        BpmFormAdapter a = requireEnabled(code);
        String raw;
        try {
            raw = json.writeValueAsString(body == null ? Map.of() : body);
        } catch (Exception e) {
            throw new BizException("适配器请求序列化失败");
        }
        try {
            return client(a).post().uri(path.startsWith("/") ? path : "/" + path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(h -> sign(h, a, username, raw))
                    .body(raw)
                    .retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            throw new BizException("适配器 POST 失败 " + a.getCode() + ": " + e.getStatusCode().value() + " " + truncate(e.getResponseBodyAsString()));
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("适配器 POST 失败 " + a.getCode() + ": " + e.getMessage());
        }
    }

    /**
     * after* 旁路：失败只打 WARN。
     */
    public void postQuiet(String code, String path, String username, Object body) {
        try {
            post(code, path, username, body);
        } catch (Exception e) {
            log.warn("适配器旁路回调失败 {} {}: {}", code, path, e.getMessage());
        }
    }

    private RestClient client(BpmFormAdapter a) {
        int ms = a.getTimeoutMs() == null || a.getTimeoutMs() < 1000 ? 8000 : a.getTimeoutMs();
        return RestClient.builder()
                .baseUrl(trimSlash(a.getBaseUrl()))
                .requestFactory(factory(ms))
                .build();
    }

    private static org.springframework.http.client.JdkClientHttpRequestFactory factory(int ms) {
        org.springframework.http.client.JdkClientHttpRequestFactory f =
                new org.springframework.http.client.JdkClientHttpRequestFactory();
        f.setReadTimeout(Duration.ofMillis(ms));
        return f;
    }

    private void sign(org.springframework.http.HttpHeaders h, BpmFormAdapter a, String username, String rawBody) {
        if (username != null && !username.isBlank()) h.set("X-FK-User", username);
        String secret = a.getHmacSecret();
        if (secret == null || secret.isBlank()) return;
        String ts = String.valueOf(System.currentTimeMillis());
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] dig = mac.doFinal((ts + "." + (rawBody == null ? "" : rawBody)).getBytes(StandardCharsets.UTF_8));
            h.set("X-FK-Timestamp", ts);
            h.set("X-FK-Signature", toHex(dig));
        } catch (Exception e) {
            throw new BizException("适配器签名失败");
        }
    }

    private static String toHex(byte[] raw) {
        String map = "0123456789abcdef";
        StringBuilder sb = new StringBuilder(raw.length * 2);
        for (byte b : raw) sb.append(map.charAt((b >> 4) & 0xF)).append(map.charAt(b & 0xF));
        return sb.toString();
    }

    private static String trimSlash(String u) {
        if (u.endsWith("/")) return u.substring(0, u.length() - 1);
        return u;
    }

    private static String encode(String s) {
        return java.net.URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String truncate(String s) {
        if (s == null) return "";
        return s.length() > 200 ? s.substring(0, 200) : s;
    }
}
