package cn.axuu.flowkit.flowable.open.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/** PUBLIC_OA 模式下外部公共人事 OA 的连接与缓存配置。 */
@Component
@ConfigurationProperties(prefix = "flowkit.open.org-directory")
public class OpenOrgDirectoryProperties {
    /** 公共人事 OA 基址；留空会在需要校验时 fail-closed。 */
    private String baseUrl = "http://localhost:10085";
    /** 与 OA 的 /api/oa/** 共享的 HMAC-SHA256 密钥；留空表示 OA 未启用鉴权。 */
    private String authSecret = "";
    /** 人员、角色、部门快照的短 TTL 缓存；0 表示不缓存。 */
    private Duration cacheTtl = Duration.ofSeconds(30);
    private int connectTimeoutMs = 2000;
    private int readTimeoutMs = 3000;

    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl == null ? "" : baseUrl.trim(); }
    public String getAuthSecret() { return authSecret; }
    public void setAuthSecret(String authSecret) { this.authSecret = authSecret == null ? "" : authSecret.trim(); }
    public Duration getCacheTtl() { return cacheTtl; }
    public void setCacheTtl(Duration cacheTtl) { this.cacheTtl = cacheTtl == null ? Duration.ZERO : cacheTtl; }
    public int getConnectTimeoutMs() { return connectTimeoutMs; }
    public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = Math.max(200, connectTimeoutMs); }
    public int getReadTimeoutMs() { return readTimeoutMs; }
    public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = Math.max(200, readTimeoutMs); }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("baseUrl", baseUrl);
        m.put("authSecretConfigured", authSecret != null && !authSecret.isBlank());
        m.put("cacheTtlSeconds", cacheTtl.toSeconds());
        m.put("connectTimeoutMs", connectTimeoutMs);
        m.put("readTimeoutMs", readTimeoutMs);
        return m;
    }
}
