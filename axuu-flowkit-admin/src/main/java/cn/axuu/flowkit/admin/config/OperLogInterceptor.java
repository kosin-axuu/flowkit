package cn.axuu.flowkit.admin.config;

import cn.axuu.flowkit.admin.security.LoginPrincipal;
import cn.axuu.flowkit.admin.system.entity.SysOperLog;
import cn.axuu.flowkit.admin.system.service.OperLogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 写操作审计：对 /api/admin/** 的 POST/PUT/DELETE/PATCH 落 sys_oper_log。
 * 跳过登录与操作日志自身，避免噪音与递归。
 */
@Component
public class OperLogInterceptor implements HandlerInterceptor {
    private static final String ATTR_START = "ff.operLog.start";
    private final OperLogService operLogService;

    public OperLogInterceptor(OperLogService operLogService) {
        this.operLogService = operLogService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String method = request.getMethod();
        if (!isMutating(method)) return true;
        String uri = request.getRequestURI();
        if (skip(uri)) return true;
        request.setAttribute(ATTR_START, System.currentTimeMillis());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        Object start = request.getAttribute(ATTR_START);
        if (start == null) return;
        try {
            SysOperLog log = new SysOperLog();
            String uri = request.getRequestURI();
            log.setModule(moduleOf(uri));
            log.setOpType(opTypeOf(request.getMethod()));
            log.setOpDesc(request.getMethod() + " " + uri);
            log.setRequestUri(uri);
            String qs = request.getQueryString();
            log.setRequestParam(qs == null || qs.isBlank() ? null : qs);
            log.setResponseCode(response.getStatus());
            if (ex != null) log.setErrorMsg(ex.getMessage());
            log.setIp(clientIp(request));
            log.setCostMs(System.currentTimeMillis() - (Long) start);
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof LoginPrincipal p) {
                log.setOperator(p.username());
                log.setOperatorId(p.id());
            } else {
                log.setOperator("anonymous");
            }
            operLogService.record(log);
        } catch (Exception ignored) {
            // 审计失败不影响主请求
        }
    }

    private static boolean isMutating(String method) {
        return "POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)
                || "DELETE".equalsIgnoreCase(method) || "PATCH".equalsIgnoreCase(method);
    }

    private static boolean skip(String uri) {
        if (uri == null) return true;
        return uri.contains("/auth/") || uri.contains("/system/operlogs") || uri.endsWith("/ping");
    }

    private static String moduleOf(String uri) {
        // /api/admin/system/users → system; /api/admin/bpm/models → bpm
        String[] parts = uri.split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            if ("admin".equals(parts[i]) && i + 1 < parts.length) return parts[i + 1];
        }
        return "admin";
    }

    private static String opTypeOf(String method) {
        return switch (method.toUpperCase()) {
            case "POST" -> "CREATE";
            case "PUT", "PATCH" -> "UPDATE";
            case "DELETE" -> "DELETE";
            default -> method.toUpperCase();
        };
    }

    private static String clientIp(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        return req.getRemoteAddr();
    }
}
