package cn.axuu.flowkit.oa.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 可选 HMAC-SHA256 目录接口保护。
 * <p>签名载荷：{@code timestamp + "." + METHOD + "." + pathAndQuery}，其中 pathAndQuery 是
 * requestURI 加原始 {@code ?query}。密钥为空时不拦截，便于本地 mock 联调。</p>
 */
@Component
public class OaHmacFilter extends OncePerRequestFilter {
    private static final long SKEW_MS = 5 * 60 * 1000L;
    private final String secret;

    public OaHmacFilter(@Value("${flowkit.oa.auth-secret:}") String secret) {
        this.secret = secret == null ? "" : secret.trim();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return secret.isEmpty() || "OPTIONS".equalsIgnoreCase(request.getMethod())
                || uri.equals("/api/oa/health") || !uri.startsWith("/api/oa/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String ts = request.getHeader("X-FK-Timestamp");
        String sig = request.getHeader("X-FK-Signature");
        if (!verify(ts, sig, request)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"ok\":false,\"data\":null,\"error\":\"OA HMAC 认证失败\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean verify(String ts, String sig, HttpServletRequest request) {
        if (ts == null || sig == null) return false;
        long t;
        try { t = Long.parseLong(ts); } catch (NumberFormatException e) { return false; }
        if (Math.abs(System.currentTimeMillis() - t) > SKEW_MS) return false;
        String path = request.getRequestURI();
        String query = request.getQueryString();
        if (query != null && !query.isEmpty()) path += "?" + query;
        String payload = ts + "." + request.getMethod().toUpperCase() + "." + path;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String expected = hex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                    sig.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }

    private static String hex(byte[] raw) {
        StringBuilder sb = new StringBuilder(raw.length * 2);
        for (byte b : raw) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
