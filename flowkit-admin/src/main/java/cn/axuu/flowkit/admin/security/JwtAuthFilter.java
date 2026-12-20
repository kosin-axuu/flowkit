package cn.axuu.flowkit.admin.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);

    private final JwtService jwt;
    private final AuthService auth;

    public JwtAuthFilter(JwtService jwt, AuthService auth) { this.jwt = jwt; this.auth = auth; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse resp, FilterChain chain)
            throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        if (header == null) {
            var cur = SecurityContextHolder.getContext().getAuthentication();
            if (cur == null && !req.getRequestURI().startsWith("/api/admin/auth/login") && !req.getRequestURI().startsWith("/api/admin/ping")
                    && !req.getRequestURI().contains("swagger") && !req.getRequestURI().contains("v3/api-docs")) {
                log.warn("无 Authorization 头: {} {}", req.getMethod(), req.getRequestURI());
            }
        } else if (!header.startsWith("Bearer ")) {
            log.warn("非 Bearer 头: {} {} head={}", req.getMethod(), req.getRequestURI(), header.substring(0, Math.min(12, header.length())));
        }
        if (header != null && header.startsWith("Bearer ") && SecurityContextHolder.getContext().getAuthentication() == null) {
            String username = jwt.verify(header.substring(7));
            if (username == null) {
                log.warn("token 校验失败: {} {} len={}", req.getMethod(), req.getRequestURI(), header.length());
            }
            if (username == null && header.startsWith("Bearer ")) {
                log.warn("token 校验失败: {} {} len={}", req.getMethod(), req.getRequestURI(), header.length());
            }
            if (username != null) {
                LoginPrincipal p = auth.loadPrincipal(username);
                if (p == null) log.warn("token 有效但用户查不到: {} -> {} {}", req.getMethod(), username, req.getRequestURI());
                if (p != null) {
                    List<SimpleGrantedAuthority> authorities = new ArrayList<>();
                    p.perms().forEach(s -> authorities.add(new SimpleGrantedAuthority(s)));
                    p.roleCodes().forEach(s -> authorities.add(new SimpleGrantedAuthority("ROLE_" + s)));
                    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(p, null, authorities));
                }
            }
        }
        chain.doFilter(req, resp);
    }
}