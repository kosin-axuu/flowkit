package cn.axuu.flowkit.flowable.open.org;

import cn.axuu.flowkit.flowable.open.service.OpenOrgService;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** SELF_MANAGED 的组织提供者：只读适配现有引擎自治组织表 open_org_*。 */
@Component
public class LocalDbOrgProvider implements OrgDirectoryProvider {
    private final OpenOrgService orgService;

    public LocalDbOrgProvider(OpenOrgService orgService) { this.orgService = orgService; }

    @Override public boolean isUserActive(String tenantId, String username) { return orgService.isUserActive(tenantId, username); }
    @Override public boolean isRoleActive(String tenantId, String roleCode) { return orgService.isRoleActive(tenantId, roleCode); }
    @Override public boolean isDeptActive(String tenantId, String deptCode) { return orgService.isDeptActive(tenantId, deptCode); }
    @Override public boolean isPositionActive(String tenantId, String positionCode) { return false; }
    @Override public String resolveUserDept(String tenantId, String username) { return orgService.resolveUserDept(tenantId, username); }
    @Override public String resolveActiveDeptLeader(String tenantId, String username) { return orgService.resolveActiveDeptLeader(tenantId, username); }

    @Override
    public DataScope resolveDataScope(String tenantId, String username) {
        OpenOrgService.DataScope s = orgService.resolveDataScope(tenantId, username);
        return new DataScope(s.all(), s.deptCodes() == null ? Set.of() : s.deptCodes(), s.selfUser());
    }

    @Override
    public List<String> resolveUserGroups(String tenantId, String username) {
        LinkedHashSet<String> out = new LinkedHashSet<>(orgService.resolveUserGroups(tenantId, username));
        String dept = resolveUserDept(tenantId, username);
        if (dept != null && !dept.isBlank()) out.add("dept-" + dept);
        return new ArrayList<>(out);
    }

    @Override public List<Map<String, Object>> listDepts(String tenantId) { return orgService.listDepts(tenantId); }
    @Override public List<Map<String, Object>> listUsers(String tenantId, String deptCode, Integer status, String keyword) {
        return orgService.listUsers(tenantId, deptCode, status, keyword);
    }
    @Override public List<Map<String, Object>> listRoles(String tenantId) { return orgService.listRoles(tenantId); }
}
