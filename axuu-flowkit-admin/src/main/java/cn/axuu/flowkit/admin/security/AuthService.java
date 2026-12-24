package cn.axuu.flowkit.admin.security;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.config.AdminProperties;
import cn.axuu.flowkit.admin.system.entity.SysMenu;
import cn.axuu.flowkit.admin.system.entity.SysRole;
import cn.axuu.flowkit.admin.system.entity.SysRoleMenu;
import cn.axuu.flowkit.admin.system.entity.SysUserRole;
import cn.axuu.flowkit.admin.system.mapper.SysMenuMapper;
import cn.axuu.flowkit.admin.system.mapper.SysRoleMapper;
import cn.axuu.flowkit.admin.system.mapper.SysRoleMenuMapper;
import cn.axuu.flowkit.admin.system.mapper.SysUserRoleMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 登录与主体装配（无本地 {@code sys_user} 表）：
 * <ul>
 *   <li>本地应急登录：仅校验配置文件 {@code flowkit.security.local-admin-*} 的唯一超管账号；</li>
 *   <li>日常登录：由公司 SSO（{@link SsoTicketVerifier} → {@link #issueForExternalUser}）完成身份认证，
 *       按全局统一 {@code username} 从 {@code sys_user_role} 加载本后台角色，未分配角色时按
 *       {@code allow-unassigned-login} 与 {@code default-role} 决定放行公共工作台或拒绝登录。</li>
 * </ul>
 */
@Service
public class AuthService {
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysMenuMapper menuMapper;
    private final UserDirectorySpi userDirectory;
    private final AdminProperties props;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final PasswordCrypto crypto;

    public AuthService(SysUserRoleMapper userRoleMapper, SysRoleMapper roleMapper,
                       SysRoleMenuMapper roleMenuMapper, SysMenuMapper menuMapper, UserDirectorySpi userDirectory,
                       AdminProperties props, PasswordEncoder encoder, JwtService jwt, PasswordCrypto crypto) {
        this.userRoleMapper = userRoleMapper;
        this.roleMapper = roleMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.menuMapper = menuMapper;
        this.userDirectory = userDirectory;
        this.props = props;
        this.encoder = encoder;
        this.jwt = jwt;
        this.crypto = crypto;
    }

    /**
     * 本地账号密码登录：支持 {@code flowkit.security.local-admin-*} 应急超管与 {@code flowkit.security.local-users} 扩展普通账号。
     */
    public Map<String, Object> login(String username, String rawPassword) {
        AdminProperties.Security sec = props.getSecurity();
        String uname = username == null ? "" : username.trim();
        rawPassword = crypto.open(rawPassword); // M11: 默认只接受 RSA-OAEP(SHA-256) 密文

        if (isLocalAdmin(uname)) {
            if (!passwordMatches(rawPassword, sec.getLocalAdminPassword())) {
                throw new BizException("账号或密码错误");
            }
            return buildLoginResponse(localAdminPrincipal());
        }

        AdminProperties.Security.LocalUser localUser = sec.findLocalUser(uname);
        if (localUser != null) {
            if (!localUser.isEnabled()) {
                throw new BizException("账号已停用");
            }
            if (!passwordMatches(rawPassword, localUser.getPassword())) {
                throw new BizException("账号或密码错误");
            }
            String nickname = (localUser.getNickname() == null || localUser.getNickname().isBlank())
                    ? uname : localUser.getNickname().trim();
            return buildLoginResponse(principalOf(uname, nickname, localUser.getRoles(), true));
        }

        if (!sec.isLocalAdminEnabled() && (sec.getLocalUsers() == null || sec.getLocalUsers().isEmpty())) {
            throw new BizException("本地登录已关闭，请使用公司统一 SSO 登录");
        }
        throw new BizException("账号或密码错误");
    }

    /** 供 SSO 外部统一认证登录签发 JWT：按 username 装配本后台角色与公共默认权限。 */
    public Map<String, Object> issueForExternalUser(String username, String fallbackNickname) {
        if (username == null || username.isBlank()) {
            throw new BizException("SSO 返回账号为空");
        }
        String uname = username.trim();
        if (isLocalAdmin(uname)) {
            return buildLoginResponse(localAdminPrincipal());
        }
        UserDirectorySpi.UserProfile prof = userDirectory.findByUsername(uname);
        if (prof != null && !prof.enabled()) {
            throw new BizException("账号已停用");
        }
        String nickname = (prof != null && prof.nickname() != null && !prof.nickname().isBlank())
                ? prof.nickname()
                : (fallbackNickname == null || fallbackNickname.isBlank() ? uname : fallbackNickname.trim());
        LoginPrincipal p = principalOf(uname, nickname, null, true);
        return buildLoginResponse(p);
    }

    private Map<String, Object> buildLoginResponse(LoginPrincipal p) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("token", jwt.issue(p.id(), p.username()));
        resp.put("user", Map.of("id", p.id(), "username", p.username(), "nickname", p.nickname()));
        resp.put("roles", p.roleCodes());
        resp.put("perms", p.perms());
        return resp;
    }

    /** 根据 JWT 中的 username 恢复登录主体（供鉴权过滤器每次请求调用）。 */
    public LoginPrincipal loadPrincipal(String username) {
        if (username == null || username.isBlank()) return null;
        String uname = username.trim();
        if (isLocalAdmin(uname)) {
            return localAdminPrincipal();
        }
        AdminProperties.Security.LocalUser localUser = props.getSecurity().findLocalUser(uname);
        if (localUser != null) {
            if (!localUser.isEnabled()) return null;
            String nickname = (localUser.getNickname() == null || localUser.getNickname().isBlank())
                    ? uname : localUser.getNickname().trim();
            return principalOf(uname, nickname, localUser.getRoles(), false);
        }
        UserDirectorySpi.UserProfile prof = userDirectory.findByUsername(uname);
        if (prof != null) {
            if (!prof.enabled()) return null;
            return principalOf(uname, prof.nickname(), null, false);
        }
        if (props.getSso().isEnabled()) {
            return principalOf(uname, uname, null, false);
        }
        return null;
    }

    private boolean isLocalAdmin(String username) {
        AdminProperties.Security sec = props.getSecurity();
        return sec.isLocalAdminEnabled()
                && sec.getLocalAdminUsername() != null
                && sec.getLocalAdminUsername().equals(username);
    }

    private LoginPrincipal localAdminPrincipal() {
        AdminProperties.Security sec = props.getSecurity();
        String u = sec.getLocalAdminUsername();
        String n = sec.getLocalAdminNickname();
        return new LoginPrincipal(0L, u, (n == null || n.isBlank()) ? u : n, null,
                Set.of(Constants.ROLE_SUPER_ADMIN), Set.of(Constants.PERM_WILDCARD));
    }

    private boolean passwordMatches(String raw, String stored) {
        if (raw == null || stored == null || stored.isEmpty()) return false;
        if (stored.startsWith("{")) return encoder.matches(raw, stored);
        return stored.equals(raw);
    }

    /**
     * 按 username 装配角色与菜单按钮权限。
     * 角色解析优先级：{@code sys_user_role} 表绑定角色 &gt; 本地账号配置兜底 {@code fallbackRoles} &gt; 全局 {@code default-role}。
     */
    private LoginPrincipal principalOf(String username, String nickname, List<String> fallbackRoles, boolean throwIfDenied) {
        List<Long> roleIds = new ArrayList<>();
        Set<String> roleCodes = new HashSet<>();
        for (SysUserRole ur : userRoleMapper.selectList(new QueryWrapper<SysUserRole>().eq("username", username))) {
            SysRole r = roleMapper.selectById(ur.getRoleId());
            if (r != null && Constants.STATUS_ENABLED.equals(r.getStatus())) {
                roleIds.add(r.getId());
                roleCodes.add(r.getCode());
            }
        }
        if (roleIds.isEmpty() && fallbackRoles != null && !fallbackRoles.isEmpty()) {
            for (String code : fallbackRoles) {
                if (code == null || code.isBlank()) continue;
                SysRole r = roleMapper.selectOne(
                        new QueryWrapper<SysRole>().eq("code", code.trim()).eq("status", Constants.STATUS_ENABLED));
                if (r != null && roleCodes.add(r.getCode())) {
                    roleIds.add(r.getId());
                }
            }
        }
        if (roleIds.isEmpty()) {
            if (!props.getSecurity().isAllowUnassignedLogin()) {
                if (throwIfDenied) throw new BizException("当前账号未在流程管理台分配访问角色，请联系管理员授权");
                return null;
            }
            String defCode = props.getSecurity().getDefaultRole();
            if (defCode != null && !defCode.isBlank()) {
                SysRole defRole = roleMapper.selectOne(
                        new QueryWrapper<SysRole>().eq("code", defCode.trim()).eq("status", Constants.STATUS_ENABLED));
                if (defRole != null) {
                    roleIds.add(defRole.getId());
                    roleCodes.add(defRole.getCode());
                }
            }
        }
        Set<String> perms = new HashSet<>();
        if (roleCodes.contains(Constants.ROLE_SUPER_ADMIN)) {
            perms.add(Constants.PERM_WILDCARD);
        }
        if (!roleIds.isEmpty()) {
            Set<Long> menuIds = new HashSet<>();
            for (SysRoleMenu rm : roleMenuMapper.selectList(new QueryWrapper<SysRoleMenu>().in("role_id", roleIds))) {
                menuIds.add(rm.getMenuId());
            }
            for (SysMenu m : menuMapper.selectList(new QueryWrapper<SysMenu>().eq("status", Constants.STATUS_ENABLED))) {
                if (menuIds.contains(m.getId()) && m.getPerms() != null && !m.getPerms().isBlank())
                    perms.add(m.getPerms());
            }
        }
        return new LoginPrincipal(0L, username, nickname == null ? username : nickname, null, roleCodes, perms);
    }

    /**
     * 前端壳用的菜单树（目录/菜单，按角色过滤；超管全量）。
     */
    public List<SysMenu> menusOf(LoginPrincipal p) {
        QueryWrapper<SysMenu> qw = new QueryWrapper<SysMenu>().eq("status", Constants.STATUS_ENABLED).orderByAsc("sort");
        List<SysMenu> all = menuMapper.selectList(qw);
        List<SysMenu> visible;
        if (p.superAdmin()) {
            visible = all;
        } else if (p.roleCodes() == null || p.roleCodes().isEmpty()) {
            visible = List.of();
        } else {
            List<Long> roleIds = roleMapper.selectList(new QueryWrapper<SysRole>().in("code", p.roleCodes())).stream().map(SysRole::getId).toList();
            Set<Long> menuIds = new HashSet<>();
            if (!roleIds.isEmpty()) {
                roleMenuMapper.selectList(new QueryWrapper<SysRoleMenu>().in("role_id", roleIds)).forEach(rm -> menuIds.add(rm.getMenuId()));
            }
            visible = all.stream().filter(m -> menuIds.contains(m.getId())).toList();
        }
        Set<Long> keep = new HashSet<>();
        for (SysMenu m : visible) {
            if ("F".equals(m.getType())) continue;
            keep.add(m.getId());
        }
        for (SysMenu m : visible) {
            Long pid = m.getParentId();
            while (pid != null && pid != 0) {
                final Long cur = pid;
                SysMenu parent = all.stream().filter(x -> x.getId().equals(cur)).findFirst().orElse(null);
                if (parent == null) break;
                keep.add(parent.getId());
                pid = parent.getParentId();
            }
        }
        List<SysMenu> nodes = all.stream().filter(m -> keep.contains(m.getId()) && !"F".equals(m.getType())).map(this::copy).toList();
        Map<Long, SysMenu> byId = new LinkedHashMap<>();
        nodes.forEach(m -> byId.put(m.getId(), m));
        List<SysMenu> roots = new ArrayList<>();
        for (SysMenu m : nodes) {
            SysMenu parent = byId.get(m.getParentId());
            if (m.getParentId() == 0 || parent == null) roots.add(m);
            else parent.getChildren().add(m);
        }
        return roots;
    }

    private SysMenu copy(SysMenu src) {
        SysMenu m = new SysMenu();
        m.setId(src.getId());
        m.setParentId(src.getParentId());
        m.setName(src.getName());
        m.setType(src.getType());
        m.setPath(src.getPath());
        m.setComponent(src.getComponent());
        m.setPerms(src.getPerms());
        m.setIcon(src.getIcon());
        m.setSort(src.getSort());
        m.setVisible(src.getVisible());
        m.setStatus(src.getStatus());
        m.setChildren(new ArrayList<>());
        return m;
    }
}
