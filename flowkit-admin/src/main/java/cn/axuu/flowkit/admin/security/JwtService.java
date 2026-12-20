package cn.axuu.flowkit.admin.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.axuu.flowkit.admin.config.AdminProperties;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 手写 HS256 JWT（零新增依赖：JDK Mac + Jackson）。
 * 演示定位；claims 只放 uid/un/exp，权限每次请求从库里取（改菜单授权即时生效）。
 */
@Component
public class JwtService {
    private final AdminProperties props;
    private final ObjectMapper mapper = new ObjectMapper();
    private final Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
    private final Base64.Decoder dec = Base64.getUrlDecoder();

    public JwtService(AdminProperties props) { this.props = props; }

    public String issue(Long uid, String username) {
        try {
            String header = enc.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
            Map<String, Object> claims = new LinkedHashMap<>();
            claims.put("uid", uid);
            claims.put("un", username);
            long now = System.currentTimeMillis() / 1000;
            claims.put("iat", now);
            claims.put("exp", now + props.getJwt().getExpireMinutes() * 60);
            String payload = enc.encodeToString(mapper.writeValueAsBytes(claims));
            String signingInput = header + "." + payload;
            return signingInput + "." + enc.encodeToString(sign(signingInput));
        } catch (Exception e) {
            throw new IllegalStateException("签发 JWT 失败", e);
        }
    }

    /** 校验通过返回用户名，否则 null。 */
    public String verify(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) return null;
            byte[] expected = sign(parts[0] + "." + parts[1]);
            if (!MessageDigest.isEqual(expected, dec.decode(parts[2]))) return null;
            JsonNode claims = mapper.readTree(dec.decode(parts[1]));
            return claims.path("exp").asLong(0) > System.currentTimeMillis() / 1000 ? claims.path("un").asText(null) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private byte[] sign(String input) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(props.getJwt().getSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
    }
}