package cn.axuu.flowkit.admin.security;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog;
import cn.axuu.flowkit.admin.model.mapper.BpmInstanceStartLogMapper;
import cn.axuu.flowkit.admin.system.entity.SysDept;
import cn.axuu.flowkit.admin.system.entity.SysRole;
import cn.axuu.flowkit.admin.system.entity.SysUser;
import cn.axuu.flowkit.admin.system.mapper.SysDeptMapper;
import cn.axuu.flowkit.admin.system.mapper.SysRoleMapper;
import cn.axuu.flowkit.admin.system.mapper.SysUserMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 数据权限（M5c，sys_role.data_scope 唯一出处）：ALL > DEPT(含下级) > SELF，多角色取最宽。
 * 语义锚点（演示库）：实例可见性 = 发起人(start_by 归因)在可见人员集合内；
 * 引擎直启、无 admin 归因的实例仅 ALL 范围可见（Roadmap 已登记的边界）。
 */
@Service
public class DataScopeService {
    private final SysRoleMapper roleMapper;
    private final SysDeptMapper deptMapper;
    private final SysUserMapper userMapper;
    private final BpmInstanceStartLogMapper startLogMapper;

    public DataScopeService(SysRoleMapper roleMapper, SysDeptMapper deptMapper,
                            SysUserMapper userMapper, BpmInstanceStartLogMapper startLogMapper) {
        this.roleMapper = roleMapper; this.deptMapper = deptMapper;
        this.userMapper = userMapper; this.startLogMapper = startLogMapper;
    }

    /** null = 不限制（ALL/超管）；否则为可见的发起人 username 集合。 */
    public Set<String> visibleStartUsers(LoginPrincipal p) {
        if (p == null) return Set.of();
        if (p.superAdmin()) return null;
        List<SysRole> roles = roleMapper.selectList(
                new QueryWrapper<SysRole>().in("code", p.roleCodes()).eq("status", Constants.STATUS_ENABLED));
        Set<String> users = new HashSet<>();
        users.add(p.username()); // 任何 scope 至少可见自己
        for (SysRole r : roles) {
            String scope = r.getDataScope() == null ? "SELF" : r.getDataScope();
            if ("ALL".equals(scope)) return null;
            if ("DEPT".equals(scope)) {
                for (Long deptId : deptSubtree(p.deptId())) {
                    for (SysUser u : userMapper.selectList(new QueryWrapper<SysUser>().eq("dept_id", deptId))) {
                        if (u.getUsername() != null) users.add(u.getUsername());
                    }
                }
            }
        }
        return users;
    }

    /** 实例可见性断言：不可见抛 AccessDenied（GlobalExceptionHandler 透传 403，M4b 已修）。 */
    public void assertInstanceVisible(LoginPrincipal p, String engine, String processInstanceId) {
        Set<String> visible = visibleStartUsers(p);
        if (visible == null) return;
        BpmInstanceStartLog log = startLogMapper.selectOne(new QueryWrapper<BpmInstanceStartLog>()
                .eq("engine", engine).eq("process_instance_id", processInstanceId));
        String startUser = log == null ? null : log.getStartUser();
        if (startUser == null) throw new AccessDeniedException("该实例无 admin 发起归因，仅 ALL 数据范围可见");
        if (!visible.contains(startUser)) throw new AccessDeniedException("按当前数据权限范围，该实例不可见");
    }

    /** 部门子树 id 集合（含自身；树深有限，visited 防环）。 */
    public Set<Long> deptSubtree(Long rootId) {
        Set<Long> out = new HashSet<>();
        if (rootId == null) return out;
        List<SysDept> all = deptMapper.selectList(new QueryWrapper<>());
        Deque<Long> stack = new ArrayDeque<>();
        stack.push(rootId);
        while (!stack.isEmpty()) {
            Long cur = stack.pop();
            if (!out.add(cur)) continue;
            for (SysDept d : all) if (cur.equals(d.getParentId())) stack.push(d.getId());
        }
        return out;
    }
}