package cn.axuu.flowkit.example.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 与 admin BizFormAdapterClient 同款 HMAC（可选）。
 */
@Component
public class AdapterAuth {
    private static final long SKEW_MS = 5 * 60 * 1000L;

    @Value("${flowkit.adapter-secret:}")
    private String secret;

    public void verify(String ts, String sig, String rawBody) {
        if (secret == null || secret.isBlank()) return;
        if (ts == null || sig == null)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "adapter auth failed");
        long t;
        try {
            t = Long.parseLong(ts);
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "adapter auth failed");
        }
        if (Math.abs(System.currentTimeMillis() - t) > SKEW_MS) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "adapter auth failed");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expect = mac.doFinal((ts + "." + (rawBody == null ? "" : rawBody)).getBytes(StandardCharsets.UTF_8));
            String hex = toHex(expect);
            if (!MessageDigest.isEqual(hex.getBytes(StandardCharsets.UTF_8), sig.getBytes(StandardCharsets.UTF_8))) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "adapter auth failed");
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "adapter auth failed");
        }
    }

    private static String toHex(byte[] raw) {
        String map = "0123456789abcdef";
        StringBuilder sb = new StringBuilder(raw.length * 2);
        for (byte b : raw) {
            sb.append(map.charAt((b >> 4) & 0xF)).append(map.charAt(b & 0xF));
        }
        return sb.toString();
    }
}
