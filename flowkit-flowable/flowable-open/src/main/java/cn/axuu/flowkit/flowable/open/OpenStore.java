package cn.axuu.flowkit.flowable.open;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/** 基于 JdbcTemplate 的开放接入持久化层（9 张 open_* 表，不依赖 MyBatis-Plus）。 */
@Repository
public class OpenStore {
    private final JdbcTemplate jdbc;

    public OpenStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    // ---- open_flow_binding ----
    public Map<String, Object> findBinding(String key) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, binding_key AS bindingKey, process_key AS processKey, remark, updated_at AS updatedAt FROM open_flow_binding WHERE binding_key = ?", key);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public void upsertBinding(String key, String processKey, String remark) {
        int n = jdbc.update("UPDATE open_flow_binding SET process_key = ?, remark = ? WHERE binding_key = ?", processKey, remark, key);
        if (n == 0) {
            jdbc.update("INSERT INTO open_flow_binding (binding_key, process_key, remark) VALUES (?, ?, ?)", key, processKey, remark);
        }
    }

    // ---- open_access_apply ----
    public long countPendingApply(String systemCode, String env) {
        Long c = jdbc.queryForObject("SELECT COUNT(*) FROM open_access_apply WHERE system_code = ? AND env = ? AND status = 'PENDING'",
                Long.class, systemCode, env);
        return c == null ? 0L : c;
    }

    public long insertApply(String applyNo, String systemCode, String systemName, String clients, String actions,
                            String reason, String owner, String callbackUrl, String env, String tenantId, String defId) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO open_access_apply (apply_no, system_code, system_name, clients, actions, reason, owner, callback_url, env, tenant_id, status, definition_id, callback_retries, created_at) VALUES (?,?,?,?,?,?,?,?,?,?,'PENDING',?,0,?)",
                    Statement.RETURN_GENERATED_KEYS);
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
            ps.setString(11, defId);
            ps.setTimestamp(12, Timestamp.valueOf(LocalDateTime.now()));
            return ps;
        }, kh);
        return kh.getKey().longValue();
    }

    public void updateApplyPid(long id, String pid) {
        jdbc.update("UPDATE open_access_apply SET process_instance_id = ? WHERE id = ?", pid, id);
    }

    public Map<String, Object> findApplyByNo(String applyNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(APPLY_SELECT + " WHERE a.apply_no = ?", applyNo);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public Map<String, Object> findApplyById(long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(APPLY_SELECT + " WHERE a.id = ?", id);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public List<Map<String, Object>> listPendingApplies(int limit) {
        return jdbc.queryForList(APPLY_SELECT + " WHERE a.status = 'PENDING' AND a.process_instance_id IS NOT NULL ORDER BY a.id ASC LIMIT ?", limit)
                .stream().map(OpenStore::norm).toList();
    }

    public List<Map<String, Object>> listRetryableApplies(int limit) {
        return jdbc.queryForList(APPLY_SELECT + " WHERE a.status IN ('APPROVED','REJECTED') AND (a.callback_status IS NULL OR a.callback_status = 'FAIL') AND a.callback_retries < 5 ORDER BY a.id ASC LIMIT ?", limit)
                .stream().map(OpenStore::norm).toList();
    }

    public void settleApply(long id, String status, Long grantId, String callbackStatus) {
        jdbc.update("UPDATE open_access_apply SET status = ?, grant_id = ?, callback_status = ?, decided_at = ? WHERE id = ?",
                status, grantId, callbackStatus, Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public void updateApplyCallback(long id, String status, int retries, String error) {
        jdbc.update("UPDATE open_access_apply SET callback_status = ?, callback_retries = ?, callback_error = ? WHERE id = ?",
                status, retries, error, id);
    }

    public Map<String, Object> pageApplies(int page, int size, String status, String systemCode, String env, String tenantId) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (notBlank(status)) { where.append(" AND a.status = ?"); args.add(status.trim()); }
        if (notBlank(systemCode)) { where.append(" AND a.system_code LIKE ?"); args.add("%" + systemCode.trim() + "%"); }
        if (notBlank(env)) { where.append(" AND a.env = ?"); args.add(env.trim()); }
        if (notBlank(tenantId)) { where.append(" AND a.tenant_id = ?"); args.add(tenantId.trim()); }
        return paged(APPLY_SELECT + where + " ORDER BY a.id DESC",
                "SELECT COUNT(*) FROM open_access_apply a" + where, args, page, size);
    }

    private static final String APPLY_SELECT = """
            SELECT a.id, a.apply_no AS applyNo, a.system_code AS systemCode, a.system_name AS systemName,
                   a.clients, a.actions, a.reason, a.owner, a.callback_url AS callbackUrl, a.env, a.tenant_id AS tenantId, a.status,
                   a.process_instance_id AS processInstanceId, a.definition_id AS definitionId, a.grant_id AS grantId,
                   a.callback_status AS callbackStatus, a.callback_error AS callbackError,
                   a.callback_retries AS callbackRetries, a.decided_at AS decidedAt, a.created_at AS createdAt,
                   g.plain_code AS plainCode, g.status AS grantStatus, g.expires_at AS expiresAt
            FROM open_access_apply a LEFT JOIN open_app_grant g ON a.grant_id = g.id""";

    // ---- open_app_grant ----
    public long insertGrant(long applyId, String systemCode, String env, String tenantId, String clients, String actions,
                            String callbackUrl, String prefix, String hash, String plain, LocalDateTime expiresAt) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO open_app_grant (apply_id, system_code, env, tenant_id, clients, actions, callback_url, code_prefix, code_hash, plain_code, status, expires_at, created_at) VALUES (?,?,?,?,?,?,?,?,?,?,1,?,?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, applyId);
            ps.setString(2, systemCode);
            ps.setString(3, env);
            ps.setString(4, tenantId);
            ps.setString(5, clients);
            ps.setString(6, actions);
            ps.setString(7, callbackUrl);
            ps.setString(8, prefix);
            ps.setString(9, hash);
            ps.setString(10, plain);
            ps.setTimestamp(11, Timestamp.valueOf(expiresAt));
            ps.setTimestamp(12, Timestamp.valueOf(LocalDateTime.now()));
            return ps;
        }, kh);
        return kh.getKey().longValue();
    }

    public Map<String, Object> findGrantByPrefix(String prefix) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, apply_id AS applyId, system_code AS systemCode, env, tenant_id AS tenantId, clients, actions, callback_url AS callbackUrl, code_prefix AS codePrefix, code_hash AS codeHash, plain_code AS plainCode, status, expires_at AS expiresAt FROM open_app_grant WHERE code_prefix = ?",
                prefix);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public void clearGrantPlain(long grantId) {
        jdbc.update("UPDATE open_app_grant SET plain_code = NULL WHERE id = ?", grantId);
    }

    public void revokeGrant(long grantId) {
        jdbc.update("UPDATE open_app_grant SET status = 0, plain_code = NULL WHERE id = ?", grantId);
    }

    // ---- open_api_audit ----
    public void insertAudit(String systemCode, String client, String operator, String action, String businessKey, int ok, String errorMsg) {
        try {
            jdbc.update("INSERT INTO open_api_audit (system_code, client, operator, action, business_key, ok, error_msg, created_at) VALUES (?,?,?,?,?,?,?,?)",
                    systemCode, client, operator, action == null ? "-" : action,
                    trunc(businessKey, 128), ok, trunc(errorMsg, 250), Timestamp.valueOf(LocalDateTime.now()));
        } catch (Exception ignored) {}
    }

    public Map<String, Object> pageAudits(int page, int size, String systemCode, String action) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (notBlank(systemCode)) { where.append(" AND system_code LIKE ?"); args.add("%" + systemCode.trim() + "%"); }
        if (notBlank(action)) { where.append(" AND action = ?"); args.add(action.trim()); }
        return paged("SELECT id, system_code AS systemCode, client, operator, action, business_key AS businessKey, ok, error_msg AS errorMsg, created_at AS createdAt FROM open_api_audit" + where + " ORDER BY id DESC",
                "SELECT COUNT(*) FROM open_api_audit" + where, args, page, size);
    }

    // ---- open_idempotency ----
    public String findIdem(long grantId, String idemKey) {
        List<String> rows = jdbc.queryForList("SELECT response_json FROM open_idempotency WHERE grant_id = ? AND idem_key = ?",
                String.class, grantId, idemKey);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public void saveIdem(long grantId, String idemKey, String responseJson) {
        try {
            jdbc.update("INSERT INTO open_idempotency (grant_id, idem_key, response_json, created_at) VALUES (?,?,?,?)",
                    grantId, trunc(idemKey, 64), responseJson, Timestamp.valueOf(LocalDateTime.now()));
        } catch (DuplicateKeyException ignored) {}
    }

    // ---- open_biz_instance ----
    public void insertBizInstance(long grantId, String systemCode, String env, String tenantId, String pid, String processKey,
                                  String processName, String businessKey, String startUser, String callbackUrl) {
        try {
            jdbc.update("INSERT INTO open_biz_instance (grant_id, system_code, env, tenant_id, process_instance_id, process_key, process_name, business_key, start_user, callback_url, status, callback_status, callback_retries, created_at) VALUES (?,?,?,?,?,?,?,?,?,?,'RUNNING',?,0,?)",
                    grantId, systemCode, env, tenantId, pid, processKey, processName, businessKey, startUser,
                    callbackUrl, notBlank(callbackUrl) ? null : "NONE", Timestamp.valueOf(LocalDateTime.now()));
        } catch (DuplicateKeyException ignored) {}
    }

    public Map<String, Object> findBizByPid(String pid) {
        List<Map<String, Object>> rows = jdbc.queryForList(BIZ_SELECT + " WHERE process_instance_id = ?", pid);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public Map<String, Object> findBizById(long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(BIZ_SELECT + " WHERE id = ?", id);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public List<Map<String, Object>> listBizBySystemAndBk(String systemCode, String env, String businessKey) {
        return jdbc.queryForList(BIZ_SELECT + " WHERE system_code = ? AND env = ? AND business_key = ? ORDER BY id DESC",
                systemCode, env, businessKey).stream().map(OpenStore::norm).toList();
    }

    public List<Map<String, Object>> listRunningBiz(int limit) {
        return jdbc.queryForList(BIZ_SELECT + " WHERE status = 'RUNNING' ORDER BY id ASC LIMIT ?", limit)
                .stream().map(OpenStore::norm).toList();
    }

    public List<Map<String, Object>> listRetryableBiz(int limit) {
        return jdbc.queryForList(BIZ_SELECT + " WHERE status = 'COMPLETED' AND (callback_status IS NULL OR callback_status = 'FAIL') AND callback_retries < 5 ORDER BY id ASC LIMIT ?", limit)
                .stream().map(OpenStore::norm).toList();
    }

    public void finishBiz(long id, String status, Integer approved, String callbackStatus) {
        jdbc.update("UPDATE open_biz_instance SET status = ?, approved = ?, callback_status = ?, finished_at = ? WHERE id = ?",
                status, approved, callbackStatus, Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public void updateBizCallback(long id, String status, int retries, String error) {
        jdbc.update("UPDATE open_biz_instance SET callback_status = ?, callback_retries = ?, callback_error = ? WHERE id = ?",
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
        return paged(BIZ_SELECT + where + " ORDER BY id DESC",
                "SELECT COUNT(*) FROM open_biz_instance" + where, args, page, size);
    }

    private static final String BIZ_SELECT = """
            SELECT id, grant_id AS grantId, system_code AS systemCode, env, tenant_id AS tenantId, process_instance_id AS processInstanceId,
                   process_key AS processKey, process_name AS processName, business_key AS businessKey,
                   start_user AS startUser, callback_url AS callbackUrl, status, approved,
                   callback_status AS callbackStatus, callback_error AS callbackError,
                   callback_retries AS callbackRetries, finished_at AS finishedAt, created_at AS createdAt
            FROM open_biz_instance""";

    // ---- open_sign_task ----
    public void insertSign(String pid, String parentTaskId, String parentName, String subTaskId,
                           String signType, String originalAssignee, String assignee, String reason, String creator) {
        jdbc.update("INSERT INTO open_sign_task (process_instance_id, parent_task_id, parent_name, sub_task_id, sign_type, original_assignee, assignee, status, reason, creator, created_at) VALUES (?,?,?,?,?,?,?,'WAIT',?,?,?)",
                pid, parentTaskId, parentName, subTaskId, signType, originalAssignee, assignee, reason, creator, Timestamp.valueOf(LocalDateTime.now()));
    }

    public List<Map<String, Object>> listSignsByParent(String parentTaskId) {
        return jdbc.queryForList("SELECT id, process_instance_id AS processInstanceId, parent_task_id AS parentTaskId, parent_name AS parentName, sub_task_id AS subTaskId, sign_type AS signType, original_assignee AS originalAssignee, assignee, status, reason, creator, created_at AS createdAt FROM open_sign_task WHERE parent_task_id = ? ORDER BY id ASC", parentTaskId)
                .stream().map(OpenStore::norm).toList();
    }

    public List<Map<String, Object>> listActiveSignsByParent(String parentTaskId) {
        return jdbc.queryForList("SELECT id, process_instance_id AS processInstanceId, parent_task_id AS parentTaskId, sign_type AS signType, original_assignee AS originalAssignee, assignee, sub_task_id AS subTaskId FROM open_sign_task WHERE parent_task_id = ? AND status = 'WAIT'", parentTaskId)
                .stream().map(OpenStore::norm).toList();
    }

    public Map<String, Object> findSignBySubTask(String subTaskId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, process_instance_id AS processInstanceId, parent_task_id AS parentTaskId, sign_type AS signType, original_assignee AS originalAssignee, assignee, status FROM open_sign_task WHERE sub_task_id = ?", subTaskId);
        return rows.isEmpty() ? null : norm(rows.get(0));
    }

    public boolean isAfterSignPending(String parentTaskId) {
        Long c = jdbc.queryForObject("SELECT COUNT(*) FROM open_sign_task WHERE parent_task_id = ? AND sign_type = 'after' AND status = 'WAIT'", Long.class, parentTaskId);
        return c != null && c > 0;
    }

    public Set<String> pendingSignParentIds() {
        return new HashSet<>(jdbc.queryForList("SELECT DISTINCT parent_task_id FROM open_sign_task WHERE status = 'WAIT'", String.class));
    }

    public void updateSignStatus(long id, String status) {
        jdbc.update("UPDATE open_sign_task SET status = ? WHERE id = ?", status, id);
    }

    // ---- open_cc_record & open_notify_record ----
    public void insertCc(String systemCode, String env, String pid, String bk, String processName,
                         String userName, String fromUser, String reason) {
        jdbc.update("INSERT INTO open_cc_record (system_code, env, process_instance_id, business_key, process_name, user_name, from_user, reason, read_flag, created_at) VALUES (?,?,?,?,?,?,?,?,0,?)",
                systemCode, env, pid, bk, processName, userName, fromUser, trunc(reason, 500), Timestamp.valueOf(LocalDateTime.now()));
    }

    public void insertNotify(String systemCode, String env, String pid, String bk,
                             String userName, String type, String title, String content) {
        try {
            jdbc.update("INSERT INTO open_notify_record (system_code, env, process_instance_id, business_key, user_name, type, title, content, created_at) VALUES (?,?,?,?,?,?,?,?,?)",
                    systemCode, env, pid, bk, userName, type, trunc(title, 128), trunc(content, 512), Timestamp.valueOf(LocalDateTime.now()));
        } catch (Exception ignored) {}
    }

    // ---- helpers ----
    private Map<String, Object> paged(String dataSql, String countSql, List<Object> args, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.max(1, Math.min(200, size));
        Long total = jdbc.queryForObject(countSql, Long.class, args.toArray());
        List<Object> qArgs = new ArrayList<>(args);
        qArgs.add(s);
        qArgs.add((p - 1) * s);
        List<Map<String, Object>> records = jdbc.queryForList(dataSql + " LIMIT ? OFFSET ?", qArgs.toArray())
                .stream().map(OpenStore::norm).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("records", records);
        out.put("total", total == null ? 0L : total);
        out.put("current", p);
        out.put("size", s);
        return out;
    }

    static Map<String, Object> norm(Map<String, Object> raw) {
        Map<String, Object> m = new LinkedHashMap<>();
        raw.forEach((k, v) -> {
            if (v instanceof Timestamp ts) m.put(k, ts.toLocalDateTime().toString());
            else if (v instanceof LocalDateTime ldt) m.put(k, ldt.toString());
            else m.put(k, v);
        });
        return m;
    }

    static boolean notBlank(String s) { return s != null && !s.isBlank(); }
    static String trunc(String s, int max) { return s == null ? null : (s.length() > max ? s.substring(0, max) : s); }
}
