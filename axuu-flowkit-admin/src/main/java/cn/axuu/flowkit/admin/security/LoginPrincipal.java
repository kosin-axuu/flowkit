package cn.axuu.flowkit.admin.security;

import java.util.Set;

/**
 * 登录主体快照：perms 来自角色→菜单授权（super_admin 含通配 *:*:*）。
 */
public record LoginPrincipal(Long id, String username, String nickname, Long deptId,
                             Set<String> roleCodes, Set<String> perms) {
    public boolean superAdmin() {
        return roleCodes != null && roleCodes.contains(cn.axuu.flowkit.admin.common.Constants.ROLE_SUPER_ADMIN);
    }
}