package cn.axuu.flowkit.flowable.bridge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 引擎 -> admin 的钩子客户端（M5b）：HMAC-SHA256 签名头 + 时间戳，admin 侧同源校验（ADR-0016 引擎裸奔的补偿通道）。
 * 失败只记 WARN 不抛出——通知链路绝不能反噬业务流程。
 */
@Component
public class FkHookClient {
    private static final Logger log = LoggerFactory.getLogger(FkHookClient.class);
    private final FkBridgeProperties props;
    private final ObjectMapper mapper = new ObjectMapper();
    private final RestClient http;

    public FkHookClient(FkBridgeProperties props) {
        this.props = props;
        this.http = RestClient.builder().baseUrl(props.getAdminBaseUrl()).build();
    }

    public JsonNode post(String path, Map<String, Object> body) {
        try {
            String json = mapper.writeValueAsString(body);
            long ts = System.currentTimeMillis();
            return http.post().uri(path).contentType(MediaType.APPLICATION_JSON)
                    .header("X-FK-Timestamp", String.valueOf(ts))
                    .header("X-FK-Signature", sign(ts + "." + json))
                    .body(json).retrieve().body(JsonNode.class);
        } catch (Exception e) {
            log.warn("bridge->admin {} call failed: {}", path, e.getMessage());
            return null;
        }
    }

    private String sign(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(props.getHookSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        StringBuilder sb = new StringBuilder();
        for (byte b : mac.doFinal(payload.getBytes(StandardCharsets.UTF_8))) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}