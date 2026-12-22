package cn.axuu.flowkit.camunda.bridge;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 桥接配置（flowkit.bridge.*）：admin 基址 + HMAC 共享密钥。演示默认值可被 yml/env 覆盖。
 */
@Component
@ConfigurationProperties(prefix = "flowkit.bridge")
public class FkBridgeProperties {
    private String adminBaseUrl = "http://localhost:10083";
    private String hookSecret = ""; // M21：出厂弱密钥移除，必须经 yml/环境变量配置

    @jakarta.annotation.PostConstruct
    void check() {
        if (hookSecret == null || hookSecret.isBlank())
            throw new IllegalStateException("M21 安全底线：flowkit.bridge.hook-secret 必须配置（环境变量 HOOK_SECRET），拒绝空密钥启动");
    } // M21：出厂弱密钥移除，必须经 yml/环境变量配置

    public String getAdminBaseUrl() {
        return adminBaseUrl;
    }

    public void setAdminBaseUrl(String v) {
        adminBaseUrl = v;
    }

    public String getHookSecret() {
        return hookSecret;
    }

    public void setHookSecret(String v) {
        hookSecret = v;
    }
}