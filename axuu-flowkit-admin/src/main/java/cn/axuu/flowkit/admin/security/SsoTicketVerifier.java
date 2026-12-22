package cn.axuu.flowkit.admin.security;

/**
 * SSO 票据验签抽象（M5c 可插拔点）：实现方负责外部身份源票据 -> admin 本地账号映射。
 * 内置无实现；装配任一 @Component 实现（如 OIDC: spring-boot-starter-oauth2-resource-server + Keycloak jwk-set）
 * 且 flowkit.sso.enabled=true 即生效。本地账号映射规则：以票据 email/preferred_username 对齐 sys_user.username。
 */
public interface SsoTicketVerifier {
    /**
     * 校验票据并返回已存在的本地账号主体；票据无效/账号未映射抛 BizException。
     */
    LoginPrincipal verify(String ticket);
}