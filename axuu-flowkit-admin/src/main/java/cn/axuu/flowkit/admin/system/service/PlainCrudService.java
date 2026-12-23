package cn.axuu.flowkit.admin.system.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.system.dto.Reqs;
import cn.axuu.flowkit.admin.system.entity.SysMenu;
import cn.axuu.flowkit.admin.system.entity.SysRoleMenu;
import cn.axuu.flowkit.admin.system.entity.SysTenant;
import cn.axuu.flowkit.admin.system.mapper.SysMenuMapper;
import cn.axuu.flowkit.admin.system.mapper.SysRoleMenuMapper;
import cn.axuu.flowkit.admin.system.mapper.SysTenantMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 菜单/租户纯本地表的 CRUD。
 */
@Service
public class PlainCrudService {
    private final SysMenuMapper menuMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysTenantMapper tenantMapper;

    public PlainCrudService(SysMenuMapper menuMapper, SysRoleMenuMapper roleMenuMapper, SysTenantMapper tenantMapper) {
        this.menuMapper = menuMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.tenantMapper = tenantMapper;
    }

    // ---- menus ----
    public List<SysMenu> menuTree() {
        List<SysMenu> all = menuMapper.selectList(new QueryWrapper<SysMenu>().orderByAsc("sort", "id"));
        Map<Long, SysMenu> byId = new LinkedHashMap<>();
        all.forEach(m -> {
            m.setChildren(new ArrayList<>());
            byId.put(m.getId(), m);
        });
        List<SysMenu> roots = new ArrayList<>();
        for (SysMenu m : all) {
            SysMenu p = m.getParentId() == null ? null : byId.get(m.getParentId());
            if (p == null) roots.add(m);
            else p.getChildren().add(m);
        }
        return roots;
    }

    public List<SysMenu> menuList() {
        return menuMapper.selectList(new QueryWrapper<SysMenu>().orderByAsc("sort", "id"));
    }

    @Transactional
    public SysMenu menuCreate(Reqs.MenuReq req) {
        SysMenu m = new SysMenu();
        m.setParentId(req.parentId() == null ? 0L : req.parentId());
        m.setName(req.name());
        m.setType(req.type() == null ? "C" : req.type());
        m.setPath(req.path());
        m.setComponent(req.component());
        m.setPerms(req.perms());
        m.setIcon(req.icon());
        m.setSort(req.sort() == null ? 0 : req.sort());
        m.setVisible(req.visible() == null ? 1 : req.visible());
        m.setStatus(req.status() == null ? Constants.STATUS_ENABLED : req.status());
        menuMapper.insert(m);
        return m;
    }

    @Transactional
    public void menuUpdate(Long id, Reqs.MenuReq req) {
        SysMenu m = menuMapper.selectById(id);
        if (m == null) throw new BizException("菜单不存在");
        m.setParentId(req.parentId() == null ? 0L : req.parentId());
        m.setName(req.name());
        if (req.type() != null) m.setType(req.type());
        m.setPath(req.path());
        m.setComponent(req.component());
        m.setPerms(req.perms());
        m.setIcon(req.icon());
        if (req.sort() != null) m.setSort(req.sort());
        if (req.visible() != null) m.setVisible(req.visible());
        if (req.status() != null) m.setStatus(req.status());
        menuMapper.updateById(m);
    }

    @Transactional
    public void menuDelete(Long id) {
        if (menuMapper.selectCount(new QueryWrapper<SysMenu>().eq("parent_id", id)) > 0)
            throw new BizException("存在子菜单");
        roleMenuMapper.delete(new QueryWrapper<SysRoleMenu>().eq("menu_id", id));
        menuMapper.deleteById(id);
    }

    // ---- tenants ----
    public List<SysTenant> tenantList() {
        return tenantMapper.selectList(new QueryWrapper<SysTenant>().orderByAsc("id"));
    }

    @Transactional
    public SysTenant tenantCreate(Reqs.TenantReq req) {
        if (tenantMapper.selectCount(new QueryWrapper<SysTenant>().eq("code", req.code())) > 0)
            throw new BizException("租户编码已存在");
        SysTenant t = new SysTenant();
        t.setCode(req.code());
        t.setName(req.name());
        t.setDomain(req.domain() == null ? "shared" : req.domain());
        t.setStatus(req.status() == null ? Constants.STATUS_ENABLED : req.status());
        tenantMapper.insert(t);
        return t;
    }

    @Transactional
    public void tenantUpdate(Long id, Reqs.TenantReq req) {
        SysTenant t = tenantMapper.selectById(id);
        if (t == null) throw new BizException("租户不存在");
        t.setCode(req.code());
        t.setName(req.name());
        t.setDomain(req.domain());
        if (req.status() != null) t.setStatus(req.status());
        tenantMapper.updateById(t);
    }

    @Transactional
    public void tenantDelete(Long id) {
        tenantMapper.deleteById(id);
    }
}