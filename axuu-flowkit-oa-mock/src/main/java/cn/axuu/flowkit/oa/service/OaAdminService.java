package cn.axuu.flowkit.oa.service;

import cn.axuu.flowkit.oa.common.BizException;
import cn.axuu.flowkit.oa.common.OaDtos;
import cn.axuu.flowkit.oa.common.OaOrgRules;
import cn.axuu.flowkit.oa.repository.OaOrgRepository;
import cn.axuu.flowkit.oa.repository.OaOrgRepository.DeptRow;
import cn.axuu.flowkit.oa.repository.OaOrgRepository.EmployeeRow;
import cn.axuu.flowkit.oa.repository.OaOrgRepository.PositionRow;
import cn.axuu.flowkit.oa.repository.OaOrgRepository.RoleRow;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 公共人事 OA 的维护端口：部门、岗位、角色、人员与演示数据。 */
@Service
public class OaAdminService {
    private final OaOrgRepository repo;

    public OaAdminService(OaOrgRepository repo) { this.repo = repo; }

    @Transactional
    public Map<String, Object> saveDept(OaDtos.DeptReq req) {
        String code = OaOrgRules.code(req.deptCode(), "deptCode");
        String name = trimReq(req.deptName(), "deptName");
        String parent = blankToEmpty(req.parentCode());
        if (!parent.isEmpty()) {
            parent = OaOrgRules.code(parent, "parentCode");
            if (parent.equals(code)) throw new BizException("上级部门不能是自身");
            DeptRow parentRow = repo.findDept(parent);
            if (parentRow == null) throw new BizException("上级部门不存在: " + parent);
        }
        String leader = OaOrgRules.text(req.leaderUser());
        if (leader != null && repo.findEmployee(leader) == null) throw new BizException("部门负责人不存在: " + leader);

        List<DeptRow> all = new ArrayList<>(repo.allDepts());
        Map<String, String> parents = new HashMap<>();
        for (DeptRow d : all) parents.put(d.deptCode(), d.parentCode());
        if (all.stream().anyMatch(d -> d.deptCode().equals(code))) {
            String cur = parent;
            Set<String> seen = new HashSet<>();
            while (cur != null && !cur.isEmpty()) {
                if (!seen.add(cur)) throw new BizException("部门层级存在循环引用");
                if (cur.equals(code)) throw new BizException("不能把部门移动到自己的下级部门");
                cur = parents.get(cur);
            }
        }
        DeptRow old = repo.findDept(code);
        DeptRow row = new DeptRow(old == null ? 0L : old.id(), code, name, parent,
                old == null ? "" : old.ancestors(), leader, req.sort() == null ? 0 : req.sort(), OaOrgRules.status(req.status()));
        repo.upsertDept(row);
        rebuildAncestors();
        return deptView(repo.findDept(code));
    }

    @Transactional
    public void deleteDept(String rawCode) {
        String code = OaOrgRules.code(rawCode, "deptCode");
        DeptRow dept = repo.findDept(code);
        if (dept == null) throw new BizException("部门不存在: " + code);
        if (repo.allDepts().stream().anyMatch(d -> code.equals(d.parentCode()))) throw new BizException("请先删除或迁移子部门");
        if (repo.allEmployees().stream().anyMatch(e -> code.equals(e.deptCode()))) throw new BizException("部门下仍有人员，不能删除");
        repo.deleteRoleDeptByDept(code);
        repo.deleteDept(code);
        rebuildAncestors();
    }

    @Transactional
    public Map<String, Object> savePosition(OaDtos.PositionReq req) {
        String code = OaOrgRules.code(req.positionCode(), "positionCode");
        PositionRow old = repo.findPosition(code);
        PositionRow row = new PositionRow(old == null ? 0L : old.id(), code, trimReq(req.positionName(), "positionName"),
                req.sort() == null ? 0 : req.sort(), OaOrgRules.status(req.status()), OaOrgRules.text(req.remark()));
        repo.upsertPosition(row);
        PositionRow saved = repo.findPosition(code);
        return positionView(saved);
    }

    public void deletePosition(String rawCode) {
        String code = OaOrgRules.code(rawCode, "positionCode");
        if (repo.findPosition(code) == null) throw new BizException("岗位不存在: " + code);
        if (repo.allEmployees().stream().anyMatch(e -> code.equals(e.positionCode()))) {
            throw new BizException("仍有人员使用该岗位，不能删除");
        }
        repo.deletePosition(code);
    }

    @Transactional
    public Map<String, Object> saveRole(OaDtos.RoleReq req) {
        String code = OaOrgRules.code(req.roleCode(), "roleCode");
        String scope = OaOrgRules.dataScope(req.dataScope());
        List<String> custom = new ArrayList<>();
        if (req.customDeptCodes() != null) {
            Set<String> seen = new LinkedHashSet<>();
            for (String raw : req.customDeptCodes()) {
                if (raw == null || raw.isBlank()) continue;
                String dc = OaOrgRules.code(raw, "customDeptCode");
                if (repo.findDept(dc) == null) throw new BizException("自定义部门不存在: " + dc);
                seen.add(dc);
            }
            custom.addAll(seen);
        }
        if ("CUSTOM_DEPT".equals(scope) && req.customDeptCodes() != null && custom.isEmpty()) {
            throw new BizException("CUSTOM_DEPT 至少选择一个自定义部门");
        }
        RoleRow old = repo.findRole(code);
        RoleRow row = new RoleRow(old == null ? 0L : old.id(), code, trimReq(req.roleName(), "roleName"), scope,
                req.sort() == null ? 0 : req.sort(), OaOrgRules.status(req.status()), OaOrgRules.text(req.remark()));
        repo.upsertRole(row);
        if ("CUSTOM_DEPT".equals(scope)) {
            if (req.customDeptCodes() != null) repo.replaceRoleDepts(code, custom);
            else if (repo.roleDeptCodes(code).isEmpty()) throw new BizException("CUSTOM_DEPT 至少选择一个自定义部门");
        } else {
            repo.replaceRoleDepts(code, List.of());
        }
        return roleView(repo.findRole(code));
    }

    @Transactional
    public void deleteRole(String rawCode) {
        String code = OaOrgRules.code(rawCode, "roleCode");
        if (repo.findRole(code) == null) throw new BizException("角色不存在: " + code);
        if (repo.allUserRoles().values().stream().anyMatch(list -> list.contains(code))) {
            throw new BizException("角色仍分配给人员，不能删除");
        }
        repo.deleteRole(code);
    }

    @Transactional
    public Map<String, Object> saveEmployee(OaDtos.EmployeeReq req) {
        String username = OaOrgRules.username(req.username());
        String deptCode = OaOrgRules.code(req.deptCode(), "deptCode");
        if (repo.findDept(deptCode) == null) throw new BizException("部门不存在: " + deptCode);
        String position = OaOrgRules.text(req.positionCode());
        if (position != null) {
            position = OaOrgRules.code(position, "positionCode");
            if (repo.findPosition(position) == null) throw new BizException("岗位不存在: " + position);
        }
        String displayName = trimReq(req.displayName(), "displayName");
        EmployeeRow old = repo.findEmployee(username);
        String employeeNo = OaOrgRules.text(req.employeeNo());
        if (employeeNo == null) employeeNo = old == null ? ("OA-" + username.toUpperCase()) : old.employeeNo();

        List<String> roles = null;
        if (req.roles() != null) {
            Set<String> seen = new LinkedHashSet<>();
            for (String raw : req.roles()) {
                if (raw == null || raw.isBlank()) continue;
                String rc = OaOrgRules.code(raw, "roleCode");
                if (repo.findRole(rc) == null) throw new BizException("角色不存在: " + rc);
                seen.add(rc);
            }
            roles = new ArrayList<>(seen);
        }
        EmployeeRow row = new EmployeeRow(old == null ? 0L : old.id(), username, employeeNo, displayName, deptCode,
                position, OaOrgRules.text(req.email()), OaOrgRules.text(req.mobile()),
                req.hireDate(), req.sort() == null ? 0 : req.sort(), OaOrgRules.status(req.status()), OaOrgRules.text(req.remark()));
        try {
            repo.upsertEmployee(row);
            if (roles != null) repo.replaceUserRoles(username, roles);
        } catch (DataIntegrityViolationException e) {
            throw new BizException("工号或账号已存在: " + employeeNo + " / " + username);
        }
        return employeeMap(repo.findEmployee(username), true);
    }

    @Transactional
    public void deleteEmployee(String rawUsername) {
        String username = OaOrgRules.username(rawUsername);
        EmployeeRow e = repo.findEmployee(username);
        if (e == null) throw new BizException("人员不存在: " + username);
        if (repo.allDepts().stream().anyMatch(d -> username.equals(d.leaderUser()))) {
            throw new BizException("该人员仍是部门负责人，请先更换负责人");
        }
        repo.deleteEmployee(username);
    }

    /** 首次启动写入演示数据；已存在任意部门或人员时整体跳过，避免覆盖真实维护内容。 */
    @Transactional
    public void seedDefaults() {
        if (repo.count("oa_dept") > 0 || repo.count("oa_employee") > 0) return;

        saveDept(new OaDtos.DeptReq("GROUP", "集团总部", "", null, 1, 1));
        saveDept(new OaDtos.DeptReq("EXEC", "经理层", "GROUP", null, 10, 1));
        saveDept(new OaDtos.DeptReq("HR", "人力资源部", "GROUP", null, 20, 1));
        saveDept(new OaDtos.DeptReq("FIN", "财务部", "GROUP", null, 30, 1));
        saveDept(new OaDtos.DeptReq("DIGITAL", "数字化中心", "GROUP", null, 40, 1));
        saveDept(new OaDtos.DeptReq("RD", "研发部", "DIGITAL", null, 50, 1));
        saveDept(new OaDtos.DeptReq("GRAIN", "储备粮库", "GROUP", null, 60, 1));

        savePosition(new OaDtos.PositionReq("staff", "职员", 1, 1, "通用岗位"));
        savePosition(new OaDtos.PositionReq("dept_head", "部门负责人", 2, 1, ""));
        savePosition(new OaDtos.PositionReq("vp", "集团高管", 3, 1, ""));
        savePosition(new OaDtos.PositionReq("accountant", "财务会计", 4, 1, ""));
        savePosition(new OaDtos.PositionReq("engineer", "研发工程师", 5, 1, ""));
        savePosition(new OaDtos.PositionReq("keeper", "仓管员", 6, 1, ""));
        savePosition(new OaDtos.PositionReq("registrar", "登记员", 7, 1, ""));
        savePosition(new OaDtos.PositionReq("hr_specialist", "人事专员", 8, 1, ""));

        saveRole(new OaDtos.RoleReq("SUPER_ADMIN", "平台管理员", "ALL", List.of(), 1, 1, "全量数据范围"));
        saveRole(new OaDtos.RoleReq("HR_ADMIN", "人事管理员", "ALL", List.of(), 2, 1, "公司人事维护"));
        saveRole(new OaDtos.RoleReq("DEPT_MANAGER", "部门负责人", "DEPT_AND_CHILD", List.of(), 3, 1, "本部门及下级"));
        saveRole(new OaDtos.RoleReq("FINANCE_APPROVER", "财务审批人", "CUSTOM_DEPT", List.of("FIN", "EXEC"), 4, 1, "指定财务与经理层"));
        saveRole(new OaDtos.RoleReq("GRAIN_APPROVER", "粮食业务审批人", "DEPT_AND_CHILD", List.of(), 5, 1, ""));
        saveRole(new OaDtos.RoleReq("APPROVER", "普通审批人", "SELF", List.of(), 6, 1, ""));
        saveRole(new OaDtos.RoleReq("EMPLOYEE", "普通员工", "SELF", List.of(), 7, 1, ""));

        employee("admin", "E0001", "平台管理员", "GROUP", "staff", 1, List.of("SUPER_ADMIN", "HR_ADMIN", "APPROVER", "EMPLOYEE"), LocalDate.of(2020, 1, 1), null);
        employee("hr1", "E0002", "人事专员小林", "HR", "hr_specialist", 1, List.of("HR_ADMIN", "APPROVER", "EMPLOYEE"), LocalDate.of(2022, 3, 1), null);
        employee("zhang", "E0003", "张工", "RD", "dept_head", 1, List.of("DEPT_MANAGER", "APPROVER", "EMPLOYEE"), LocalDate.of(2021, 6, 15), null);
        employee("li", "E0004", "李工", "RD", "engineer", 1, List.of("APPROVER", "EMPLOYEE"), LocalDate.of(2023, 7, 1), null);
        employee("wang", "E0005", "王工", "DIGITAL", "dept_head", 1, List.of("DEPT_MANAGER", "APPROVER", "EMPLOYEE"), LocalDate.of(2021, 4, 10), null);
        employee("boss", "E0006", "赵经理", "EXEC", "vp", 1, List.of("DEPT_MANAGER", "FINANCE_APPROVER", "APPROVER", "EMPLOYEE"), LocalDate.of(2019, 1, 1), null);
        employee("vp1", "E0007", "钱副总", "EXEC", "vp", 1, List.of("APPROVER", "EMPLOYEE"), LocalDate.of(2020, 2, 1), null);
        employee("vp2", "E0008", "孙副总", "EXEC", "vp", 1, List.of("APPROVER", "EMPLOYEE"), LocalDate.of(2020, 5, 1), null);
        employee("vp3", "E0009", "周副总", "EXEC", "vp", 1, List.of("APPROVER", "EMPLOYEE"), LocalDate.of(2020, 8, 1), null);
        employee("fin1", "E0010", "吴财务", "FIN", "accountant", 1, List.of("FINANCE_APPROVER", "DEPT_MANAGER", "APPROVER", "EMPLOYEE"), LocalDate.of(2022, 1, 10), null);
        employee("keeper", "E0011", "库管员老周", "GRAIN", "keeper", 1, List.of("DEPT_MANAGER", "GRAIN_APPROVER", "APPROVER", "EMPLOYEE"), LocalDate.of(2021, 10, 1), null);
        employee("reg1", "E0012", "登记员小陈", "GRAIN", "registrar", 1, List.of("APPROVER", "EMPLOYEE"), LocalDate.of(2024, 4, 1), null);
        employee("former", "E0099", "离职演示账号", "RD", "staff", 0, List.of("EMPLOYEE"), LocalDate.of(2020, 9, 1), "用于验证停用人员不能作为办理人");

        saveDept(new OaDtos.DeptReq("GROUP", "集团总部", "", "boss", 1, 1));
        saveDept(new OaDtos.DeptReq("EXEC", "经理层", "GROUP", "boss", 10, 1));
        saveDept(new OaDtos.DeptReq("HR", "人力资源部", "GROUP", "hr1", 20, 1));
        saveDept(new OaDtos.DeptReq("FIN", "财务部", "GROUP", "fin1", 30, 1));
        saveDept(new OaDtos.DeptReq("DIGITAL", "数字化中心", "GROUP", "wang", 40, 1));
        saveDept(new OaDtos.DeptReq("RD", "研发部", "DIGITAL", "zhang", 50, 1));
        saveDept(new OaDtos.DeptReq("GRAIN", "储备粮库", "GROUP", "keeper", 60, 1));
    }

    private void employee(String username, String no, String name, String dept, String pos, int status,
                          List<String> roles, LocalDate hireDate, String remark) {
        String email = username + "@flowkit.local";
        saveEmployee(new OaDtos.EmployeeReq(username, no, name, dept, pos, email, null, hireDate, 1, status, remark, roles));
    }

    private void rebuildAncestors() {
        List<DeptRow> all = repo.allDepts();
        Map<String, DeptRow> byCode = new LinkedHashMap<>();
        for (DeptRow d : all) byCode.put(d.deptCode(), d);
        for (DeptRow d : all) {
            List<String> chain = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            seen.add(d.deptCode());
            String cur = d.parentCode();
            while (cur != null && !cur.isEmpty()) {
                if (!seen.add(cur)) throw new BizException("部门层级存在循环引用: " + d.deptCode());
                chain.add(0, cur);
                DeptRow p = byCode.get(cur);
                if (p == null) throw new BizException("部门上级不存在: " + cur);
                cur = p.parentCode();
            }
            String ancestors = String.join(",", chain);
            if (!ancestors.equals(d.ancestors())) repo.updateDeptAncestors(d.deptCode(), ancestors);
        }
    }

    private static Map<String, Object> deptView(DeptRow d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("deptCode", d.deptCode()); m.put("deptName", d.deptName()); m.put("parentCode", d.parentCode());
        m.put("ancestors", d.ancestors()); m.put("leaderUser", d.leaderUser());
        m.put("sort", d.sort()); m.put("status", d.status());
        return m;
    }

    private static Map<String, Object> positionView(PositionRow p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("positionCode", p.positionCode()); m.put("positionName", p.positionName());
        m.put("sort", p.sort()); m.put("status", p.status()); m.put("remark", p.remark());
        return m;
    }

    private Map<String, Object> roleView(RoleRow r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("roleCode", r.roleCode()); m.put("roleName", r.roleName()); m.put("dataScope", r.dataScope());
        m.put("customDeptCodes", repo.roleDeptCodes(r.roleCode())); m.put("sort", r.sort()); m.put("status", r.status()); m.put("remark", r.remark());
        return m;
    }

    private Map<String, Object> employeeMap(EmployeeRow e, boolean detailed) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("username", e.username()); m.put("employeeNo", e.employeeNo()); m.put("displayName", e.displayName());
        m.put("deptCode", e.deptCode()); m.put("positionCode", e.positionCode()); m.put("email", e.email()); m.put("mobile", e.mobile());
        m.put("hireDate", e.hireDate()); m.put("sort", e.sort()); m.put("status", e.status()); m.put("active", e.status() == 1);
        m.put("remark", e.remark());
        if (detailed) m.put("roles", repo.userRoles(e.username()));
        return m;
    }

    private static String blankToEmpty(String s) { return s == null ? "" : s.trim(); }

    private static String trimReq(String raw, String label) {
        if (raw == null || raw.isBlank()) throw new BizException(label + " 不能为空");
        return raw.trim();
    }
}
