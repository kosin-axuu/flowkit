package cn.axuu.flowkit.admin.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * flowkit.* 配置（引擎 REST 基址与 JWT 参数）。
 */
@Component
@ConfigurationProperties(prefix = "flowkit")
public class AdminProperties {
    private Engines engines = new Engines();
    private Jwt jwt = new Jwt();
    private Sso sso = new Sso();
    private Security security = new Security();
    private Cleanup cleanup = new Cleanup();
    private Print print = new Print();

    public Print getPrint() {
        return print;
    }

    public void setPrint(Print v) {
        print = v;
    }

    public Cleanup getCleanup() {
        return cleanup;
    }

    public void setCleanup(Cleanup v) {
        cleanup = v;
    }

    /**
     * M15 打印导出：本机 Chrome headless 渲染 PDF（无新 Java 依赖；服务器无 Chrome 时换 Docker Chromium 只需改 chrome-path）。
     */
    public static class Print {
        private String chromePath = "C:/Program Files/Google/Chrome/Application/chrome.exe";
        private int timeoutSeconds = 30;

        public String getChromePath() {
            return chromePath;
        }

        public void setChromePath(String v) {
            chromePath = v;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int v) {
            timeoutSeconds = v;
        }
    }

    /**
     * M21 历史清理（每日 03:30，保留天数可配）。
     */
    public static class Cleanup {
        private boolean enabled = true;
        private int hookDays = 90;
        private int deferredDays = 30;
        private int ccReadDays = 90;
        private int syncDays = 30;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean v) {
            enabled = v;
        }

        public int getHookDays() {
            return hookDays;
        }

        public void setHookDays(int v) {
            hookDays = v;
        }

        public int getDeferredDays() {
            return deferredDays;
        }

        public void setDeferredDays(int v) {
            deferredDays = v;
        }

        public int getCcReadDays() {
            return ccReadDays;
        }

        public void setCcReadDays(int v) {
            ccReadDays = v;
        }

        public int getSyncDays() {
            return syncDays;
        }

        public void setSyncDays(int v) {
            syncDays = v;
        }
    }

    public Engines getEngines() {
        return engines;
    }

    public void setEngines(Engines v) {
        engines = v;
    }

    public Sso getSso() {
        return sso;
    }

    public Security getSecurity() {
        return security;
    }

    public void setSecurity(Security v) {
        security = v;
    }

    public void setSso(Sso v) {
        sso = v;
    }

    public Jwt getJwt() {
        return jwt;
    }

    public void setJwt(Jwt v) {
        jwt = v;
    }

    public static class Engines {
        private String camundaBaseUrl = "http://localhost:10081/engine-rest";
        private String flowableBaseUrl = "http://localhost:10082/process-api";

        public String getCamundaBaseUrl() {
            return camundaBaseUrl;
        }

        public void setCamundaBaseUrl(String v) {
            camundaBaseUrl = v;
        }

        public String getFlowableBaseUrl() {
            return flowableBaseUrl;
        }

        public void setFlowableBaseUrl(String v) {
            flowableBaseUrl = v;
        }
    }

    public static class Jwt {
        private String secret = "iMedrp7YIWpdg5tF/app+y6NnPlvXUx3wR5O6k22avY=";
        private long expireMinutes = 720;

        public String getSecret() {
            return secret;
        }

        public void setSecret(String v) {
            secret = v;
        }

        public long getExpireMinutes() {
            return expireMinutes;
        }

        public void setExpireMinutes(long v) {
            expireMinutes = v;
        }
    }

    /**
     * 口令传输加密（M11）：rsa-oaep=登录/建用户/重置密码的口令字段必须 RSA-OAEP(SHA-256) 密文；
     * plain=仅开发调试放行明文（e2e 独立实例用 --flowkit.security.login-encryption=plain）。
     */
    public static class Security {
        private String loginEncryption = "rsa-oaep";
        private String rsaPrivateKey = "";
        private boolean migrateNoop = true; // M21：启动时 {noop}->bcrypt
        /**
         * 未在 Admin 显式分配角色的用户是否允许登录（true=允许并自动授予 defaultRole 公共角色；false=拒绝登录）。
         */
        private boolean allowUnassignedLogin = true;
        /**
         * allowUnassignedLogin=true 时，未显式分配角色的登录用户默认拥有的公共角色编码。
         */
        private String defaultRole = "approver";
        /** 本地应急超管账号开关（无 sys_user 表，日常登录建议接入公司 SSO）。 */
        private boolean localAdminEnabled = true;
        private String localAdminUsername = "admin";
        private String localAdminPassword = "{noop}admin123";
        private String localAdminNickname = "平台管理员";
        /**
         * 可选：额外本地测试/演示普通账号列表（不落库，生产接入公司 SSO 时留空）。
         * 角色优先级：sys_user_role 表分配角色 > 此处配置的 roles > default-role。
         */
        private java.util.List<LocalUser> localUsers = new java.util.ArrayList<>();

        public java.util.List<LocalUser> getLocalUsers() {
            return localUsers;
        }

        public void setLocalUsers(java.util.List<LocalUser> v) {
            localUsers = (v == null) ? new java.util.ArrayList<>() : v;
        }

        /** 按用户名查找已配置的本地普通账号（不区分首尾空格）。 */
        public LocalUser findLocalUser(String username) {
            if (username == null || username.isBlank() || localUsers == null) return null;
            String u = username.trim();
            for (LocalUser item : localUsers) {
                if (item != null && item.getUsername() != null && u.equals(item.getUsername().trim())) {
                    return item;
                }
            }
            return null;
        }

        /** 本地配置文件中的扩展普通账号条目。 */
        public static class LocalUser {
            private String username;
            private String password;
            private String nickname;
            private java.util.List<String> roles = new java.util.ArrayList<>();
            private boolean enabled = true;

            public String getUsername() {
                return username;
            }

            public void setUsername(String v) {
                username = v;
            }

            public String getPassword() {
                return password;
            }

            public void setPassword(String v) {
                password = v;
            }

            public String getNickname() {
                return nickname;
            }

            public void setNickname(String v) {
                nickname = v;
            }

            public java.util.List<String> getRoles() {
                return roles;
            }

            public void setRoles(java.util.List<String> v) {
                roles = (v == null) ? new java.util.ArrayList<>() : v;
            }

            public boolean isEnabled() {
                return enabled;
            }

            public void setEnabled(boolean v) {
                enabled = v;
            }
        }

        public boolean isLocalAdminEnabled() {
            return localAdminEnabled;
        }

        public void setLocalAdminEnabled(boolean v) {
            localAdminEnabled = v;
        }

        public String getLocalAdminUsername() {
            return localAdminUsername;
        }

        public void setLocalAdminUsername(String v) {
            localAdminUsername = v;
        }

        public String getLocalAdminPassword() {
            return localAdminPassword;
        }

        public void setLocalAdminPassword(String v) {
            localAdminPassword = v;
        }

        public String getLocalAdminNickname() {
            return localAdminNickname;
        }

        public void setLocalAdminNickname(String v) {
            localAdminNickname = v;
        }

        public boolean isAllowUnassignedLogin() {
            return allowUnassignedLogin;
        }

        public void setAllowUnassignedLogin(boolean v) {
            allowUnassignedLogin = v;
        }

        public String getDefaultRole() {
            return defaultRole;
        }

        public void setDefaultRole(String v) {
            defaultRole = v;
        }

        public boolean isMigrateNoop() {
            return migrateNoop;
        }

        public void setMigrateNoop(boolean v) {
            migrateNoop = v;
        }

        public String getLoginEncryption() {
            return loginEncryption;
        }

        public void setLoginEncryption(String v) {
            loginEncryption = v;
        }

        public String getRsaPrivateKey() {
            return rsaPrivateKey;
        }

        public void setRsaPrivateKey(String v) {
            rsaPrivateKey = v;
        }
    }

    /**
     * SSO 可插拔（M5c）：默认 LOCAL JWT；enabled=true 时配合 SsoTicketVerifier 实现（OIDC/企微/钉钉）。
     * Keycloak 对接步骤见 README"身份源"章节；演示环境未起 IdP，接口与开关先就位。
     */
    public static class Sso {
        private boolean enabled = false;
        private String provider = "oidc";
        private String issuerUri = "";
        private String clientId = "";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean v) {
            enabled = v;
        }

        public String getProvider() {
            return provider;
        }

        public void setProvider(String v) {
            provider = v;
        }

        public String getIssuerUri() {
            return issuerUri;
        }

        public void setIssuerUri(String v) {
            issuerUri = v;
        }

        public String getClientId() {
            return clientId;
        }

        public void setClientId(String v) {
            clientId = v;
        }
    }
}