package cn.axuu.flowkit.admin.system.controller;

import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.security.AuthService;
import cn.axuu.flowkit.admin.security.LoginPrincipal;
import cn.axuu.flowkit.admin.system.dto.Reqs;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/auth")
public class AuthController {
    private final AuthService auth;

    private final cn.axuu.flowkit.admin.config.AdminProperties props;
    private final org.springframework.beans.factory.ObjectProvider<cn.axuu.flowkit.admin.security.SsoTicketVerifier> ssoProvider;
    private final cn.axuu.flowkit.admin.security.JwtService jwtService;
    private final cn.axuu.flowkit.admin.security.PasswordCrypto crypto;

    public AuthController(AuthService auth, cn.axuu.flowkit.admin.config.AdminProperties props,
                          org.springframework.beans.factory.ObjectProvider<cn.axuu.flowkit.admin.security.SsoTicketVerifier> ssoProvider,
                          cn.axuu.flowkit.admin.security.JwtService jwtService, cn.axuu.flowkit.admin.security.PasswordCrypto crypto) {
        this.auth = auth; this.props = props; this.ssoProvider = ssoProvider; this.jwtService = jwtService; this.crypto = crypto;
    }

    @PostMapping("/login")
    public ApiResponse<Map<String, Object>> login(@Valid @RequestBody Reqs.LoginReq req) {
        return ApiResponse.ok(auth.login(req.username(), req.password()));
    }

    /** M11 口令传输加密：前端取 SPKI 公钥（WebCrypto importKey("spki")+RSA-OAEP SHA-256）。
     *  enforced=false 表示服务端处于 plain 调试模式，前端据此直通明文。 */
    @GetMapping("/public-key")
    public ApiResponse<Map<String, Object>> publicKey() {
        return ApiResponse.ok(Map.of("enforced", crypto.enforced(), "alg", "RSA-OAEP-SHA-256",
                "format", "SPKI_BASE64", "key", crypto.publicKeySpkiBase64()));
    }

    /** 前端壳初始化：主体 + 角色 + 权限 + 菜单树。 */
    @GetMapping("/me")
    public ApiResponse<Map<String, Object>> me(@AuthenticationPrincipal LoginPrincipal p) {
        return ApiResponse.ok(Map.of("principal", p, "menus", auth.menusOf(p)));
    }

    /** 无状态 JWT：登出即客户端丢弃 token，此端点只为语义完整。 */
    @PostMapping("/logout")
    public ApiResponse<String> logout() { return ApiResponse.ok("已登出"); }

    // ---- M5c SSO 可插拔端点（本地 JWT 不受影响；开关见 flowkit.sso.enabled） ----

    @GetMapping("/sso/config")
    public ApiResponse<Map<String, Object>> ssoConfig() {
        cn.axuu.flowkit.admin.config.AdminProperties.Sso s = props.getSso();
        return ApiResponse.ok(Map.of("enabled", s.isEnabled(), "provider", s.getProvider()));
    }

    @PostMapping("/sso/login")
    public ApiResponse<Map<String, Object>> ssoLogin(@RequestBody Map<String, String> body) {
        var verifier = ssoProvider.getIfAvailable();
        if (!props.getSso().isEnabled() || verifier == null) {
            throw new cn.axuu.flowkit.admin.common.BizException("SSO 未启用：请配置 flowkit.sso.* 并注册 SsoTicketVerifier 实现，或使用本地登录");
        }
        LoginPrincipal p = verifier.verify(body.get("ticket"));
        return ApiResponse.ok(Map.of("token", jwtService.issue(p.id(), p.username()),
                "user", Map.of("id", p.id(), "username", p.username(), "nickname", p.nickname())));
    }
}