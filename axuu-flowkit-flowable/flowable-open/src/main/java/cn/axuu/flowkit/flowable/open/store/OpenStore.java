package cn.axuu.flowkit.flowable.open.store;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.Clob;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 基于引擎专属 {@link JdbcTemplate} 的开放接入持久化层（7 张 {@code open_*} 表，不依赖 MyBatis-Plus）。
 * <p>
 * 通过 {@link OpenDbSupport} 实现多数据源引擎库绑定、{@code schemaName} / {@code tablePrefix} 表名限定、
 * {@code jdbcBatchProcessing} 批处理控制与多数据库方言兼容（分页、自增主键回填、别名大小写归一化、CLOB 读取）。
 */
@Repository
public class OpenStore {
    private static final Map<String, String> LOWER_TO_CAMEL = Map.ofEntries(
            Map.entry("id", "id"),
            Map.entry("bindingkey", "bindingKey"),
            Map.entry("processkey", "processKey"),
            Map.entry("remark", "remark"),
            Map.entry("updatedat", "updatedAt"),
            Map.entry("applyno", "applyNo"),
            Map.entry("systemcode", "systemCode"),
            Map.entry("systemname", "systemName"),
            Map.entry("clients", "clients"),
            Map.entry("actions", "actions"),
            Map.entry("reason", "reason"),
            Map.entry("owner", "owner"),
            Map.entry("callbackurl", "callbackUrl"),
            Map.entry("env", "env"),
            Map.entry("tenantid", "tenantId"),
            Map.entry("orgmode", "orgMode"),
            Map.entry("status", "status"),
            Map.entry("processinstanceid", "processInstanceId"),
            Map.entry("definitionid", "definitionId"),
            Map.entry("grantid", "grantId"),
            Map.entry("callbackstatus", "callbackStatus"),
            Map.entry("callbackerror", "callbackError"),
            Map.entry("callbackretries", "callbackRetries"),
            Map.entry("decidedat", "decidedAt"),
            Map.entry("createdat", "createdAt"),
            Map.entry("plaincode", "plainCode"),
            Map.entry("grantstatus", "grantStatus"),
            Map.entry("expiresat", "expiresAt"),
            Map.entry("applyid", "applyId"),
            Map.entry("codeprefix", "codePrefix"),
            Map.entry("codehash", "codeHash"),
            Map.entry("client", "client"),
            Map.entry("operator", "operator"),
            Map.entry("action", "action"),
            Map.entry("businesskey", "businessKey"),
            Map.entry("ok", "ok"),
            Map.entry("errormsg", "errorMsg"),
            Map.entry("processname", "processName"),
            Map.entry("startuser", "startUser"),
            Map.entry("startdeptcode", "startDeptCode"),
            Map.entry("approved", "approved"),
            Map.entry("finishedat", "finishedAt"),
            Map.entry("parenttaskid", "parentTaskId"),
            Map.entry("parentname", "parentName"),
            Map.entry("subtaskid", "subTaskId"),
            Map.entry("signtype", "signType"),
            Map.entry("originalassignee", "originalAssignee"),
            Map.entry("assignee", "assignee"),
            Map.entry("creator", "creator")
    );

    private final OpenDbSupport db;
    private final JdbcTemplate jdbc;

    private final String tblApply;
    private final String tblGrant;
    private final String tblAudit;
    private final String tblIdem;
    private final String tblBiz;
    private final String tblSign;
    private final String tblCc;
    private final String applySelect;
    private final String bizSelect;

    public OpenStore(OpenDbSupport db) {
        this.db = db;
        this.jdbc = db.jdbc();
        this.tblApply = db.table("open_access_apply");
        this.tblGrant = db.table("open_app_grant");
        this.tblAudit = db.table("open_api_audit");
        this.tblIdem = db.table("open_idempotency");
        this.tblBiz = db.table("open_biz_instance");
        this.tblSign = db.table("open_sign_task");
        this.tblCc = db.table("open_cc_record");
        this.applySelect = """
                SELECT a.id, a.apply_no AS applyNo, a.system_code AS systemCode, a.system_name AS systemName,
                       a.clients, a.actions, a.reason, a.owner, a.callback_url AS callbackUrl, a.env, a.tenant_id AS tenantId,
                       a.org_mode AS orgMode, a.status,
                       a.process_instance_id AS processInstanceId, a.definition_id AS definitionId, a.grant_id AS grantId,
                       a.callback_status AS callbackStatus, a.callback_error AS callbackError,
                       a.callback_retries AS callbackRetries, a.decided_at AS decidedAt, a.created_at AS createdAt,
                       g.plain_code AS plainCode, g.status AS grantStatus, g.expires_at AS expiresAt
                FROM""" + " " + tblApply + " a LEFT JOIN " + tblGrant + " g ON a.grant_id = g.id";
        this.bizSelect = """
                SELECT id, grant_id AS grantId, system_code AS systemCode, env, tenant_id AS tenantId, process_instance_id AS processInstanceId,
                       process_key AS processKey, process_name AS processName, business_key AS businessKey,
                       start_user AS startUser, start_dept_code AS startDeptCode, callback_url AS callbackUrl, status, approved,
                       callback_status AS callbackStatus, callback_error AS callbackError,
                       callback_retries AS callbackRetries, finished_at AS finishedAt, created_at AS createdAt
                FROM""" + " " + tblBiz;
    }

    // ---- open_access_apply ----
    public long countPendingApply(String systemCode, String env) {
        Long c = jdbc.queryForObject("SELECT COUNT(*) FROM " + tblApply + " WHERE system_code = ? AND env = ? AND status = 'PENDING'",
                Long.class, systemCode, env);
        return c == null ? 0L : c;
    }

    public long insertApply(String applyNo, String systemCode, String systemName, String clients, String actions,
                            String reason, String owner, String callbackUrl, String env, String tenantId,
                            String orgMode, String defId) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO " + tblApply + " (apply_no, system_code, system_name, clients, actions, reason, owner, callback_url, env, tenant_id, org_mode, status, definition_id, callback_retries, created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,'PENDING',?,0,?)",
                    db.idKeyColumns());
            ps.setString(1, applyNo);
            ps.setString(2, systemCode);
            ps.setString(3, systemName);
            ps.setString(4, clients);
            ps.setString(5, actions);
            ps.setString(6, reason);
            ps.setString(7, owner);
            ps.setString(8, callbackUrl);
            ps.setString(9, env);
            ps.setString(10, tenantId);
            ps.setString(11, orgMode == null || orgMode.isBlank() ? "PUBLIC_OA" : orgMode);
            ps.setString(12, defId);
            ps.setTimestamp(13, Timestamp.valueOf(LocalDateTime.now()));
            return ps;
        }, kh);
        return extractGeneratedId(kh);
    }

    public void updateApplyPid(long id, String pid) {
        jdbc.update("UPDATE " + tblApply + " SET process_instance_id = ? WHERE id = ?", pid, id);
    }

    public Map<String, Object> findApplyByNo(String applyNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(applySelect + " WHERE a.apply_no = ?", applyNo);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public Map<String, Object> findApplyById(long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(applySelect + " WHERE a.id = ?", id);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public List<Map<String, Object>> listPendingApplies(int limit) {
        String sql = db.limitSql(applySelect + " WHERE a.status = 'PENDING' AND a.process_instance_id IS NOT NULL ORDER BY a.id ASC", limit);
        return jdbc.queryForList(sql).stream().map(OpenStore::norm).toList();
    }

    public List<Map<String, Object>> listRetryableApplies(int limit) {
        String sql = db.limitSql(applySelect + " WHERE a.status IN ('APPROVED','REJECTED') AND (a.callback_status IS NULL OR a.callback_status = 'FAIL') AND a.callback_retries < 5 ORDER BY a.id ASC", limit);
        return jdbc.queryForList(sql).stream().map(OpenStore::norm).toList();
    }

    public void settleApply(long id, String status, Long grantId, String callbackStatus) {
        jdbc.update("UPDATE " + tblApply + " SET status = ?, grant_id = ?, callback_status = ?, decided_at = ? WHERE id = ?",
                status, grantId, callbackStatus, Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public void updateApplyCallback(long id, String status, int retries, String error) {
        jdbc.update("UPDATE " + tblApply + " SET callback_status = ?, callback_retries = ?, callback_error = ? WHERE id = ?",
                status, retries, error, id);
    }

    public Map<String, Object> pageApplies(int page, int size, String status, String systemCode, String env, String tenantId) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (notBlank(status)) { where.append(" AND a.status = ?"); args.add(status.trim()); }
        if (notBlank(systemCode)) { where.append(" AND a.system_code LIKE ?"); args.add("%" + systemCode.trim() + "%"); }
        if (notBlank(env)) { where.append(" AND a.env = ?"); args.add(env.trim()); }
        if (notBlank(tenantId)) { where.append(" AND a.tenant_id = ?"); args.add(tenantId.trim()); }
        return paged(applySelect + where + " ORDER BY a.id DESC",
                "SELECT COUNT(*) FROM " + tblApply + " a" + where, args, page, size);
    }

    // ---- open_app_grant ----
    public long insertGrant(long applyId, String systemCode, String env, String tenantId, String orgMode,
                            String clients, String actions,
                            String callbackUrl, String prefix, String hash, String plain, LocalDateTime expiresAt) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO " + tblGrant + " (apply_id, system_code, env, tenant_id, org_mode, clients, actions, callback_url, code_prefix, code_hash, plain_code, status, expires_at, created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,1,?,?)",
                    db.idKeyColumns());
            ps.setLong(1, applyId);
            ps.setString(2, systemCode);
            ps.setString(3, env);
            ps.setString(4, tenantId);
            ps.setString(5, orgMode == null || orgMode.isBlank() ? "PUBLIC_OA" : orgMode);
            ps.setString(6, clients);
            ps.setString(7, actions);
            ps.setString(8, callbackUrl);
            ps.setString(9, prefix);
            ps.setString(10, hash);
            ps.setString(11, plain);
            ps.setTimestamp(12, Timestamp.valueOf(expiresAt));
            ps.setTimestamp(13, Timestamp.valueOf(LocalDateTime.now()));
            return ps;
        }, kh);
        return extractGeneratedId(kh);
    }

    public Map<String, Object> findGrantByPrefix(String prefix) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, apply_id AS applyId, system_code AS systemCode, env, tenant_id AS tenantId, org_mode AS orgMode, clients, actions, callback_url AS callbackUrl, code_prefix AS codePrefix, code_hash AS codeHash, plain_code AS plainCode, status, expires_at AS expiresAt FROM " + tblGrant + " WHERE code_prefix = ?",
                prefix);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public void clearGrantPlain(long grantId) {
        jdbc.update("UPDATE " + tblGrant + " SET plain_code = NULL WHERE id = ?", grantId);
    }

    public void revokeGrant(long grantId) {
        jdbc.update("UPDATE " + tblGrant + " SET status = 0, plain_code = NULL WHERE id = ?", grantId);
    }

    // ---- open_api_audit ----
    public void insertAudit(String systemCode, String client, String operator, String action, String businessKey, int ok, String errorMsg) {
        try {
            jdbc.update("INSERT INTO " + tblAudit + " (system_code, client, operator, action, business_key, ok, error_msg, created_at) VALUES (?,?,?,?,?,?,?,?)",
                    systemCode, client, operator, action == null ? "-" : action,
                    trunc(businessKey, 128), ok, trunc(errorMsg, 250), Timestamp.valueOf(LocalDateTime.now()));
        } catch (Exception ignored) {}
    }

    public Map<String, Object> pageAudits(int page, int size, String systemCode, String action) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (notBlank(systemCode)) { where.append(" AND system_code LIKE ?"); args.add("%" + systemCode.trim() + "%"); }
        if (notBlank(action)) { where.append(" AND action = ?"); args.add(action.trim()); }
        return paged("SELECT id, system_code AS systemCode, client, operator, action, business_key AS businessKey, ok, error_msg AS errorMsg, created_at AS createdAt FROM " + tblAudit + where + " ORDER BY id DESC",
                "SELECT COUNT(*) FROM " + tblAudit + where, args, page, size);
    }

    // ---- open_idempotency ----
    public String findIdem(long grantId, String idemKey) {
        List<String> rows = jdbc.queryForList("SELECT response_json FROM " + tblIdem + " WHERE grant_id = ? AND idem_key = ?",
                String.class, grantId, idemKey);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public void saveIdem(long grantId, String idemKey, String responseJson) {
        try {
            jdbc.update("INSERT INTO " + tblIdem + " (grant_id, idem_key, response_json, created_at) VALUES (?,?,?,?)",
                    grantId, trunc(idemKey, 64), responseJson, Timestamp.valueOf(LocalDateTime.now()));
        } catch (DuplicateKeyException ignored) {}
    }

    // ---- open_biz_instance ----
    public void insertBizInstance(long grantId, String systemCode, String env, String tenantId, String pid, String processKey,
                                  String processName, String businessKey, String startUser, String startDeptCode, String callbackUrl) {
        try {
            jdbc.update("INSERT INTO " + tblBiz + " (grant_id, system_code, env, tenant_id, process_instance_id, process_key, process_name, business_key, start_user, start_dept_code, callback_url, status, callback_status, callback_retries, created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,'RUNNING',?,0,?)",
                    grantId, systemCode, env, tenantId, pid, processKey, processName, businessKey, startUser, startDeptCode,
                    callbackUrl, notBlank(callbackUrl) ? null : "NONE", Timestamp.valueOf(LocalDateTime.now()));
        } catch (DuplicateKeyException ignored) {}
    }

    public boolean isCcRecipient(String pid, String username) {
        if (pid == null || username == null) return false;
        Long c = jdbc.queryForObject("SELECT COUNT(*) FROM " + tblCc + " WHERE process_instance_id = ? AND user_name = ?",
                Long.class, pid, username);
        return c != null && c > 0;
    }

    public List<Map<String, Object>> listBizBySystemEnv(String systemCode, String env, String status, String businessKey, int limit) {
        StringBuilder where = new StringBuilder(" WHERE system_code = ? AND env = ?");
        List<Object> args = new ArrayList<>();
        args.add(systemCode);
        args.add(env);
        if (notBlank(status)) { where.append(" AND status = ?"); args.add(status.trim()); }
        if (notBlank(businessKey)) { where.append(" AND business_key LIKE ?"); args.add("%" + businessKey.trim() + "%"); }
        String sql = db.limitSql(bizSelect + where + " ORDER BY id DESC", limit);
        return jdbc.queryForList(sql, args.toArray()).stream().map(OpenStore::norm).toList();
    }

    public Map<String, Object> findBizByPid(String pid) {
        List<Map<String, Object>> rows = jdbc.queryForList(bizSelect + " WHERE process_instance_id = ?", pid);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public Map<String, Object> findBizById(long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(bizSelect + " WHERE id = ?", id);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public List<Map<String, Object>> listBizBySystemAndBk(String systemCode, String env, String businessKey) {
        return jdbc.queryForList(bizSelect + " WHERE system_code = ? AND env = ? AND business_key = ? ORDER BY id DESC",
                systemCode, env, businessKey).stream().map(OpenStore::norm).toList();
    }

    public List<Map<String, Object>> listRunningBiz(int limit) {
        String sql = db.limitSql(bizSelect + " WHERE status = 'RUNNING' ORDER BY id ASC", limit);
        return jdbc.queryForList(sql).stream().map(OpenStore::norm).toList();
    }

    public List<Map<String, Object>> listRetryableBiz(int limit) {
        String sql = db.limitSql(bizSelect + " WHERE status = 'COMPLETED' AND (callback_status IS NULL OR callback_status = 'FAIL') AND callback_retries < 5 ORDER BY id ASC", limit);
        return jdbc.queryForList(sql).stream().map(OpenStore::norm).toList();
    }

    public void finishBiz(long id, String status, Integer approved, String callbackStatus) {
        jdbc.update("UPDATE " + tblBiz + " SET status = ?, approved = ?, callback_status = ?, finished_at = ? WHERE id = ?",
                status, approved, callbackStatus, Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public void updateBizCallback(long id, String status, int retries, String error) {
        jdbc.update("UPDATE " + tblBiz + " SET callback_status = ?, callback_retries = ?, callback_error = ? WHERE id = ?",
                status, retries, error, id);
    }

    public Map<String, Object> pageBizInstances(int page, int size, String systemCode, String env, String tenantId, String status, String businessKey) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (notBlank(systemCode)) { where.append(" AND system_code LIKE ?"); args.add("%" + systemCode.trim() + "%"); }
        if (notBlank(env)) { where.append(" AND env = ?"); args.add(env.trim()); }
        if (notBlank(tenantId)) { where.append(" AND tenant_id = ?"); args.add(tenantId.trim()); }
        if (notBlank(status)) { where.append(" AND status = ?"); args.add(status.trim()); }
        if (notBlank(businessKey)) { where.append(" AND business_key LIKE ?"); args.add("%" + businessKey.trim() + "%"); }
        return paged(bizSelect + where + " ORDER BY id DESC",
                "SELECT COUNT(*) FROM " + tblBiz + where, args, page, size);
    }

    // ---- open_sign_task ----
    public void insertSign(String pid, String parentTaskId, String parentName, String subTaskId,
                           String signType, String originalAssignee, String assignee, String reason, String creator) {
        jdbc.update("INSERT INTO " + tblSign + " (process_instance_id, parent_task_id, parent_name, sub_task_id, sign_type, original_assignee, assignee, status, reason, creator, created_at) VALUES (?,?,?,?,?,?,?,'WAIT',?,?,?)",
                pid, parentTaskId, parentName, subTaskId, signType, originalAssignee, assignee, reason, creator, Timestamp.valueOf(LocalDateTime.now()));
    }

    public List<Map<String, Object>> listSignsByParent(String parentTaskId) {
        return jdbc.queryForList("SELECT id, process_instance_id AS processInstanceId, parent_task_id AS parentTaskId, parent_name AS parentName, sub_task_id AS subTaskId, sign_type AS signType, original_assignee AS originalAssignee, assignee, status, reason, creator, created_at AS createdAt FROM " + tblSign + " WHERE parent_task_id = ? ORDER BY id ASC", parentTaskId)
                .stream().map(OpenStore::norm).toList();
    }

    public List<Map<String, Object>> listActiveSignsByParent(String parentTaskId) {
        return jdbc.queryForList("SELECT id, process_instance_id AS processInstanceId, parent_task_id AS parentTaskId, sign_type AS signType, original_assignee AS originalAssignee, assignee, sub_task_id AS subTaskId FROM " + tblSign + " WHERE parent_task_id = ? AND status = 'WAIT'", parentTaskId)
                .stream().map(OpenStore::norm).toList();
    }

    public Map<String, Object> findSignBySubTask(String subTaskId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, process_instance_id AS processInstanceId, parent_task_id AS parentTaskId, sign_type AS signType, original_assignee AS originalAssignee, assignee, status FROM " + tblSign + " WHERE sub_task_id = ?", subTaskId);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public boolean isAfterSignPending(String parentTaskId) {
        Long c = jdbc.queryForObject("SELECT COUNT(*) FROM " + tblSign + " WHERE parent_task_id = ? AND sign_type = 'after' AND status = 'WAIT'", Long.class, parentTaskId);
        return c != null && c > 0;
    }

    public Set<String> pendingSignParentIds() {
        return new HashSet<>(jdbc.queryForList("SELECT DISTINCT parent_task_id FROM " + tblSign + " WHERE status = 'WAIT'", String.class));
    }

    public void updateSignStatus(long id, String status) {
        jdbc.update("UPDATE " + tblSign + " SET status = ? WHERE id = ?", status, id);
    }

    // ---- open_cc_record ----
    public void insertCc(String systemCode, String env, String pid, String bk, String processName,
                         String userName, String fromUser, String reason) {
        jdbc.update("INSERT INTO " + tblCc + " (system_code, env, process_instance_id, business_key, process_name, user_name, from_user, reason, read_flag, created_at) VALUES (?,?,?,?,?,?,?,?,0,?)",
                systemCode, env, pid, bk, processName, userName, fromUser, trunc(reason, 500), Timestamp.valueOf(LocalDateTime.now()));
    }

    /** 批量写入抄送记录（受 {@code flowkit.open.database.jdbc-batch-processing} 控制）。 */
    public void insertCcBatch(String systemCode, String env, String pid, String bk, String processName,
                              Collection<String> userNames, String fromUser, String reason) {
        if (userNames == null || userNames.isEmpty()) return;
        String sql = "INSERT INTO " + tblCc + " (system_code, env, process_instance_id, business_key, process_name, user_name, from_user, reason, read_flag, created_at) VALUES (?,?,?,?,?,?,?,?,0,?)";
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        String r = trunc(reason, 500);
        List<Object[]> batch = new ArrayList<>(userNames.size());
        for (String u : userNames) {
            batch.add(new Object[]{systemCode, env, pid, bk, processName, u, fromUser, r, now});
        }
        executeBatchOrSequential(sql, batch);
    }

    private void executeBatchOrSequential(String sql, List<Object[]> batch) {
        if (db.isJdbcBatchProcessing() && batch.size() > 1) {
            jdbc.batchUpdate(sql, batch);
        } else {
            for (Object[] row : batch) {
                jdbc.update(sql, row);
            }
        }
    }

    // ---- helpers ----
    private Map<String, Object> paged(String dataSql, String countSql, List<Object> args, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.max(1, Math.min(200, size));
        Long total = jdbc.queryForObject(countSql, Long.class, args.toArray());
        String pageSql = db.pageSql(dataSql, (p - 1) * s, s);
        List<Map<String, Object>> records = jdbc.queryForList(pageSql, args.toArray())
                .stream().map(OpenStore::norm).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("records", records);
        out.put("total", total == null ? 0L : total);
        out.put("current", p);
        out.put("size", s);
        return out;
    }

    private static long extractGeneratedId(KeyHolder kh) {
        Number key = kh.getKey();
        if (key != null) return key.longValue();
        Map<String, Object> keys = kh.getKeys();
        if (keys != null) {
            for (Map.Entry<String, Object> e : keys.entrySet()) {
                if ("id".equalsIgnoreCase(e.getKey()) && e.getValue() instanceof Number n) {
                    return n.longValue();
                }
            }
        }
        throw new IllegalStateException("未能从数据库获取自增主键 id");
    }

    static Map<String, Object> norm(Map<String, Object> raw) {
        Map<String, Object> m = new LinkedHashMap<>();
        raw.forEach((k, v) -> {
            if ("fk_rn".equalsIgnoreCase(k)) return;
            String key = LOWER_TO_CAMEL.getOrDefault(k.toLowerCase(Locale.ROOT), k);
            if (v instanceof Timestamp ts) m.put(key, ts.toLocalDateTime().toString());
            else if (v instanceof LocalDateTime ldt) m.put(key, ldt.toString());
            else if (v instanceof Clob clob) m.put(key, readClob(clob));
            else m.put(key, v);
        });
        return m;
    }

    private static String readClob(Clob clob) {
        try {
            long len = clob.length();
            return len == 0 ? "" : clob.getSubString(1, (int) len);
        } catch (SQLException e) {
            throw new IllegalStateException("读取 CLOB 字段失败", e);
        }
    }

    static boolean notBlank(String s) { return s != null && !s.isBlank(); }
    public static String trunc(String s, int max) { return s == null ? null : (s.length() > max ? s.substring(0, max) : s); }
}
