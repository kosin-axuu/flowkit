package cn.axuu.flowkit.admin.system.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.engine.OrgSyncService;
import cn.axuu.flowkit.admin.system.dto.Reqs;
import cn.axuu.flowkit.admin.system.entity.SysDept;
import cn.axuu.flowkit.admin.system.entity.SysUser;
import cn.axuu.flowkit.admin.system.mapper.SysDeptMapper;
import cn.axuu.flowkit.admin.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 部门树；同步为引擎组 dept-<id>（成员=该部门启用用户）。 */
@Service
public class SysDeptService {
    private final SysDeptMapper deptMapper;
    private final SysUserMapper userMapper;
    private final OrgSyncService sync;

    public SysDeptService(SysDeptMapper deptMapper, SysUserMapper userMapper, OrgSyncService sync) {
        this.deptMapper = deptMapper; this.userMapper = userMapper; this.sync = sync;
    }

    public List<SysDept> tree() {
        List<SysDept> all = deptMapper.selectList(new QueryWrapper<SysDept>().orderByAsc("sort", "id"));
        Map<Long, SysDept> byId = new LinkedHashMap<>();
        all.forEach(d -> { d.setChildren(new ArrayList<>()); byId.put(d.getId(), d); });
        List<SysDept> roots = new ArrayList<>();
        for (SysDept d : all) {
            SysDept p = d.getParentId() == null ? null : byId.get(d.getParentId());
            if (p == null) roots.add(d); else p.getChildren().add(d);
        }
        return roots;
    }

    @Transactional
    public SysDept create(Reqs.DeptReq req) {
        SysDept d = new SysDept();
        d.setParentId(req.parentId() == null ? 0L : req.parentId());
        d.setName(req.name()); d.setLeaderUserId(req.leaderUserId());
        d.setSort(req.sort() == null ? 0 : req.sort());
        d.setStatus(req.status() == null ? Constants.STATUS_ENABLED : req.status());
        d.setTenantId(req.tenantId() == null ? "" : req.tenantId());
        deptMapper.insert(d);
        sync.deptGroupUpsert(d, List.of());
        return d;
    }

    @Transactional
    public void update(Long id, Reqs.DeptReq req) {
        SysDept d = deptMapper.selectById(id);
        if (d == null) throw new BizException("部门不存在");
        if (id.equals(req.parentId())) throw new BizException("父部门不能是自己");
        d.setParentId(req.parentId() == null ? 0L : req.parentId());
        d.setName(req.name()); d.setLeaderUserId(req.leaderUserId());
        if (req.sort() != null) d.setSort(req.sort());
        if (req.status() != null) d.setStatus(req.status());
        if (req.tenantId() != null) d.setTenantId(req.tenantId());
        deptMapper.updateById(d);
        sync.deptGroupUpsert(d, List.of());
    }

    @Transactional
    public void delete(Long id) {
        SysDept d = deptMapper.selectById(id);
        if (d == null) throw new BizException("部门不存在");
        if (deptMapper.selectCount(new QueryWrapper<SysDept>().eq("parent_id", id)) > 0) throw new BizException("存在子部门，先处理下级");
        if (userMapper.selectCount(new QueryWrapper<SysUser>().eq("dept_id", id)) > 0) throw new BizException("部门下仍有用户，先迁移");
        deptMapper.deleteById(id);
        sync.deptGroupDelete(id);
    }
}