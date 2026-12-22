package cn.axuu.flowkit.flowable.open.store;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Clob;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 引擎自治 5 张组织/人员/角色/数据权限表（{@code open_org_*}）的纯 {@link JdbcTemplate} 持久化仓库。
 */
@Repository
public class OpenOrgStore {
    private static final Map<String, String> CAMEL_KEYS = Map.ofEntries(
            Map.entry("id", "id"),
            Map.entry("tenant_id", "tenantId"), Map.entry("tenantid", "tenantId"),
            Map.entry("dept_code", "deptCode"), Map.entry("deptcode", "deptCode"),
            Map.entry("parent_code", "parentCode"), Map.entry("parentcode", "parentCode"),
            Map.entry("ancestors", "ancestors"),
            Map.entry("name", "name"),
            Map.entry("leader_user", "leaderUser"), Map.entry("leaderuser", "leaderUser"),
            Map.entry("sort", "sort"),
            Map.entry("status", "status"),
            Map.entry("ext_json", "extJson"), Map.entry("extjson", "extJson"),
            Map.entry("updated_at", "updatedAt"), Map.entry("updatedat", "updatedAt"),
            Map.entry("username", "username"),
            Map.entry("nickname", "nickname"),
            Map.entry("email", "email"),
            Map.entry("mobile", "mobile"),
            Map.entry("role_code", "roleCode"), Map.entry("rolecode", "roleCode"),
            Map.entry("data_scope", "dataScope"), Map.entry("datascope", "dataScope"),
            Map.entry("remark", "remark")
    );

    private final OpenDbSupport db;
    private final JdbcTemplate jdbc;
    private final String tblDept;
    private final String tblUser;
    private final String tblRole;
    private final String tblUserRole;
    private final String tblRoleDept;

    public OpenOrgStore(OpenDbSupport db) {
        this.db = db;
        this.jdbc = db.jdbc();
        this.tblDept = db.table("open_org_dept");
        this.tblUser = db.table("open_org_user");
        this.tblRole = db.table("open_org_role");
        this.tblUserRole = db.table("open_org_user_role");
        this.tblRoleDept = db.table("open_org_role_dept");
    }

    public static String normTenant(String tenantId) {
        return tenantId == null ? "" : tenantId.trim();
    }

    // ---- open_org_dept ----

    public List<Map<String, Object>> listDepts(String tenantId) {
        String t = normTenant(tenantId);
        return jdbc.queryForList(
                "SELECT id, tenant_id AS tenantId, dept_code AS deptCode, parent_code AS parentCode, ancestors, name, leader_user AS leaderUser, sort, status, ext_json AS extJson, updated_at AS updatedAt FROM "
                        + tblDept + " WHERE tenant_id = ? ORDER BY sort ASC, id ASC", t)
                .stream().map(OpenOrgStore::norm).toList();
    }

    public Map<String, Object> findDept(String tenantId, String deptCode) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, tenant_id AS tenantId, dept_code AS deptCode, parent_code AS parentCode, ancestors, name, leader_user AS leaderUser, sort, status, ext_json AS extJson, updated_at AS updatedAt FROM "
                        + tblDept + " WHERE tenant_id = ? AND dept_code = ?", normTenant(tenantId), deptCode);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public void upsertDept(String tenantId, String deptCode, String parentCode, String ancestors,
                           String name, String leaderUser, int sort, int status, String extJson) {
        String t = normTenant(tenantId);
        String p = parentCode == null ? "" : parentCode.trim();
        String anc = ancestors == null ? "" : ancestors.trim();
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        int n = jdbc.update(
                "UPDATE " + tblDept + " SET parent_code = ?, ancestors = ?, name = ?, leader_user = ?, sort = ?, status = ?, ext_json = ?, updated_at = ? WHERE tenant_id = ? AND dept_code = ?",
                p, anc, name, leaderUser, sort, status, extJson, now, t, deptCode);
        if (n == 0) {
            jdbc.update(
                    "INSERT INTO " + tblDept + " (tenant_id, dept_code, parent_code, ancestors, name, leader_user, sort, status, ext_json, updated_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    t, deptCode, p, anc, name, leaderUser, sort, status, extJson, now);
        }
    }

    public void updateDeptAncestors(String tenantId, String deptCode, String ancestors) {
        jdbc.update("UPDATE " + tblDept + " SET ancestors = ?, updated_at = ? WHERE tenant_id = ? AND dept_code = ?",
                ancestors == null ? "" : ancestors, Timestamp.valueOf(LocalDateTime.now()), normTenant(tenantId), deptCode);
    }

    public void deleteDept(String tenantId, String deptCode) {
        String t = normTenant(tenantId);
        jdbc.update("DELETE FROM " + tblRoleDept + " WHERE tenant_id = ? AND dept_code = ?", t, deptCode);
        jdbc.update("DELETE FROM " + tblDept + " WHERE tenant_id = ? AND dept_code = ?", t, deptCode);
    }

    public int disableMissingDepts(String tenantId, Set<String> keepCodes) {
        String t = normTenant(tenantId);
        List<Map<String, Object>> all = listDepts(t);
        int disabled = 0;
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        for (Map<String, Object> d : all) {
            String code = String.valueOf(d.get("deptCode"));
            int st = d.get("status") == null ? 1 : ((Number) d.get("status")).intValue();
            if (st == 1 && !keepCodes.contains(code)) {
                jdbc.update("UPDATE " + tblDept + " SET status = 0, updated_at = ? WHERE tenant_id = ? AND dept_code = ?", now, t, code);
                disabled++;
            }
        }
        return disabled;
    }

    // ---- open_org_user ----

    public List<Map<String, Object>> listUsers(String tenantId, String deptCode, Integer status, String keyword) {
        String t = normTenant(tenantId);
        StringBuilder sql = new StringBuilder(
                "SELECT id, tenant_id AS tenantId, username, nickname, dept_code AS deptCode, email, mobile, status, ext_json AS extJson, updated_at AS updatedAt FROM "
                        + tblUser + " WHERE tenant_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(t);
        if (deptCode != null && !deptCode.isBlank()) {
            sql.append(" AND dept_code = ?");
            args.add(deptCode.trim());
        }
        if (status != null) {
            sql.append(" AND status = ?");
            args.add(status);
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = "%" + keyword.trim() + "%";
            sql.append(" AND (username LIKE ? OR nickname LIKE ?)");
            args.add(kw);
            args.add(kw);
        }
        sql.append(" ORDER BY id ASC");
        return jdbc.queryForList(sql.toString(), args.toArray()).stream().map(OpenOrgStore::norm).toList();
    }

    public Map<String, Object> findUser(String tenantId, String username) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, tenant_id AS tenantId, username, nickname, dept_code AS deptCode, email, mobile, status, ext_json AS extJson, updated_at AS updatedAt FROM "
                        + tblUser + " WHERE tenant_id = ? AND username = ?", normTenant(tenantId), username);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public void upsertUser(String tenantId, String username, String nickname, String deptCode,
                           String email, String mobile, int status, String extJson) {
        String t = normTenant(tenantId);
        String d = deptCode == null ? "" : deptCode.trim();
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        int n = jdbc.update(
                "UPDATE " + tblUser + " SET nickname = ?, dept_code = ?, email = ?, mobile = ?, status = ?, ext_json = ?, updated_at = ? WHERE tenant_id = ? AND username = ?",
                nickname, d, email, mobile, status, extJson, now, t, username);
        if (n == 0) {
            jdbc.update(
                    "INSERT INTO " + tblUser + " (tenant_id, username, nickname, dept_code, email, mobile, status, ext_json, updated_at) VALUES (?,?,?,?,?,?,?,?,?)",
                    t, username, nickname, d, email, mobile, status, extJson, now);
        }
    }

    public void deleteUser(String tenantId, String username) {
        String t = normTenant(tenantId);
        jdbc.update("DELETE FROM " + tblUserRole + " WHERE tenant_id = ? AND username = ?", t, username);
        jdbc.update("DELETE FROM " + tblUser + " WHERE tenant_id = ? AND username = ?", t, username);
    }

    public List<String> disableMissingUsers(String tenantId, Set<String> keepUsernames) {
        String t = normTenant(tenantId);
        List<Map<String, Object>> active = listUsers(t, null, 1, null);
        List<String> disabled = new ArrayList<>();
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        for (Map<String, Object> u : active) {
            String un = String.valueOf(u.get("username"));
            if (!keepUsernames.contains(un)) {
                jdbc.update("UPDATE " + tblUser + " SET status = 0, updated_at = ? WHERE tenant_id = ? AND username = ?", now, t, un);
                disabled.add(un);
            }
        }
        return disabled;
    }

    // ---- open_org_role ----

    public List<Map<String, Object>> listRoles(String tenantId) {
        String t = normTenant(tenantId);
        return jdbc.queryForList(
                "SELECT id, tenant_id AS tenantId, role_code AS roleCode, name, data_scope AS dataScope, status, remark, updated_at AS updatedAt FROM "
                        + tblRole + " WHERE tenant_id = ? ORDER BY id ASC", t)
                .stream().map(OpenOrgStore::norm).toList();
    }

    public Map<String, Object> findRole(String tenantId, String roleCode) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, tenant_id AS tenantId, role_code AS roleCode, name, data_scope AS dataScope, status, remark, updated_at AS updatedAt FROM "
                        + tblRole + " WHERE tenant_id = ? AND role_code = ?", normTenant(tenantId), roleCode);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public void upsertRole(String tenantId, String roleCode, String name, String dataScope, int status, String remark) {
        String t = normTenant(tenantId);
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        int n = jdbc.update(
                "UPDATE " + tblRole + " SET name = ?, data_scope = ?, status = ?, remark = ?, updated_at = ? WHERE tenant_id = ? AND role_code = ?",
                name, dataScope, status, remark, now, t, roleCode);
        if (n == 0) {
            jdbc.update(
                    "INSERT INTO " + tblRole + " (tenant_id, role_code, name, data_scope, status, remark, updated_at) VALUES (?,?,?,?,?,?,?)",
                    t, roleCode, name, dataScope, status, remark, now);
        }
    }

    public void deleteRole(String tenantId, String roleCode) {
        String t = normTenant(tenantId);
        jdbc.update("DELETE FROM " + tblUserRole + " WHERE tenant_id = ? AND role_code = ?", t, roleCode);
        jdbc.update("DELETE FROM " + tblRoleDept + " WHERE tenant_id = ? AND role_code = ?", t, roleCode);
        jdbc.update("DELETE FROM " + tblRole + " WHERE tenant_id = ? AND role_code = ?", t, roleCode);
    }

    public int disableMissingRoles(String tenantId, Set<String> keepCodes) {
        String t = normTenant(tenantId);
        int disabled = 0;
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        for (Map<String, Object> r : listRoles(t)) {
            String code = String.valueOf(r.get("roleCode"));
            int st = r.get("status") == null ? 1 : ((Number) r.get("status")).intValue();
            if (st == 1 && !keepCodes.contains(code)) {
                jdbc.update("UPDATE " + tblRole + " SET status = 0, updated_at = ? WHERE tenant_id = ? AND role_code = ?", now, t, code);
                disabled++;
            }
        }
        return disabled;
    }

    // ---- open_org_user_role & open_org_role_dept ----

    public List<String> listRoleCodesByUser(String tenantId, String username) {
        return jdbc.queryForList(
                "SELECT role_code FROM " + tblUserRole + " WHERE tenant_id = ? AND username = ? ORDER BY id ASC",
                String.class, normTenant(tenantId), username);
    }

    public List<Map<String, Object>> listEnabledRolesByUser(String tenantId, String username) {
        String t = normTenant(tenantId);
        return jdbc.queryForList(
                "SELECT r.role_code AS roleCode, r.name, r.data_scope AS dataScope FROM "
                        + tblUserRole + " ur INNER JOIN " + tblRole
                        + " r ON ur.tenant_id = r.tenant_id AND ur.role_code = r.role_code "
                        + "WHERE ur.tenant_id = ? AND ur.username = ? AND r.status = 1",
                t, username).stream().map(OpenOrgStore::norm).toList();
    }

    public List<String> listUsersByRole(String tenantId, String roleCode) {
        return jdbc.queryForList(
                "SELECT username FROM " + tblUserRole + " WHERE tenant_id = ? AND role_code = ? ORDER BY id ASC",
                String.class, normTenant(tenantId), roleCode);
    }

    public void replaceUserRoles(String tenantId, String username, Collection<String> roleCodes) {
        String t = normTenant(tenantId);
        jdbc.update("DELETE FROM " + tblUserRole + " WHERE tenant_id = ? AND username = ?", t, username);
        if (roleCodes == null || roleCodes.isEmpty()) return;
        String sql = "INSERT INTO " + tblUserRole + " (tenant_id, username, role_code) VALUES (?,?,?)";
        List<Object[]> batch = new ArrayList<>();
        for (String rc : roleCodes) {
            if (rc != null && !rc.isBlank()) batch.add(new Object[]{t, username, rc.trim()});
        }
        execBatch(sql, batch);
    }

    public void replaceRoleUsers(String tenantId, String roleCode, Collection<String> usernames) {
        String t = normTenant(tenantId);
        jdbc.update("DELETE FROM " + tblUserRole + " WHERE tenant_id = ? AND role_code = ?", t, roleCode);
        if (usernames == null || usernames.isEmpty()) return;
        String sql = "INSERT INTO " + tblUserRole + " (tenant_id, username, role_code) VALUES (?,?,?)";
        List<Object[]> batch = new ArrayList<>();
        for (String u : usernames) {
            if (u != null && !u.isBlank()) batch.add(new Object[]{t, u.trim(), roleCode});
        }
        execBatch(sql, batch);
    }

    public List<String> listCustomDeptsByRole(String tenantId, String roleCode) {
        return jdbc.queryForList(
                "SELECT dept_code FROM " + tblRoleDept + " WHERE tenant_id = ? AND role_code = ? ORDER BY id ASC",
                String.class, normTenant(tenantId), roleCode);
    }

    public void replaceRoleDepts(String tenantId, String roleCode, Collection<String> deptCodes) {
        String t = normTenant(tenantId);
        jdbc.update("DELETE FROM " + tblRoleDept + " WHERE tenant_id = ? AND role_code = ?", t, roleCode);
        if (deptCodes == null || deptCodes.isEmpty()) return;
        String sql = "INSERT INTO " + tblRoleDept + " (tenant_id, role_code, dept_code) VALUES (?,?,?)";
        List<Object[]> batch = new ArrayList<>();
        for (String dc : deptCodes) {
            if (dc != null && !dc.isBlank()) batch.add(new Object[]{t, roleCode, dc.trim()});
        }
        execBatch(sql, batch);
    }

    private void execBatch(String sql, List<Object[]> batch) {
        if (batch.isEmpty()) return;
        if (db.isJdbcBatchProcessing() && batch.size() > 1) {
            jdbc.batchUpdate(sql, batch);
        } else {
            for (Object[] row : batch) jdbc.update(sql, row);
        }
    }

    private static Map<String, Object> norm(Map<String, Object> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : raw.entrySet()) {
            String key = CAMEL_KEYS.getOrDefault(e.getKey().toLowerCase(Locale.ROOT), e.getKey());
            Object v = e.getValue();
            if (v instanceof Timestamp ts) v = ts.toLocalDateTime().toString();
            else if (v instanceof LocalDateTime ldt) v = ldt.toString();
            else if (v instanceof Clob clob) v = readClob(clob);
            out.put(key, v);
        }
        return out;
    }

    private static String readClob(Clob clob) {
        try {
            long len = clob.length();
            return len == 0 ? "" : clob.getSubString(1, (int) Math.min(len, Integer.MAX_VALUE));
        } catch (Exception e) {
            return null;
        }
    }
}
