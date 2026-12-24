package cn.axuu.flowkit.admin.security;

import cn.axuu.flowkit.admin.config.AdminProperties;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 默认只读用户目录实现（包含配置文件中的本地应急超管与 {@code flowkit.security.local-users} 扩展账号；
 * 宿主注册自定义 {@link UserDirectorySpi} Bean 时自动替换）。
 */
public class LocalUserDirectorySpi implements UserDirectorySpi {
    private final AdminProperties props;

    public LocalUserDirectorySpi(AdminProperties props) {
        this.props = props;
    }

    @Override
    public UserProfile findByUsername(String username) {
        if (username == null || username.isBlank()) return null;
        return allConfigured().get(username.trim());
    }

    @Override
    public List<UserProfile> search(String keyword, int limit) {
        int cap = limit <= 0 ? 50 : limit;
        String kw = (keyword == null || keyword.isBlank()) ? null : keyword.trim().toLowerCase(Locale.ROOT);
        List<UserProfile> out = new ArrayList<>();
        for (UserProfile u : allConfigured().values()) {
            if (kw == null
                    || u.username().toLowerCase(Locale.ROOT).contains(kw)
                    || u.nickname().toLowerCase(Locale.ROOT).contains(kw)) {
                out.add(u);
                if (out.size() >= cap) break;
            }
        }
        return out;
    }

    /** 汇总配置文件中的本地超管与扩展普通账号（按 username 去重保序）。 */
    private Map<String, UserProfile> allConfigured() {
        AdminProperties.Security sec = props.getSecurity();
        Map<String, UserProfile> map = new LinkedHashMap<>();
        if (sec.isLocalAdminEnabled() && sec.getLocalAdminUsername() != null && !sec.getLocalAdminUsername().isBlank()) {
            UserProfile admin = localAdminProfile(sec);
            map.put(admin.username(), admin);
        }
        if (sec.getLocalUsers() != null) {
            for (AdminProperties.Security.LocalUser item : sec.getLocalUsers()) {
                if (item == null || item.getUsername() == null || item.getUsername().isBlank()) continue;
                String u = item.getUsername().trim();
                String n = (item.getNickname() == null || item.getNickname().isBlank()) ? u : item.getNickname().trim();
                map.putIfAbsent(u, new UserProfile(u, n, null, null, item.isEnabled()));
            }
        }
        return map;
    }

    private static UserProfile localAdminProfile(AdminProperties.Security sec) {
        String u = sec.getLocalAdminUsername().trim();
        String n = sec.getLocalAdminNickname();
        return new UserProfile(u, (n == null || n.isBlank()) ? u : n.trim(), null, null, true);
    }
}
