package cn.axuu.flowkit.oa.service;

import cn.axuu.flowkit.oa.common.BizException;
import cn.axuu.flowkit.oa.common.OaDtos;
import cn.axuu.flowkit.oa.common.OaOrgRules;
import cn.axuu.flowkit.oa.repository.OaOrgRepository;
import cn.axuu.flowkit.oa.repository.OaOrgRepository.DeptRow;
import cn.axuu.flowkit.oa.repository.OaOrgRepository.EmployeeRow;
import cn.axuu.flowkit.oa.repository.OaOrgRepository.PositionRow;
import cn.axuu.flowkit.oa.repository.OaOrgRepository.RoleRow;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 对引擎 / 业务方只读目录服务；所有方法均按当前 OA 主数据现算，不保存引擎副本。 */
@Service
public class OaDirectoryService {
    private final OaOrgRepository repo;

    public OaDirectoryService(OaOrgRepository repo) { this.repo = repo; }

    public List<Map<String, Object>> listDepts(boolean tree, Integer status) {
        List<DeptRow> depts = repo.allDepts().stream()
                .filter(d -> status == null || d.status() == status).toList();
        Map<String, String> names = employeeNames();
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, Map<String, Object>> byCode = new LinkedHashMap<>();
        for (DeptRow d : depts) {
            Map<String, Object> m = deptView(d, names);
            if (tree) m.put("children", new ArrayList<Map<String, Object>>());
            rows.add(m);
            byCode.put(d.deptCode(), m);
        }
        if (!tree) return rows;
        List<Map<String, Object>> roots = new ArrayList<>();
        for (DeptRow d : depts) {
            Map<String, Object> m = byCode.get(d.deptCode());
            Map<String, Object> parent = byCode.get(d.parentCode());
            if (d.parentCode() == null || d.parentCode().isBlank() || parent == null) roots.add(m);
            else {
                @SuppressWarnings("unchecked") List<Map<String, Object>> children = (List<Map<String, Object>>) parent.get("children");
                children.add(m);
            }
        }
        return roots;
    }

    public List<String> subDeptCodes(String rawCode) {
        String code = OaOrgRules.code(rawCode, "deptCode");
        List<DeptRow> all = repo.allDepts();
        DeptRow root = all.stream().filter(d -> d.deptCode().equals(code)).findFirst()
                .orElseThrow(() -> new BizException("部门不存在: " + code));
        if (root.status() != 1) return List.of();
        Map<String, List<String>> children = new HashMap<>();
        for (DeptRow d : all) if (d.status() == 1) children.computeIfAbsent(d.parentCode(), k -> new ArrayList<>()).add(d.deptCode());
        LinkedHashSet<String> out = new LinkedHashSet<>();
        ArrayDeque<String> q = new ArrayDeque<>();
        q.add(code);
        while (!q.isEmpty()) {
            String cur = q.poll();
            if (!out.add(cur)) continue;
            q.addAll(children.getOrDefault(cur, List.of()));
        }
        return new ArrayList<>(out);
    }

    public List<Map<String, Object>> listUsers(String deptCode, String roleCode, Integer status, String keyword) {
        String dept = deptCode == null || deptCode.isBlank() ? null : OaOrgRules.code(deptCode, "deptCode");
        String role = roleCode == null || roleCode.isBlank() ? null : OaOrgRules.code(roleCode, "roleCode");
        String kw = keyword == null || keyword.isBlank() ? null : keyword.trim().toLowerCase(Locale.ROOT);
        DirectoryContext ctx = context();
        List<Map<String, Object>> out = new ArrayList<>();
        for (EmployeeRow e : ctx.employees.values()) {
            if (dept != null && !dept.equals(e.deptCode())) continue;
            if (status != null && e.status() != status) continue;
            List<String> roles = ctx.userRoles.getOrDefault(e.username(), List.of());
            if (role != null && !roles.contains(role)) continue;
            if (kw != null && !matchesKeyword(e, kw)) continue;
            out.add(userSummary(e, ctx));
        }
        return out;
    }

    public Map<String, Object> getUser(String rawUsername) {
        String username = rawUsername == null ? "" : rawUsername.trim();
        EmployeeRow e = repo.findEmployee(username);
        if (e == null) throw new BizException("人员不存在: " + username);
        DirectoryContext ctx = context();
        Map<String, Object> m = userSummary(e, ctx);
        PositionRow pos = e.positionCode() == null ? null : ctx.positions.get(e.positionCode());
        m.put("positionName", pos == null ? null : pos.positionName());
        m.put("deptName", ctx.depts.get(e.deptCode()) == null ? null : ctx.depts.get(e.deptCode()).deptName());
        m.put("deptAncestors", deptPath(e.deptCode(), ctx));
        Map<String, Object> scope = effectiveScope(e, ctx);
        m.put("dataScope", scope.get("dataScope"));
        m.put("dataScopes", scope.get("dataScopes"));
        m.put("visibleDeptCodes", scope.get("visibleDeptCodes"));
        m.put("allData", scope.get("all"));
        List<Map<String, Object>> roleDetails = new ArrayList<>();
        for (String rc : ctx.userRoles.getOrDefault(e.username(), List.of())) {
            RoleRow r = ctx.roles.get(rc);
            if (r == null || r.status() != 1) continue;
            Map<String, Object> rm = new LinkedHashMap<>();
            rm.put("roleCode", r.roleCode()); rm.put("roleName", r.roleName()); rm.put("dataScope", r.dataScope());
            rm.put("customDeptCodes", ctx.roleDepts.getOrDefault(r.roleCode(), List.of()));
            roleDetails.add(rm);
        }
        m.put("roleDetails", roleDetails);
        m.put("deptLeader", resolveDeptLeader(username));
        return m;
    }

    public Map<String, Object> batchCheck(OaDtos.BatchCheckReq req) {
        DirectoryContext ctx = context();
        Map<String, Object> out = new LinkedHashMap<>();
        List<String> invalidUsers = new ArrayList<>();
        List<String> invalidRoles = new ArrayList<>();
        List<String> invalidDepts = new ArrayList<>();
        List<Map<String, Object>> userRows = new ArrayList<>();
        List<Map<String, Object>> roleRows = new ArrayList<>();
        List<Map<String, Object>> tokenRows = new ArrayList<>();
        boolean allValid = true;

        if (req != null) {
            for (String username : req.allUsers()) {
                EmployeeRow e = ctx.employees.get(username);
                boolean ok = e != null && e.status() == 1;
                if (!ok) { invalidUsers.add(username); allValid = false; }
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("username", username); r.put("exists", e != null); r.put("active", ok);
                r.put("displayName", e == null ? null : e.displayName());
                r.put("deptCode", e == null ? null : e.deptCode());
                userRows.add(r);
            }
            for (String roleCode : req.allRoles()) {
                String code = roleCode.trim().toUpperCase(Locale.ROOT);
                RoleRow role = ctx.roles.get(code);
                boolean ok = role != null && role.status() == 1;
                if (!ok) { invalidRoles.add(code); allValid = false; }
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("roleCode", code); r.put("exists", role != null); r.put("active", ok);
                r.put("roleName", role == null ? null : role.roleName());
                roleRows.add(r);
            }
            if (req.tokens() != null) {
                for (String raw : req.tokens()) {
                    if (raw == null || raw.isBlank()) continue;
                    String token = raw.trim();
                    String type = "USER", code = token;
                    boolean ok;
                    if (token.startsWith("role:") || token.startsWith("group:")) {
                        type = "ROLE"; code = token.substring(token.indexOf(':') + 1).trim().toUpperCase(Locale.ROOT);
                        RoleRow role = ctx.roles.get(code); ok = role != null && role.status() == 1;
                        if (!ok && !invalidRoles.contains(code)) invalidRoles.add(code);
                    } else if (token.startsWith("dept:")) {
                        type = "DEPT"; code = token.substring(5).trim().toUpperCase(Locale.ROOT);
                        DeptRow d = ctx.depts.get(code); ok = d != null && d.status() == 1;
                        if (!ok && !invalidDepts.contains(code)) invalidDepts.add(code);
                    } else {
                        EmployeeRow e = ctx.employees.get(token); ok = e != null && e.status() == 1;
                        if (!ok && !invalidUsers.contains(token)) invalidUsers.add(token);
                    }
                    if (!ok) allValid = false;
                    Map<String, Object> r = new LinkedHashMap<>();
                    r.put("token", token); r.put("type", type); r.put("code", code); r.put("valid", ok);
                    tokenRows.add(r);
                }
            }
        }
        out.put("allValid", allValid);
        out.put("users", userRows); out.put("roles", roleRows); out.put("tokens", tokenRows);
        out.put("invalidUsers", invalidUsers); out.put("invalidRoles", invalidRoles); out.put("invalidDepts", invalidDepts);
        return out;
    }

    public List<Map<String, Object>> listRoles(Integer status) {
        DirectoryContext ctx = context();
        List<Map<String, Object>> out = new ArrayList<>();
        for (RoleRow r : ctx.roles.values()) {
            if (status != null && r.status() != status) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("roleCode", r.roleCode()); m.put("roleName", r.roleName()); m.put("dataScope", r.dataScope());
            m.put("customDeptCodes", ctx.roleDepts.getOrDefault(r.roleCode(), List.of()));
            m.put("usernames", usernamesByRole(r.roleCode(), ctx)); m.put("sort", r.sort()); m.put("status", r.status()); m.put("remark", r.remark());
            out.add(m);
        }
        return out;
    }

    public List<Map<String, Object>> listPositions(Integer status) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (PositionRow p : repo.allPositions()) {
            if (status != null && p.status() != status) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("positionCode", p.positionCode()); m.put("positionName", p.positionName());
            m.put("sort", p.sort()); m.put("status", p.status()); m.put("remark", p.remark());
            out.add(m);
        }
        return out;
    }

    /** 从本人部门开始沿祖先查找启用态负责人；本人是负责人时跳过自身，避免派单给自己。 */
    public Map<String, Object> resolveDeptLeader(String rawUsername) {
        String username = rawUsername == null ? "" : rawUsername.trim();
        EmployeeRow e = repo.findEmployee(username);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("username", username);
        out.put("resolved", false);
        out.put("leaderUser", null);
        out.put("leaderDisplayName", null);
        out.put("resolvedFromDeptCode", null);
        out.put("resolvedFromDeptName", null);
        if (e == null) return out;
        Map<String, DeptRow> depts = new HashMap<>();
        for (DeptRow d : repo.allDepts()) depts.put(d.deptCode(), d);
        Map<String, EmployeeRow> employees = new HashMap<>();
        for (EmployeeRow x : repo.allEmployees()) employees.put(x.username(), x);
        DeptRow d = depts.get(e.deptCode());
        out.put("deptCode", e.deptCode());
        out.put("deptName", d == null ? null : d.deptName());
        Set<String> seen = new LinkedHashSet<>();
        while (d != null && seen.add(d.deptCode())) {
            String leader = d.leaderUser();
            if (leader != null && !leader.isBlank() && !leader.equals(username)) {
                EmployeeRow le = employees.get(leader);
                if (le != null && le.status() == 1) {
                    out.put("resolved", true); out.put("leaderUser", leader); out.put("leaderDisplayName", le.displayName());
                    out.put("resolvedFromDeptCode", d.deptCode()); out.put("resolvedFromDeptName", d.deptName());
                    return out;
                }
            }
            d = d.parentCode() == null || d.parentCode().isBlank() ? null : depts.get(d.parentCode());
        }
        return out;
    }

    public Map<String, Object> summary() {
        DirectoryContext ctx = context();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("deptCount", ctx.depts.size());
        m.put("activeDeptCount", ctx.depts.values().stream().filter(d -> d.status() == 1).count());
        m.put("positionCount", ctx.positions.size());
        m.put("roleCount", ctx.roles.size());
        m.put("employeeCount", ctx.employees.size());
        m.put("activeEmployeeCount", ctx.employees.values().stream().filter(e -> e.status() == 1).count());
        return m;
    }

    private Map<String, Object> userSummary(EmployeeRow e, DirectoryContext ctx) {
        DeptRow dept = ctx.depts.get(e.deptCode());
        PositionRow pos = e.positionCode() == null ? null : ctx.positions.get(e.positionCode());
        List<String> activeRoles = new ArrayList<>();
        for (String rc : ctx.userRoles.getOrDefault(e.username(), List.of())) {
            RoleRow role = ctx.roles.get(rc);
            if (role != null && role.status() == 1) activeRoles.add(rc);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("username", e.username()); m.put("employeeNo", e.employeeNo()); m.put("displayName", e.displayName());
        m.put("deptCode", e.deptCode()); m.put("deptName", dept == null ? null : dept.deptName());
        m.put("positionCode", e.positionCode()); m.put("positionName", pos == null ? null : pos.positionName());
        m.put("email", e.email()); m.put("mobile", e.mobile()); m.put("hireDate", e.hireDate());
        m.put("sort", e.sort()); m.put("status", e.status()); m.put("active", e.status() == 1); m.put("remark", e.remark()); m.put("roles", activeRoles);
        Map<String, Object> scope = effectiveScope(e, ctx);
        m.put("dataScope", scope.get("dataScope")); m.put("visibleDeptCodes", scope.get("visibleDeptCodes")); m.put("allData", scope.get("all"));
        return m;
    }

    private Map<String, Object> effectiveScope(EmployeeRow e, DirectoryContext ctx) {
        List<String> scopes = new ArrayList<>();
        LinkedHashSet<String> deptCodes = new LinkedHashSet<>();
        boolean all = false;
        for (String rc : ctx.userRoles.getOrDefault(e.username(), List.of())) {
            RoleRow role = ctx.roles.get(rc);
            if (role == null || role.status() != 1) continue;
            String scope = role.dataScope();
            scopes.add(scope);
            switch (scope) {
                case "ALL" -> all = true;
                case "DEPT_AND_CHILD" -> deptCodes.addAll(subCodesFrom(ctx, e.deptCode()));
                case "DEPT_ONLY" -> {
                    DeptRow d = ctx.depts.get(e.deptCode());
                    if (d != null && d.status() == 1) deptCodes.add(d.deptCode());
                }
                case "CUSTOM_DEPT" -> {
                    for (String dc : ctx.roleDepts.getOrDefault(rc, List.of())) {
                        DeptRow d = ctx.depts.get(dc);
                        if (d != null && d.status() == 1) deptCodes.add(dc);
                    }
                }
                default -> { }
            }
        }
        String primary = "SELF";
        if (all) primary = "ALL";
        else if (scopes.contains("DEPT_AND_CHILD")) primary = "DEPT_AND_CHILD";
        else if (scopes.contains("CUSTOM_DEPT")) primary = "CUSTOM_DEPT";
        else if (scopes.contains("DEPT_ONLY")) primary = "DEPT_ONLY";
        if (all) {
            deptCodes.clear();
            for (DeptRow d : ctx.depts.values()) if (d.status() == 1) deptCodes.add(d.deptCode());
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("dataScope", primary); m.put("dataScopes", scopes); m.put("visibleDeptCodes", new ArrayList<>(deptCodes));
        m.put("all", all); m.put("selfUser", e.username());
        return m;
    }

    private List<String> subCodesFrom(DirectoryContext ctx, String root) {
        if (root == null || !ctx.depts.containsKey(root)) return List.of();
        Map<String, List<String>> children = ctx.children;
        LinkedHashSet<String> out = new LinkedHashSet<>();
        ArrayDeque<String> q = new ArrayDeque<>();
        q.add(root);
        while (!q.isEmpty()) {
            String cur = q.poll();
            DeptRow d = ctx.depts.get(cur);
            if (d == null || d.status() != 1 || !out.add(cur)) continue;
            q.addAll(children.getOrDefault(cur, List.of()));
        }
        return new ArrayList<>(out);
    }

    private List<String> deptPath(String deptCode, DirectoryContext ctx) {
        List<String> path = new ArrayList<>();
        DeptRow d = ctx.depts.get(deptCode);
        Set<String> guard = new LinkedHashSet<>();
        while (d != null && guard.add(d.deptCode())) {
            path.add(0, d.deptCode()); d = d.parentCode() == null ? null : ctx.depts.get(d.parentCode());
        }
        return path;
    }

    private DirectoryContext context() {
        DirectoryContext ctx = new DirectoryContext();
        for (DeptRow d : repo.allDepts()) ctx.depts.put(d.deptCode(), d);
        for (PositionRow p : repo.allPositions()) ctx.positions.put(p.positionCode(), p);
        for (RoleRow r : repo.allRoles()) ctx.roles.put(r.roleCode(), r);
        for (EmployeeRow e : repo.allEmployees()) ctx.employees.put(e.username(), e);
        ctx.userRoles.putAll(repo.allUserRoles());
        ctx.roleDepts.putAll(repo.allRoleDeptCodes());
        for (DeptRow d : ctx.depts.values()) ctx.children.computeIfAbsent(d.parentCode(), k -> new ArrayList<>()).add(d.deptCode());
        return ctx;
    }

    private Map<String, Object> deptView(DeptRow d, Map<String, String> names) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("deptCode", d.deptCode()); m.put("deptName", d.deptName()); m.put("parentCode", d.parentCode());
        m.put("ancestors", d.ancestors()); m.put("leaderUser", d.leaderUser()); m.put("leaderName", d.leaderUser() == null ? null : names.get(d.leaderUser()));
        m.put("sort", d.sort()); m.put("status", d.status());
        return m;
    }

    private Map<String, String> employeeNames() {
        Map<String, String> out = new HashMap<>();
        for (EmployeeRow e : repo.allEmployees()) out.put(e.username(), e.displayName());
        return out;
    }

    private static boolean matchesKeyword(EmployeeRow e, String kw) {
        return contains(e.username(), kw) || contains(e.displayName(), kw) || contains(e.employeeNo(), kw)
                || contains(e.email(), kw) || contains(e.mobile(), kw);
    }

    private static boolean contains(String s, String kw) { return s != null && s.toLowerCase(Locale.ROOT).contains(kw); }

    private static List<String> usernamesByRole(String roleCode, DirectoryContext ctx) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : ctx.userRoles.entrySet()) if (e.getValue().contains(roleCode)) out.add(e.getKey());
        return out;
    }

    private static final class DirectoryContext {
        Map<String, DeptRow> depts = new LinkedHashMap<>();
        Map<String, PositionRow> positions = new LinkedHashMap<>();
        Map<String, RoleRow> roles = new LinkedHashMap<>();
        Map<String, EmployeeRow> employees = new LinkedHashMap<>();
        Map<String, List<String>> userRoles = new LinkedHashMap<>();
        Map<String, List<String>> roleDepts = new LinkedHashMap<>();
        Map<String, List<String>> children = new HashMap<>();
    }
}
