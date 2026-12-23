package cn.axuu.flowkit.admin.system.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.security.UserDirectorySpi;
import cn.axuu.flowkit.admin.system.dto.Reqs;
import cn.axuu.flowkit.admin.system.entity.SysRole;
import cn.axuu.flowkit.admin.system.entity.SysRoleMenu;
import cn.axuu.flowkit.admin.system.entity.SysUserRole;
import cn.axuu.flowkit.admin.system.mapper.SysRoleMapper;
import cn.axuu.flowkit.admin.system.mapper.SysRoleMenuMapper;
import cn.axuu.flowkit.admin.system.mapper.SysUserRoleMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 管理台角色（仅用于 Admin 后台菜单与按钮权限，按全局统一 username 绑定成员）。 */
@Service
public class SysRoleService {
    private final SysRoleMapper roleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final UserDirectorySpi userDirectory;

    public SysRoleService(SysRoleMapper roleMapper, SysRoleMenuMapper roleMenuMapper,
                          SysUserRoleMapper userRoleMapper, UserDirectorySpi userDirectory) {
        this.roleMapper = roleMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.userRoleMapper = userRoleMapper;
        this.userDirectory = userDirectory;
    }

    public Page<SysRole> page(int page, int size, String keyword) {
        QueryWrapper<SysRole> qw = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) qw.and(w -> w.like("code", keyword).or().like("name", keyword));
        return roleMapper.selectPage(new Page<>(page, size), qw.orderByAsc("sort"));
    }

    public List<SysRole> listAll() { return roleMapper.selectList(new QueryWrapper<SysRole>().eq("status", Constants.STATUS_ENABLED).orderByAsc("sort")); }

    public List<Long> menuIdsOf(Long roleId) {
        List<Long> ids = new ArrayList<>();
        roleMenuMapper.selectList(new QueryWrapper<SysRoleMenu>().eq("role_id", roleId)).forEach(r -> ids.add(r.getMenuId()));
        return ids;
    }

    @Transactional
    public SysRole create(Reqs.RoleReq req) {
        if (roleMapper.selectCount(new QueryWrapper<SysRole>().eq("code", req.code())) > 0) throw new BizException("角色码已存在: " + req.code());
        SysRole r = new SysRole();
        r.setCode(req.code()); r.setName(req.name()); r.setSort(req.sort() == null ? 0 : req.sort());
        r.setDataScope(req.dataScope() == null ? "SELF" : req.dataScope());
        r.setStatus(req.status() == null ? Constants.STATUS_ENABLED : req.status()); r.setRemark(req.remark());
        roleMapper.insert(r);
        return r;
    }

    @Transactional
    public void update(Long id, Reqs.RoleReq req) {
        SysRole r = roleMapper.selectById(id);
        if (r == null) throw new BizException("角色不存在");
        if (!r.getCode().equals(req.code())) throw new BizException("角色码不可修改（改名请改 name）");
        r.setName(req.name()); r.setDataScope(req.dataScope()); r.setStatus(req.status()); r.setRemark(req.remark());
        if (req.sort() != null) r.setSort(req.sort());
        roleMapper.updateById(r);
    }

    @Transactional
    public void delete(Long id) {
        SysRole r = roleMapper.selectById(id);
        if (r == null) throw new BizException("角色不存在");
        if ("super_admin".equals(r.getCode())) throw new BizException("内置超管角色不可删除");
        if (userRoleMapper.selectCount(new QueryWrapper<SysUserRole>().eq("role_id", id)) > 0) throw new BizException("仍有用户持有该角色，先解绑");
        roleMenuMapper.delete(new QueryWrapper<SysRoleMenu>().eq("role_id", id));
        userRoleMapper.delete(new QueryWrapper<SysUserRole>().eq("role_id", id));
        roleMapper.deleteById(id);
    }

    @Transactional
    public void assignMenus(Long roleId, List<Long> menuIds) {
        if (roleMapper.selectById(roleId) == null) throw new BizException("角色不存在");
        roleMenuMapper.delete(new QueryWrapper<SysRoleMenu>().eq("role_id", roleId));
        if (menuIds != null) for (Long mid : menuIds) {
            SysRoleMenu rm = new SysRoleMenu(); rm.setRoleId(roleId); rm.setMenuId(mid); roleMenuMapper.insert(rm);
        }
    }

    /** 查询该角色绑定的账号列表（通过 {@link UserDirectorySpi} 补齐昵称，支持外部 SSO 账号）。 */
    public List<Map<String, Object>> membersOf(Long roleId) {
        if (roleMapper.selectById(roleId) == null) throw new BizException("角色不存在");
        List<Map<String, Object>> out = new ArrayList<>();
        for (SysUserRole ur : userRoleMapper.selectList(new QueryWrapper<SysUserRole>().eq("role_id", roleId))) {
            UserDirectorySpi.UserProfile p = userDirectory.findByUsername(ur.getUsername());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("username", ur.getUsername());
            m.put("nickname", p != null ? p.nickname() : ur.getUsername());
            m.put("deptCode", p != null ? p.deptCode() : null);
            out.add(m);
        }
        return out;
    }

    /** 覆盖绑定该角色的账号列表（直接按 username 绑定，不要求在本地 sys_user 预先建档）。 */
    @Transactional
    public void assignMembers(Long roleId, List<String> usernames) {
        SysRole role = roleMapper.selectById(roleId);
        if (role == null) throw new BizException("角色不存在");
        Set<String> clean = new LinkedHashSet<>();
        if (usernames != null) {
            for (String u : usernames) {
                if (u != null && !u.isBlank()) clean.add(u.trim());
            }
        }
        if (Constants.ROLE_SUPER_ADMIN.equals(role.getCode()) && clean.isEmpty()) {
            throw new BizException("超级管理员角色至少保留一名成员");
        }
        userRoleMapper.delete(new QueryWrapper<SysUserRole>().eq("role_id", roleId));
        for (String uname : clean) {
            SysUserRole ur = new SysUserRole();
            ur.setUsername(uname);
            ur.setRoleId(roleId);
            userRoleMapper.insert(ur);
        }
    }
}