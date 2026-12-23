package cn.axuu.flowkit.oa.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** OA 数据访问层：表很少，使用 JdbcTemplate 保持 H2/MySQL 双存储可切换。 */
@Repository
public class OaOrgRepository {
    private final JdbcTemplate jdbc;

    public OaOrgRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record DeptRow(long id, String deptCode, String deptName, String parentCode, String ancestors,
                          String leaderUser, int sort, int status) {}

    public record PositionRow(long id, String positionCode, String positionName, int sort, int status, String remark) {}

    public record RoleRow(long id, String roleCode, String roleName, String dataScope, int sort, int status, String remark) {}

    public record EmployeeRow(long id, String username, String employeeNo, String displayName, String deptCode,
                              String positionCode, String email, String mobile, LocalDate hireDate, int sort,
                              int status, String remark) {}

    // ================= 部门 =================

    public List<DeptRow> allDepts() {
        return jdbc.query("SELECT id, dept_code, dept_name, parent_code, ancestors, leader_username, sort, status "
                        + "FROM oa_dept ORDER BY sort ASC, id ASC",
                (rs, i) -> new DeptRow(rs.getLong("id"), rs.getString("dept_code"), rs.getString("dept_name"),
                        rs.getString("parent_code"), rs.getString("ancestors"), rs.getString("leader_username"),
                        rs.getInt("sort"), rs.getInt("status")));
    }

    public DeptRow findDept(String deptCode) {
        return jdbc.query("SELECT id, dept_code, dept_name, parent_code, ancestors, leader_username, sort, status "
                        + "FROM oa_dept WHERE dept_code = ?", (rs, i) -> new DeptRow(rs.getLong("id"),
                        rs.getString("dept_code"), rs.getString("dept_name"), rs.getString("parent_code"),
                        rs.getString("ancestors"), rs.getString("leader_username"), rs.getInt("sort"), rs.getInt("status")),
                deptCode).stream().findFirst().orElse(null);
    }

    public void upsertDept(DeptRow d) {
        int n = jdbc.update("UPDATE oa_dept SET dept_name=?, parent_code=?, ancestors=?, leader_username=?, sort=?, status=?, updated_at=CURRENT_TIMESTAMP WHERE dept_code=?",
                d.deptName(), d.parentCode(), d.ancestors(), d.leaderUser(), d.sort(), d.status(), d.deptCode());
        if (n == 0) {
            jdbc.update("INSERT INTO oa_dept (dept_code, dept_name, parent_code, ancestors, leader_username, sort, status) VALUES (?,?,?,?,?,?,?)",
                    d.deptCode(), d.deptName(), d.parentCode(), d.ancestors(), d.leaderUser(), d.sort(), d.status());
        }
    }

    public void updateDeptAncestors(String deptCode, String ancestors) {
        jdbc.update("UPDATE oa_dept SET ancestors=?, updated_at=CURRENT_TIMESTAMP WHERE dept_code=?", ancestors, deptCode);
    }

    public void deleteDept(String deptCode) {
        jdbc.update("DELETE FROM oa_dept WHERE dept_code=?", deptCode);
    }

    // ================= 岗位 =================

    public List<PositionRow> allPositions() {
        return jdbc.query("SELECT id, position_code, position_name, sort, status, remark FROM oa_position ORDER BY sort ASC, id ASC",
                (rs, i) -> new PositionRow(rs.getLong("id"), rs.getString("position_code"), rs.getString("position_name"),
                        rs.getInt("sort"), rs.getInt("status"), rs.getString("remark")));
    }

    public PositionRow findPosition(String positionCode) {
        if (positionCode == null || positionCode.isBlank()) return null;
        return jdbc.query("SELECT id, position_code, position_name, sort, status, remark FROM oa_position WHERE position_code=?",
                (rs, i) -> new PositionRow(rs.getLong("id"), rs.getString("position_code"), rs.getString("position_name"),
                        rs.getInt("sort"), rs.getInt("status"), rs.getString("remark")), positionCode)
                .stream().findFirst().orElse(null);
    }

    public void upsertPosition(PositionRow p) {
        int n = jdbc.update("UPDATE oa_position SET position_name=?, sort=?, status=?, remark=?, updated_at=CURRENT_TIMESTAMP WHERE position_code=?",
                p.positionName(), p.sort(), p.status(), p.remark(), p.positionCode());
        if (n == 0) jdbc.update("INSERT INTO oa_position (position_code, position_name, sort, status, remark) VALUES (?,?,?,?,?)",
                p.positionCode(), p.positionName(), p.sort(), p.status(), p.remark());
    }

    public void deletePosition(String positionCode) {
        jdbc.update("DELETE FROM oa_position WHERE position_code=?", positionCode);
    }

    // ================= 角色与数据范围 =================

    public List<RoleRow> allRoles() {
        return jdbc.query("SELECT id, role_code, role_name, data_scope, sort, status, remark FROM oa_role ORDER BY sort ASC, id ASC",
                (rs, i) -> new RoleRow(rs.getLong("id"), rs.getString("role_code"), rs.getString("role_name"),
                        rs.getString("data_scope"), rs.getInt("sort"), rs.getInt("status"), rs.getString("remark")));
    }

    public RoleRow findRole(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) return null;
        return jdbc.query("SELECT id, role_code, role_name, data_scope, sort, status, remark FROM oa_role WHERE role_code=?",
                (rs, i) -> new RoleRow(rs.getLong("id"), rs.getString("role_code"), rs.getString("role_name"),
                        rs.getString("data_scope"), rs.getInt("sort"), rs.getInt("status"), rs.getString("remark")), roleCode)
                .stream().findFirst().orElse(null);
    }

    public void upsertRole(RoleRow r) {
        int n = jdbc.update("UPDATE oa_role SET role_name=?, data_scope=?, sort=?, status=?, remark=?, updated_at=CURRENT_TIMESTAMP WHERE role_code=?",
                r.roleName(), r.dataScope(), r.sort(), r.status(), r.remark(), r.roleCode());
        if (n == 0) jdbc.update("INSERT INTO oa_role (role_code, role_name, data_scope, sort, status, remark) VALUES (?,?,?,?,?,?)",
                r.roleCode(), r.roleName(), r.dataScope(), r.sort(), r.status(), r.remark());
    }

    public void deleteRole(String roleCode) {
        jdbc.update("DELETE FROM oa_role_dept WHERE role_code=?", roleCode);
        jdbc.update("DELETE FROM oa_role WHERE role_code=?", roleCode);
    }

    public List<String> roleDeptCodes(String roleCode) {
        return jdbc.queryForList("SELECT dept_code FROM oa_role_dept WHERE role_code=? ORDER BY dept_code", String.class, roleCode);
    }

    public Map<String, List<String>> allRoleDeptCodes() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        jdbc.query("SELECT role_code, dept_code FROM oa_role_dept ORDER BY role_code, dept_code",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2)})
                .forEach(row -> out.computeIfAbsent(row[0], k -> new ArrayList<>()).add(row[1]));
        return out;
    }

    public void replaceRoleDepts(String roleCode, List<String> deptCodes) {
        jdbc.update("DELETE FROM oa_role_dept WHERE role_code=?", roleCode);
        if (deptCodes == null) return;
        for (String dc : new LinkedHashSet<>(deptCodes)) jdbc.update("INSERT INTO oa_role_dept (role_code, dept_code) VALUES (?,?)", roleCode, dc);
    }

    public void deleteRoleDeptByDept(String deptCode) {
        jdbc.update("DELETE FROM oa_role_dept WHERE dept_code=?", deptCode);
    }

    // ================= 人员 =================

    public List<EmployeeRow> allEmployees() {
        return jdbc.query("SELECT id, username, employee_no, display_name, dept_code, position_code, email, mobile, hire_date, sort, status, remark "
                        + "FROM oa_employee ORDER BY sort ASC, id ASC",
                (rs, i) -> new EmployeeRow(rs.getLong("id"), rs.getString("username"), rs.getString("employee_no"),
                        rs.getString("display_name"), rs.getString("dept_code"), rs.getString("position_code"),
                        rs.getString("email"), rs.getString("mobile"),
                        rs.getDate("hire_date") == null ? null : rs.getDate("hire_date").toLocalDate(),
                        rs.getInt("sort"), rs.getInt("status"), rs.getString("remark")));
    }

    public EmployeeRow findEmployee(String username) {
        if (username == null || username.isBlank()) return null;
        return jdbc.query("SELECT id, username, employee_no, display_name, dept_code, position_code, email, mobile, hire_date, sort, status, remark "
                        + "FROM oa_employee WHERE username=?",
                (rs, i) -> new EmployeeRow(rs.getLong("id"), rs.getString("username"), rs.getString("employee_no"),
                        rs.getString("display_name"), rs.getString("dept_code"), rs.getString("position_code"),
                        rs.getString("email"), rs.getString("mobile"),
                        rs.getDate("hire_date") == null ? null : rs.getDate("hire_date").toLocalDate(),
                        rs.getInt("sort"), rs.getInt("status"), rs.getString("remark")), username)
                .stream().findFirst().orElse(null);
    }

    public void upsertEmployee(EmployeeRow e) {
        Date hire = e.hireDate() == null ? null : Date.valueOf(e.hireDate());
        int n = jdbc.update("UPDATE oa_employee SET employee_no=?, display_name=?, dept_code=?, position_code=?, email=?, mobile=?, hire_date=?, sort=?, status=?, remark=?, updated_at=CURRENT_TIMESTAMP WHERE username=?",
                e.employeeNo(), e.displayName(), e.deptCode(), e.positionCode(), e.email(), e.mobile(), hire, e.sort(), e.status(), e.remark(), e.username());
        if (n == 0) jdbc.update("INSERT INTO oa_employee (username, employee_no, display_name, dept_code, position_code, email, mobile, hire_date, sort, status, remark) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                e.username(), e.employeeNo(), e.displayName(), e.deptCode(), e.positionCode(), e.email(), e.mobile(), hire, e.sort(), e.status(), e.remark());
    }

    public void deleteEmployee(String username) {
        jdbc.update("DELETE FROM oa_user_role WHERE username=?", username);
        jdbc.update("DELETE FROM oa_employee WHERE username=?", username);
    }

    public List<String> userRoles(String username) {
        return jdbc.queryForList("SELECT role_code FROM oa_user_role WHERE username=? ORDER BY role_code", String.class, username);
    }

    public Map<String, List<String>> allUserRoles() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        jdbc.query("SELECT username, role_code FROM oa_user_role ORDER BY username, role_code",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2)})
                .forEach(row -> out.computeIfAbsent(row[0], k -> new ArrayList<>()).add(row[1]));
        return out;
    }

    public void replaceUserRoles(String username, List<String> roleCodes) {
        jdbc.update("DELETE FROM oa_user_role WHERE username=?", username);
        if (roleCodes == null) return;
        for (String rc : new LinkedHashSet<>(roleCodes)) jdbc.update("INSERT INTO oa_user_role (username, role_code) VALUES (?,?)", username, rc);
    }

    public long count(String table) {
        return switch (table) {
            case "oa_dept", "oa_position", "oa_role", "oa_employee" ->
                    jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
            default -> throw new IllegalArgumentException("unsupported table: " + table);
        };
    }
}
