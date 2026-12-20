package cn.axuu.flowkit.admin.security;

import cn.axuu.flowkit.admin.common.Constants;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * @PreAuthorize("@perm.has('system:user:create')") 的实现，支持 *:*:* 通配。
 */
@Component("perm")
public class PermissionChecker {
    public boolean has(String perm) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginPrincipal p)) return false;
        return p.perms().contains(Constants.PERM_WILDCARD) || p.perms().contains(perm);
    }
}