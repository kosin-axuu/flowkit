package cn.axuu.flowkit.admin.security;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog;
import cn.axuu.flowkit.admin.model.mapper.BpmInstanceStartLogMapper;
import cn.axuu.flowkit.admin.system.entity.SysRole;
import cn.axuu.flowkit.admin.system.mapper.SysRoleMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 管理台实例可见性范围（无本地部门/员工主数据表后，收敛为 ALL 与 SELF 两档；多角色取最宽）。
 */
@Service
public class DataScopeService {
    private final SysRoleMapper roleMapper;
    private final BpmInstanceStartLogMapper startLogMapper;

    public DataScopeService(SysRoleMapper roleMapper, BpmInstanceStartLogMapper startLogMapper) {
        this.roleMapper = roleMapper;
        this.startLogMapper = startLogMapper;
    }

    /** {@code null} 表示不限制（超管或任一角色为 ALL）；否则仅可见本人发起的实例。 */
    public Set<String> visibleStartUsers(LoginPrincipal p) {
        if (p == null) return Set.of();
        if (p.superAdmin()) return null;
        if (p.roleCodes() != null && !p.roleCodes().isEmpty()) {
            List<SysRole> roles = roleMapper.selectList(
                    new QueryWrapper<SysRole>().in("code", p.roleCodes()).eq("status", Constants.STATUS_ENABLED));
            for (SysRole r : roles) {
                if ("ALL".equals(r.getDataScope())) return null;
            }
        }
        Set<String> users = new HashSet<>();
        users.add(p.username());
        return users;
    }

    /** 实例可见性断言：不可见抛 AccessDenied（403）。 */
    public void assertInstanceVisible(LoginPrincipal p, String engine, String processInstanceId) {
        Set<String> visible = visibleStartUsers(p);
        if (visible == null) return;
        BpmInstanceStartLog log = startLogMapper.selectOne(new QueryWrapper<BpmInstanceStartLog>()
                .eq("engine", engine).eq("process_instance_id", processInstanceId));
        String startUser = log == null ? null : log.getStartUser();
        if (startUser == null) throw new AccessDeniedException("该实例无 admin 发起归因，仅 ALL 数据范围可见");
        if (!visible.contains(startUser)) throw new AccessDeniedException("按当前数据权限范围，该实例不可见");
    }
}
