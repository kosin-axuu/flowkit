package cn.axuu.flowkit.admin.system.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.engine.OrgSyncService;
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
import java.util.List;

/** 角色：code 即引擎候选组 id（ADR-0017），创建后不可改。 */
@Service
public class SysRoleService {
    private final SysRoleMapper roleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final OrgSyncService sync;

    public SysRoleService(SysRoleMapper roleMapper, SysRoleMenuMapper roleMenuMapper, SysUserRoleMapper userRoleMapper, OrgSyncService sync) {
        this.roleMapper = roleMapper; this.roleMenuMapper = roleMenuMapper; this.userRoleMapper = userRoleMapper; this.sync = sync;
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
        sync.roleGroupUpsert(r, List.of());
        return r;
    }

    @Transactional
    public void update(Long id, Reqs.RoleReq req) {
        SysRole r = roleMapper.selectById(id);
        if (r == null) throw new BizException("角色不存在");
        if (!r.getCode().equals(req.code())) throw new BizException("角色码是引擎候选组 id，不可修改（改名请改 name）");
        r.setName(req.name()); r.setDataScope(req.dataScope()); r.setStatus(req.status()); r.setRemark(req.remark());
        if (req.sort() != null) r.setSort(req.sort());
        roleMapper.updateById(r);
        sync.roleGroupUpsert(r, List.of());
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
        sync.roleGroupDelete(r.getCode());
    }

    @Transactional
    public void assignMenus(Long roleId, List<Long> menuIds) {
        if (roleMapper.selectById(roleId) == null) throw new BizException("角色不存在");
        roleMenuMapper.delete(new QueryWrapper<SysRoleMenu>().eq("role_id", roleId));
        if (menuIds != null) for (Long mid : menuIds) {
            SysRoleMenu rm = new SysRoleMenu(); rm.setRoleId(roleId); rm.setMenuId(mid); roleMenuMapper.insert(rm);
        }
    }
}