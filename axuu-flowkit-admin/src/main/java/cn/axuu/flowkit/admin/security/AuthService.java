package cn.axuu.flowkit.admin.security;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.system.entity.SysMenu;
import cn.axuu.flowkit.admin.system.entity.SysRole;
import cn.axuu.flowkit.admin.system.entity.SysRoleMenu;
import cn.axuu.flowkit.admin.system.entity.SysUser;
import cn.axuu.flowkit.admin.system.entity.SysUserRole;
import cn.axuu.flowkit.admin.system.mapper.SysMenuMapper;
import cn.axuu.flowkit.admin.system.mapper.SysRoleMapper;
import cn.axuu.flowkit.admin.system.mapper.SysRoleMenuMapper;
import cn.axuu.flowkit.admin.system.mapper.SysUserMapper;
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
 * 登录与主体装配（密码 DelegatingPasswordEncoder：种子 {noop} 可登，新建用户存 {bcrypt}）。
 */
@Service
public class AuthService {
    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysMenuMapper menuMapper;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final PasswordCrypto crypto;

    public AuthService(SysUserMapper userMapper, SysUserRoleMapper userRoleMapper, SysRoleMapper roleMapper,
                       SysRoleMenuMapper roleMenuMapper, SysMenuMapper menuMapper, PasswordEncoder encoder, JwtService jwt, PasswordCrypto crypto) {
        this.userMapper = userMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleMapper = roleMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.menuMapper = menuMapper;
        this.encoder = encoder;
        this.jwt = jwt; this.crypto = crypto;
    }

    public Map<String, Object> login(String username, String rawPassword) {
        rawPassword = crypto.open(rawPassword); // M11: 默认只接受 RSA-OAEP(SHA-256) 密文
        SysUser u = userMapper.selectOne(new QueryWrapper<SysUser>().eq("username", username));
        if (u == null || !encoder.matches(rawPassword, u.getPassword())) {
            throw new BizException("账号或密码错误");
        }
        if (!Constants.STATUS_ENABLED.equals(u.getStatus())) {
            throw new BizException("账号已停用");
        }
        LoginPrincipal p = principalOf(u);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("token", jwt.issue(u.getId(), u.getUsername()));
        resp.put("user", Map.of("id", u.getId(), "username", u.getUsername(), "nickname", u.getNickname()));
        resp.put("roles", p.roleCodes());
        resp.put("perms", p.perms());
        return resp;
    }

    public LoginPrincipal loadPrincipal(String username) {
        SysUser u = userMapper.selectOne(new QueryWrapper<SysUser>().eq("username", username));
        return u == null || !Constants.STATUS_ENABLED.equals(u.getStatus()) ? null : principalOf(u);
    }

    private LoginPrincipal principalOf(SysUser u) {
        List<Long> roleIds = new ArrayList<>();
        Set<String> roleCodes = new HashSet<>();
        for (SysUserRole ur : userRoleMapper.selectList(new QueryWrapper<SysUserRole>().eq("user_id", u.getId()))) {
            SysRole r = roleMapper.selectById(ur.getRoleId());
            if (r != null && Constants.STATUS_ENABLED.equals(r.getStatus())) {
                roleIds.add(r.getId());
                roleCodes.add(r.getCode());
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
        return new LoginPrincipal(u.getId(), u.getUsername(), u.getNickname(), u.getDeptId(), roleCodes, perms);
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
            if ("F".equals(m.getType())) continue; // 按钮不进树，只进 perms
            keep.add(m.getId());
        }
        // 父目录补全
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