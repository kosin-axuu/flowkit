package cn.axuu.flowkit.admin.engine;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.system.entity.SysDept;
import cn.axuu.flowkit.admin.system.entity.SysRole;
import cn.axuu.flowkit.admin.system.entity.SysUser;
import cn.axuu.flowkit.admin.system.entity.SysUserRole;
import cn.axuu.flowkit.admin.system.mapper.SysDeptMapper;
import cn.axuu.flowkit.admin.system.mapper.SysRoleMapper;
import cn.axuu.flowkit.admin.system.mapper.SysUserMapper;
import cn.axuu.flowkit.admin.system.mapper.SysUserRoleMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 组织 -> 引擎的同步载荷装配（谁该进哪个组，admin 说了算，引擎只是投影）。
 * 组集合 = 角色码 + dept-<id>（ADR-0017 部署期展开 candidateGroups 的依据）。
 */
@Service
public class OrgSyncService {
    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final SysDeptMapper deptMapper;
    private final SyncTaskService queue;

    public OrgSyncService(SysUserMapper userMapper, SysUserRoleMapper userRoleMapper, SysRoleMapper roleMapper,
                          SysDeptMapper deptMapper, SyncTaskService queue) {
        this.userMapper = userMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleMapper = roleMapper;
        this.deptMapper = deptMapper;
        this.queue = queue;
    }

    public List<String> groupsOfUser(SysUser u) {
        List<String> groups = new ArrayList<>();
        if (u.getDeptId() != null) groups.add(Constants.GROUP_DEPT_PREFIX + u.getDeptId());
        for (SysUserRole ur : userRoleMapper.selectList(new QueryWrapper<SysUserRole>().eq("user_id", u.getId()))) {
            SysRole r = roleMapper.selectById(ur.getRoleId());
            if (r != null && Constants.STATUS_ENABLED.equals(r.getStatus())) groups.add(r.getCode());
        }
        return groups;
    }

    /**
     * 用户 upsert（禁用直接删；启用推全量组）。组任务排在用户任务后，FIFO 消费保证解析顺序。
     */
    public void userUpsert(SysUser u) {
        if (!Constants.STATUS_ENABLED.equals(u.getStatus())) {
            userDelete(u.getUsername());
            return;
        }
        queue.enqueueAllEngines(Constants.ENTITY_USER, u.getUsername(), Constants.OP_UPSERT,
                new Payloads.UserPayload(u.getUsername(), u.getNickname(), u.getEmail(), groupsOfUser(u)));
    }

    public void userDelete(String username) {
        queue.enqueueAllEngines(Constants.ENTITY_USER, username, Constants.OP_DELETE, null);
    }

    public List<String> usernamesOfRole(Long roleId) {
        return usernamesOf(q -> userRoleMapper.selectList(new QueryWrapper<SysUserRole>().eq("role_id", roleId))
                .forEach(ur -> q.add(ur.getUserId())));
    }

    public List<String> usernamesOfDept(Long deptId) {
        List<Long> ids = new ArrayList<>();
        userMapper.selectList(new QueryWrapper<SysUser>().eq("dept_id", deptId).eq("status", Constants.STATUS_ENABLED))
                .forEach(u -> ids.add(u.getId()));
        return resolveUsernames(ids);
    }

    /**
     * 角色码作为引擎候选组（含成员增删 diff，removed 由调用方给旧成员）。
     */
    public void roleGroupUpsert(SysRole role, List<String> removed) {
        queue.enqueueAllEngines(Constants.ENTITY_GROUP, role.getCode(), Constants.OP_UPSERT,
                new Payloads.GroupPayload(role.getCode(), role.getName(), usernamesOfRole(role.getId()), removed));
    }

    public void roleGroupDelete(String code) {
        queue.enqueueAllEngines(Constants.ENTITY_GROUP, code, Constants.OP_DELETE, null);
    }

    /**
     * 部门组 dept-<id>，成员=该部门启用用户。
     */
    public void deptGroupUpsert(SysDept dept, List<String> removed) {
        queue.enqueueAllEngines(Constants.ENTITY_GROUP, Constants.GROUP_DEPT_PREFIX + dept.getId(), Constants.OP_UPSERT,
                new Payloads.GroupPayload(Constants.GROUP_DEPT_PREFIX + dept.getId(), "部门-" + dept.getName(),
                        usernamesOfDept(dept.getId()), removed));
    }

    public void deptGroupDelete(Long deptId) {
        queue.enqueueAllEngines(Constants.ENTITY_GROUP, Constants.GROUP_DEPT_PREFIX + deptId, Constants.OP_DELETE, null);
    }

    /**
     * 全量重放（引擎库丢失/初装后的修复手段）。
     */
    public int replayAll() {
        int n = 0;
        for (SysDept d : deptMapper.selectList(new QueryWrapper<SysDept>().eq("status", Constants.STATUS_ENABLED))) {
            deptGroupUpsert(d, List.of());
            n++;
        }
        for (SysRole r : roleMapper.selectList(new QueryWrapper<SysRole>().eq("status", Constants.STATUS_ENABLED))) {
            roleGroupUpsert(r, List.of());
            n++;
        }
        for (SysUser u : userMapper.selectList(new QueryWrapper<SysUser>().eq("status", Constants.STATUS_ENABLED))) {
            userUpsert(u);
            n++;
        }
        return n;
    }

    private interface Collector {
        void run(Object ignored);
    }

    private List<String> usernamesOf(java.util.function.Consumer<List<Long>> fill) {
        List<Long> ids = new ArrayList<>();
        fill.accept(ids);
        return resolveUsernames(ids);
    }

    private List<String> resolveUsernames(List<Long> ids) {
        if (ids.isEmpty()) return List.of();
        List<String> names = new ArrayList<>();
        userMapper.selectBatchIds(ids).stream()
                .filter(u -> Constants.STATUS_ENABLED.equals(u.getStatus()))
                .forEach(u -> names.add(u.getUsername()));
        return names;
    }
}