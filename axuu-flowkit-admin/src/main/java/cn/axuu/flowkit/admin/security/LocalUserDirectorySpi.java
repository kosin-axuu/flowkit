package cn.axuu.flowkit.admin.security;

import cn.axuu.flowkit.admin.config.AdminProperties;

import java.util.List;
import java.util.Locale;

/**
 * 默认只读用户目录实现（仅包含配置文件中的本地应急超管账号；宿主注册自定义 {@link UserDirectorySpi} Bean 时自动替换）。
 */
public class LocalUserDirectorySpi implements UserDirectorySpi {
    private final AdminProperties props;

    public LocalUserDirectorySpi(AdminProperties props) {
        this.props = props;
    }

    @Override
    public UserProfile findByUsername(String username) {
        if (username == null || username.isBlank()) return null;
        AdminProperties.Security sec = props.getSecurity();
        if (sec.isLocalAdminEnabled() && sec.getLocalAdminUsername().equals(username.trim())) {
            return localAdminProfile(sec);
        }
        return null;
    }

    @Override
    public List<UserProfile> search(String keyword, int limit) {
        AdminProperties.Security sec = props.getSecurity();
        if (!sec.isLocalAdminEnabled()) return List.of();
        UserProfile admin = localAdminProfile(sec);
        if (keyword == null || keyword.isBlank()) return List.of(admin);
        String kw = keyword.trim().toLowerCase(Locale.ROOT);
        if (admin.username().toLowerCase(Locale.ROOT).contains(kw)
                || admin.nickname().toLowerCase(Locale.ROOT).contains(kw)) {
            return List.of(admin);
        }
        return List.of();
    }

    private static UserProfile localAdminProfile(AdminProperties.Security sec) {
        String u = sec.getLocalAdminUsername();
        String n = sec.getLocalAdminNickname();
        return new UserProfile(u, (n == null || n.isBlank()) ? u : n, null, null, true);
    }
}
