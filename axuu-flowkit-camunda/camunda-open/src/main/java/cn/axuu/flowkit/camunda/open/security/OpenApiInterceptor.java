package cn.axuu.flowkit.camunda.open.security;

import cn.axuu.flowkit.camunda.open.service.OpenAccessService;
import cn.axuu.flowkit.camunda.open.store.OpenStore;
import cn.axuu.flowkit.camunda.common.BizException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * /api/open/** 统一拦截：申请/状态查询放行；/admin/** 走 HMAC 验签；运行接口校验授权码并写审计。
 */
@Component
public class OpenApiInterceptor implements HandlerInterceptor {
    private static final long SKEW_MS = 5 * 60 * 1000L;

    private final OpenAccessService access;
    private final OpenStore store;

    @Value("${flowkit.open.admin-secret:${flowkit.bridge.hook-secret:}}")
    private String adminSecret;

    public OpenApiInterceptor(OpenAccessService access, OpenStore store) {
        this.access = access;
        this.store = store;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String method = request.getMethod();
        if ("OPTIONS".equalsIgnoreCase(method)) return true;
        String uri = request.getRequestURI();
        if (isPublic(method, uri)) return true;
        if (uri != null && uri.startsWith("/api/open/admin")) {
            if (!verifyAdminHmac(request.getHeader("X-FK-Timestamp"), request.getHeader("X-FK-Signature"), method, uri)) {
                writeJson(response, 401, "管理签名校验失败");
                return false;
            }
            return true;
        }
        String action = actionOf(method, uri);
        String code = request.getHeader("X-FK-App");
        String client = request.getHeader("X-FK-Client");
        String operator = request.getHeader("X-FK-Operator");
        try {
            if (action == null)
                throw new BizException("未知开放接口: " + method + " " + uri);
            Map<String, Object> g = access.authorize(code, client, operator, action);
            OpenOrgMode orgMode = OpenOrgMode.fromStored(g.get("orgMode"));
            OpenContext.set(
                    ((Number) g.get("id")).longValue(),
                    String.valueOf(g.get("systemCode")),
                    String.valueOf(g.get("env")),
                    g.get("tenantId") == null ? null : String.valueOf(g.get("tenantId")),
                    orgMode,
                    g.get("callbackUrl") == null ? null : String.valueOf(g.get("callbackUrl")),
                    client.trim(),
                    operator.trim(),
                    action);
            return true;
        } catch (BizException e) {
            store.insertAudit(null, client, operator, action, null, 0, e.getMessage());
            writeJson(response, 401, e.getMessage());
            return false;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        try {
            OpenContext ctx = OpenContext.peek();
            if (ctx == null) return;
            int ok = response.getStatus() < 400 && ex == null && ctx.errorMsg == null ? 1 : 0;
            String err = ex != null ? ex.getMessage() : ctx.errorMsg;
            store.insertAudit(ctx.systemCode, ctx.client, ctx.operator, ctx.action, ctx.businessKey, ok, err);
        } finally {
            OpenContext.clear();
        }
    }

    private boolean verifyAdminHmac(String ts, String sig, String method, String uri) {
        if (adminSecret == null || adminSecret.isBlank()) return false;
        if (ts == null || sig == null) return false;
        long t;
        try {
            t = Long.parseLong(ts);
        } catch (NumberFormatException e) {
            return false;
        }
        if (Math.abs(System.currentTimeMillis() - t) > SKEW_MS) return false;
        try {
            String payload = ts + "." + method.toUpperCase() + "." + uri;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(adminSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] dig = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) sb.append(String.format("%02x", b));
            return MessageDigest.isEqual(sb.toString().getBytes(StandardCharsets.UTF_8), sig.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isPublic(String method, String uri) {
        if (uri == null) return false;
        if ("POST".equalsIgnoreCase(method) && uri.equals("/api/open/access-applications")) return true;
        return "GET".equalsIgnoreCase(method) && uri.startsWith("/api/open/access-applications/");
    }

    static String actionOf(String method, String uri) {
        if (uri == null) return null;
        String m = method.toUpperCase();
        if ("POST".equals(m) && uri.equals("/api/open/instances/start")) return "instance:start";
        if ("GET".equals(m) && (uri.equals("/api/open/instances") || uri.equals("/api/open/instances/page"))) return "instance:query";
        if ("POST".equals(m) && uri.startsWith("/api/open/org/sync/")) return "org:sync";
        if ("GET".equals(m) && uri.startsWith("/api/open/org/")) return "org:query";
        if ("GET".equals(m) && uri.matches("/api/open/instances/[^/]+/tasks")) return "task:query";
        if ("GET".equals(m) && uri.matches("/api/open/instances/[^/]+/trace")) return "instance:query";
        if ("GET".equals(m) && uri.matches("/api/open/instances/[^/]+/variables")) return "instance:query";
        if ("PUT".equals(m) && uri.matches("/api/open/instances/[^/]+/variables")) return "instance:variable";
        if ("POST".equals(m) && uri.matches("/api/open/instances/[^/]+/withdraw")) return "instance:withdraw";
        if ("POST".equals(m) && uri.matches("/api/open/instances/[^/]+/cc")) return "task:cc";
        if ("GET".equals(m) && (uri.equals("/api/open/tasks") || uri.equals("/api/open/tasks/todo") || uri.equals("/api/open/tasks/done")))
            return "task:query";
        if ("GET".equals(m) && uri.matches("/api/open/tasks/[^/]+/(signs|returnable-nodes)")) return "task:query";
        if ("POST".equals(m) && uri.matches("/api/open/tasks/[^/]+/(claim|unclaim)")) return "task:claim";
        if ("POST".equals(m) && uri.matches("/api/open/tasks/[^/]+/complete")) return "task:complete";
        if ("POST".equals(m) && uri.matches("/api/open/tasks/[^/]+/return")) return "task:return";
        if ("POST".equals(m) && uri.matches("/api/open/tasks/[^/]+/transfer")) return "task:transfer";
        if ("POST".equals(m) && uri.matches("/api/open/tasks/[^/]+/(delegate|resolve)")) return "task:delegate";
        if ("POST".equals(m) && uri.matches("/api/open/tasks/[^/]+/urge")) return "task:urge";
        if ("POST".equals(m) && uri.matches("/api/open/tasks/[^/]+/(sign|sign-remove)")) return "task:sign";
        return null;
    }

    private static void writeJson(HttpServletResponse resp, int status, String msg) throws Exception {
        resp.setStatus(status);
        resp.setContentType("application/json;charset=UTF-8");
        String esc = msg == null ? "" : msg.replace("\\", "\\\\").replace("\"", "\\\"");
        resp.getOutputStream().write(("{\"ok\":false,\"data\":null,\"error\":\"" + esc + "\"}").getBytes(StandardCharsets.UTF_8));
    }
}
