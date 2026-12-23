package cn.axuu.flowkit.flowable.open.service;

import cn.axuu.flowkit.flowable.common.BizException;
import cn.axuu.flowkit.flowable.open.config.OpenIdentityProperties;
import cn.axuu.flowkit.flowable.open.dto.OpenOrgRequests;
import cn.axuu.flowkit.flowable.open.engine.OpenEngineAdapter;
import cn.axuu.flowkit.flowable.open.store.OpenOrgStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 引擎自治组织/人员/角色/数据权限服务（零依赖 admin）：
 * <ul>
 *   <li>管理部门树（自动维护 {@code ancestors} 与成环检测）、人员、角色及 5 级数据权限；</li>
 *   <li>支持增量/全量批量同步（全量缺失人员软停用并告警在办任务）；</li>
 *   <li>自动单向投影至本引擎原生 {@code ACT_ID_*} 身份表；</li>
 *   <li>在 {@code flowkit.open.identity.mode=managed} 时提供处理人有效性校验、部门负责人兜底与数据范围计算。</li>
 * </ul>
 */
@Service
public class OpenOrgService {
    private static final Logger log = LoggerFactory.getLogger(OpenOrgService.class);

    public static final Set<String> DATA_SCOPES = Set.of(
            "ALL", "DEPT_AND_CHILD", "DEPT_ONLY", "CUSTOM_DEPT", "SELF");

    public record DataScope(boolean all, Set<String> deptCodes, String selfUser) {
        public boolean allows(String startUser, String startDeptCode) {
            if (all) return true;
            if (selfUser != null && selfUser.equals(startUser)) return true;
            return startDeptCode != null && !startDeptCode.isBlank() && deptCodes.contains(startDeptCode);
        }
    }

    private final OpenOrgStore store;
    private final OpenIdentityProperties props;
    private final OpenEngineAdapter engine;
    private final ObjectMapper json;

    public OpenOrgService(OpenOrgStore store, OpenIdentityProperties props,
                          OpenEngineAdapter engine, ObjectMapper json) {
        this.store = store;
        this.props = props;
        this.engine = engine;
        this.json = json;
    }

    public OpenIdentityProperties properties() {
        return props;
    }

    public boolean isManaged() {
        return props.isManaged();
    }

    public boolean shouldValidateOnStart() {
        return props.isManaged() && props.isValidateOnStart();
    }

    public boolean shouldValidateOnTask() {
        return props.isManaged() && props.isValidateOnTask();
    }

    public Map<String, Object> identityConfig() {
        return props.toMap();
    }

    // ================= 校验与解析（managed 模式生效） =================

    public boolean isUserActive(String tenantId, String username) {
        if (username == null || username.isBlank()) return false;
        Map<String, Object> u = store.findUser(tenantId, username.trim());
        return u != null && intVal(u.get("status"), 0) == 1;
    }

    public boolean isRoleActive(String tenantId, String roleCode) {
        if (roleCode == null || roleCode.isBlank()) return false;
        Map<String, Object> r = store.findRole(tenantId, roleCode.trim());
        return r != null && intVal(r.get("status"), 0) == 1;
    }

    public boolean isDeptActive(String tenantId, String deptCode) {
        if (deptCode == null || deptCode.isBlank()) return false;
        Map<String, Object> d = store.findDept(tenantId, deptCode.trim());
        return d != null && intVal(d.get("status"), 0) == 1;
    }

    /** 校验单个处理人令牌：支持 {@code user}、{@code role:code} / {@code group:code}。 */
    public boolean isTokenActive(String tenantId, String token) {
        if (token == null || token.isBlank()) return false;
        String s = token.trim();
        if (s.startsWith("role:") || s.startsWith("group:")) {
            return isRoleActive(tenantId, s.substring(s.indexOf(':') + 1).trim());
        }
        return isUserActive(tenantId, s);
    }

    /** {@code managed} 模式下校验单个用户账号存在且启用；{@code external} 模式直接放行。 */
    public void assertUserValidIfManaged(String tenantId, String username, String scene) {
        if (!props.isManaged()) return;
        if (!isUserActive(tenantId, username)) {
            throw new BizException(scene + "：用户不存在或已停用 [" + username + "]");
        }
    }

    /** {@code managed} 模式下批量校验用户/角色令牌列表。 */
    public void assertTokensValidIfManaged(String tenantId, Collection<String> tokens, String scene) {
        if (!props.isManaged() || tokens == null || tokens.isEmpty()) return;
        List<String> invalid = new ArrayList<>();
        for (String raw : tokens) {
            if (raw == null || raw.isBlank()) continue;
            String t = raw.trim();
            if (!isTokenActive(tenantId, t)) invalid.add(t);
        }
        if (!invalid.isEmpty()) {
            throw new BizException(scene + "：存在无效或已停用的处理人/角色 " + invalid);
        }
    }

    /** {@code managed} 模式下校验 {@code nodeAssignees} Map（值支持字符串、逗号串或字符串集合）。 */
    public void assertNodeAssigneesValidIfManaged(String tenantId, Map<String, Object> nodeAssignees, String scene) {
        if (!props.isManaged() || nodeAssignees == null || nodeAssignees.isEmpty()) return;
        List<String> invalid = new ArrayList<>();
        for (Map.Entry<String, Object> e : nodeAssignees.entrySet()) {
            for (String token : extractTokens(e.getValue())) {
                if (!isTokenActive(tenantId, token)) {
                    invalid.add(e.getKey() + "=" + token);
                }
            }
        }
        if (!invalid.isEmpty()) {
            throw new BizException(scene + "：以下节点处理人无效或已停用 " + invalid);
        }
    }

    public String resolveUserDept(String tenantId, String username) {
        if (username == null || username.isBlank()) return null;
        Map<String, Object> u = store.findUser(tenantId, username.trim());
        if (u == null) return null;
        String dc = str(u.get("deptCode"));
        return dc == null ? null : dc;
    }

    /** 查找用户所属部门的启用态负责人（用于 {@code LEADER} 兜底策略及内置发起人变量）。 */
    public String resolveActiveDeptLeader(String tenantId, String username) {
        String dc = resolveUserDept(tenantId, username);
        if (dc == null) return null;
        Map<String, Object> dept = store.findDept(tenantId, dc);
        if (dept == null || intVal(dept.get("status"), 0) != 1) return null;
        String leader = str(dept.get("leaderUser"));
        if (leader != null && !leader.equals(username) && isUserActive(tenantId, leader)) {
            return leader;
        }
        return null;
    }

    /** 计算用户在当前租户下的合并数据权限（多角色取最宽：ALL > DEPT/CUSTOM > SELF）。 */
    public DataScope resolveDataScope(String tenantId, String username) {
        if (!props.isManaged()) {
            return new DataScope(true, Set.of(), username);
        }
        String t = OpenOrgStore.normTenant(tenantId);
        List<Map<String, Object>> roles = store.listEnabledRolesByUser(t, username);
        Set<String> visibleDepts = new LinkedHashSet<>();
        String myDept = resolveUserDept(t, username);
        List<Map<String, Object>> allDepts = null;

        for (Map<String, Object> r : roles) {
            String ds = str(r.get("dataScope"));
            if (ds == null) ds = "SELF";
            switch (ds) {
                case "ALL" -> {
                    return new DataScope(true, Set.of(), username);
                }
                case "DEPT_ONLY" -> {
                    if (myDept != null) visibleDepts.add(myDept);
                }
                case "DEPT_AND_CHILD" -> {
                    if (myDept != null) {
                        visibleDepts.add(myDept);
                        if (allDepts == null) allDepts = store.listDepts(t);
                        for (Map<String, Object> d : allDepts) {
                            String anc = str(d.get("ancestors"));
                            if (anc != null && Arrays.asList(anc.split(",")).contains(myDept)) {
                                String dc = str(d.get("deptCode"));
                                if (dc != null) visibleDepts.add(dc);
                            }
                        }
                    }
                }
                case "CUSTOM_DEPT" -> {
                    String rc = str(r.get("roleCode"));
                    if (rc != null) visibleDepts.addAll(store.listCustomDeptsByRole(t, rc));
                }
                default -> { /* SELF */ }
            }
        }
        return new DataScope(false, visibleDepts, username);
    }

    public List<String> resolveUserGroups(String tenantId, String username) {
        if (props.isManaged()) {
            List<String> out = new ArrayList<>();
            for (Map<String, Object> r : store.listEnabledRolesByUser(tenantId, username)) {
                String rc = str(r.get("roleCode"));
                if (rc != null) out.add(rc);
            }
            return out;
        }
        return engine.userGroups(username);
    }

    // ================= 部门 CRUD 与批量同步 =================

    public List<Map<String, Object>> listDepts(String tenantId) {
        return store.listDepts(tenantId);
    }

    @Transactional
    public Map<String, Object> saveDept(String tenantId, OpenOrgRequests.DeptItem item) {
        validateDeptItem(item);
        String t = OpenOrgStore.normTenant(tenantId);
        String code = item.deptCode().trim();
        String parent = item.parentCode() == null ? "" : item.parentCode().trim();
        if (code.equals(parent)) throw new BizException("部门上级不能是自身: " + code);
        store.upsertDept(t, code, parent, "", item.name().trim(), str(item.leaderUser()),
                item.sort() == null ? 0 : item.sort(),
                item.status() == null ? 1 : (item.status() == 0 ? 0 : 1),
                toJson(item.ext()));
        rebuildDeptAncestors(t);
        return store.findDept(t, code);
    }

    @Transactional
    public void deleteDept(String tenantId, String deptCode) {
        store.deleteDept(tenantId, deptCode);
    }

    @Transactional
    public Map<String, Object> syncDepts(String tenantId, String mode, List<OpenOrgRequests.DeptItem> items) {
        if (items == null) throw new BizException("items 不能为空");
        String t = OpenOrgStore.normTenant(tenantId);
        boolean full = "FULL".equalsIgnoreCase(str(mode));
        Set<String> seen = new LinkedHashSet<>();
        for (OpenOrgRequests.DeptItem item : items) {
            validateDeptItem(item);
            String code = item.deptCode().trim();
            String parent = item.parentCode() == null ? "" : item.parentCode().trim();
            if (code.equals(parent)) throw new BizException("部门上级不能是自身: " + code);
            store.upsertDept(t, code, parent, "", item.name().trim(), str(item.leaderUser()),
                    item.sort() == null ? 0 : item.sort(),
                    item.status() == null ? 1 : (item.status() == 0 ? 0 : 1),
                    toJson(item.ext()));
            seen.add(code);
        }
        rebuildDeptAncestors(t);
        int disabled = full ? store.disableMissingDepts(t, seen) : 0;
        return Map.of("tenantId", t, "mode", full ? "FULL" : "INCREMENTAL", "upserted", seen.size(), "disabled", disabled);
    }

    // ================= 人员 CRUD 与批量同步 =================

    public List<Map<String, Object>> listUsers(String tenantId, String deptCode, Integer status, String keyword) {
        String t = OpenOrgStore.normTenant(tenantId);
        List<Map<String, Object>> rows = store.listUsers(t, deptCode, status, keyword);
        for (Map<String, Object> u : rows) {
            u.put("roleCodes", store.listRoleCodesByUser(t, String.valueOf(u.get("username"))));
        }
        return rows;
    }

    @Transactional
    public Map<String, Object> saveUser(String tenantId, OpenOrgRequests.UserItem item) {
        validateUserItem(item);
        String t = OpenOrgStore.normTenant(tenantId);
        String un = item.username().trim();
        int st = item.status() == null ? 1 : (item.status() == 0 ? 0 : 1);
        store.upsertUser(t, un, item.nickname().trim(), item.deptCode() == null ? "" : item.deptCode().trim(),
                str(item.email()), str(item.mobile()), st, toJson(item.ext()));
        if (item.roleCodes() != null) {
            store.replaceUserRoles(t, un, item.roleCodes());
        }
        projectUserToNative(t, un, item.nickname().trim(), str(item.email()), st, store.listRoleCodesByUser(t, un));
        Map<String, Object> saved = store.findUser(t, un);
        if (saved != null) saved.put("roleCodes", store.listRoleCodesByUser(t, un));
        return saved;
    }

    @Transactional
    public void deleteUser(String tenantId, String username) {
        store.deleteUser(tenantId, username);
    }

    @Transactional
    public Map<String, Object> syncUsers(String tenantId, String mode, List<OpenOrgRequests.UserItem> items) {
        if (items == null) throw new BizException("items 不能为空");
        String t = OpenOrgStore.normTenant(tenantId);
        boolean full = "FULL".equalsIgnoreCase(str(mode));
        Set<String> seen = new LinkedHashSet<>();
        for (OpenOrgRequests.UserItem item : items) {
            validateUserItem(item);
            String un = item.username().trim();
            int st = item.status() == null ? 1 : (item.status() == 0 ? 0 : 1);
            store.upsertUser(t, un, item.nickname().trim(), item.deptCode() == null ? "" : item.deptCode().trim(),
                    str(item.email()), str(item.mobile()), st, toJson(item.ext()));
            if (item.roleCodes() != null) {
                store.replaceUserRoles(t, un, item.roleCodes());
            }
            projectUserToNative(t, un, item.nickname().trim(), str(item.email()), st, store.listRoleCodesByUser(t, un));
            seen.add(un);
        }
        List<String> disabled = full ? store.disableMissingUsers(t, seen) : List.of();
        List<Map<String, Object>> disabledWithOpenTasks = new ArrayList<>();
        for (String du : disabled) {
            long cnt = engine.countOpenTasksOfUser(du);
            if (cnt > 0) {
                disabledWithOpenTasks.add(Map.of("username", du, "openTaskCount", cnt));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tenantId", t);
        out.put("mode", full ? "FULL" : "INCREMENTAL");
        out.put("upserted", seen.size());
        out.put("disabled", disabled.size());
        out.put("disabledUsersWithOpenTasks", disabledWithOpenTasks);
        return out;
    }

    // ================= 角色与数据权限 CRUD 与批量同步 =================

    public List<Map<String, Object>> listRoles(String tenantId) {
        String t = OpenOrgStore.normTenant(tenantId);
        List<Map<String, Object>> rows = store.listRoles(t);
        for (Map<String, Object> r : rows) {
            String rc = String.valueOf(r.get("roleCode"));
            r.put("customDeptCodes", store.listCustomDeptsByRole(t, rc));
            r.put("usernames", store.listUsersByRole(t, rc));
        }
        return rows;
    }

    @Transactional
    public Map<String, Object> saveRole(String tenantId, OpenOrgRequests.RoleItem item) {
        validateRoleItem(item);
        String t = OpenOrgStore.normTenant(tenantId);
        String rc = item.roleCode().trim();
        String ds = normalizeDataScope(item.dataScope());
        int st = item.status() == null ? 1 : (item.status() == 0 ? 0 : 1);
        store.upsertRole(t, rc, item.name().trim(), ds, st, str(item.remark()));
        if (item.customDeptCodes() != null) {
            store.replaceRoleDepts(t, rc, item.customDeptCodes());
        }
        if (item.usernames() != null) {
            store.replaceRoleUsers(t, rc, item.usernames());
        }
        projectRoleToNative(t, rc, item.name().trim(), store.listUsersByRole(t, rc));
        Map<String, Object> saved = store.findRole(t, rc);
        if (saved != null) {
            saved.put("customDeptCodes", store.listCustomDeptsByRole(t, rc));
            saved.put("usernames", store.listUsersByRole(t, rc));
        }
        return saved;
    }

    @Transactional
    public void deleteRole(String tenantId, String roleCode) {
        store.deleteRole(tenantId, roleCode);
    }

    @Transactional
    public Map<String, Object> syncRoles(String tenantId, String mode, List<OpenOrgRequests.RoleItem> items) {
        if (items == null) throw new BizException("items 不能为空");
        String t = OpenOrgStore.normTenant(tenantId);
        boolean full = "FULL".equalsIgnoreCase(str(mode));
        Set<String> seen = new LinkedHashSet<>();
        for (OpenOrgRequests.RoleItem item : items) {
            validateRoleItem(item);
            String rc = item.roleCode().trim();
            String ds = normalizeDataScope(item.dataScope());
            int st = item.status() == null ? 1 : (item.status() == 0 ? 0 : 1);
            store.upsertRole(t, rc, item.name().trim(), ds, st, str(item.remark()));
            if (item.customDeptCodes() != null) store.replaceRoleDepts(t, rc, item.customDeptCodes());
            if (item.usernames() != null) store.replaceRoleUsers(t, rc, item.usernames());
            projectRoleToNative(t, rc, item.name().trim(), store.listUsersByRole(t, rc));
            seen.add(rc);
        }
        int disabled = full ? store.disableMissingRoles(t, seen) : 0;
        return Map.of("tenantId", t, "mode", full ? "FULL" : "INCREMENTAL", "upserted", seen.size(), "disabled", disabled);
    }

    // ================= 辅助工具 =================

    private void rebuildDeptAncestors(String tenantId) {
        List<Map<String, Object>> all = store.listDepts(tenantId);
        Map<String, String> parentMap = new HashMap<>();
        for (Map<String, Object> d : all) {
            parentMap.put(String.valueOf(d.get("deptCode")), d.get("parentCode") == null ? "" : String.valueOf(d.get("parentCode")));
        }
        for (String code : parentMap.keySet()) {
            List<String> chain = new ArrayList<>();
            Set<String> visited = new HashSet<>();
            visited.add(code);
            String cur = parentMap.getOrDefault(code, "");
            while (cur != null && !cur.isEmpty()) {
                if (!visited.add(cur)) {
                    throw new BizException("部门层级存在循环引用: " + code + " -> " + cur);
                }
                chain.add(0, cur);
                cur = parentMap.getOrDefault(cur, "");
            }
            store.updateDeptAncestors(tenantId, code, String.join(",", chain));
        }
    }

    private void projectUserToNative(String tenantId, String username, String nickname, String email, int status, List<String> roles) {
        if (!props.isSyncNativeIdentity()) return;
        List<String> roleCopy = roles == null ? List.of() : new ArrayList<>(roles);
        Map<String, String> roleNames = new LinkedHashMap<>();
        if (status == 1) {
            for (String rc : roleCopy) {
                Map<String, Object> role = store.findRole(tenantId, rc);
                roleNames.put(rc, role == null ? rc : String.valueOf(role.get("name")));
            }
        }
        runAfterCommit(() -> {
            try {
                engine.syncNativeUser(username, nickname, email);
                if (status == 1) {
                    for (Map.Entry<String, String> e : roleNames.entrySet()) {
                        engine.syncNativeGroup(e.getKey(), e.getValue());
                    }
                    engine.syncNativeUserMemberships(username, roleCopy);
                }
            } catch (Exception e) {
                log.warn("投影用户至引擎原生身份表失败 {}: {}", username, e.getMessage());
            }
        });
    }

    private void projectRoleToNative(String tenantId, String roleCode, String roleName, List<String> usernames) {
        if (!props.isSyncNativeIdentity()) return;
        List<Map<String, Object>> memberSnapshots = new ArrayList<>();
        if (usernames != null) {
            for (String u : usernames) {
                Map<String, Object> user = store.findUser(tenantId, u);
                Map<String, Object> snap = new LinkedHashMap<>();
                snap.put("username", u);
                snap.put("nickname", user == null ? u : String.valueOf(user.get("nickname")));
                snap.put("email", user == null ? null : str(user.get("email")));
                snap.put("roles", store.listRoleCodesByUser(tenantId, u));
                memberSnapshots.add(snap);
            }
        }
        runAfterCommit(() -> {
            try {
                engine.syncNativeGroup(roleCode, roleName);
                for (Map<String, Object> m : memberSnapshots) {
                    String u = String.valueOf(m.get("username"));
                    engine.syncNativeUser(u, String.valueOf(m.get("nickname")), (String) m.get("email"));
                    @SuppressWarnings("unchecked")
                    List<String> rs = (List<String>) m.get("roles");
                    engine.syncNativeUserMemberships(u, rs);
                }
            } catch (Exception e) {
                log.warn("投影角色至引擎原生身份表失败 {}: {}", roleCode, e.getMessage());
            }
        });
    }

    private static void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    public static List<String> extractTokens(Object value) {
        List<String> out = new ArrayList<>();
        if (value == null) return out;
        if (value instanceof Collection<?> col) {
            for (Object item : col) {
                String s = str(item);
                if (s != null) out.add(s);
            }
        } else {
            String s = str(value);
            if (s != null) {
                for (String part : s.split(",")) {
                    String p = part.trim();
                    if (!p.isEmpty()) out.add(p);
                }
            }
        }
        return out;
    }

    private static void validateDeptItem(OpenOrgRequests.DeptItem item) {
        if (item == null || str(item.deptCode()) == null || str(item.name()) == null) {
            throw new BizException("部门 deptCode、name 必填");
        }
    }

    private static void validateUserItem(OpenOrgRequests.UserItem item) {
        if (item == null || str(item.username()) == null || str(item.nickname()) == null) {
            throw new BizException("人员 username、nickname 必填");
        }
    }

    private static void validateRoleItem(OpenOrgRequests.RoleItem item) {
        if (item == null || str(item.roleCode()) == null || str(item.name()) == null) {
            throw new BizException("角色 roleCode、name 必填");
        }
    }

    private static String normalizeDataScope(String raw) {
        if (raw == null || raw.isBlank()) return "SELF";
        String up = raw.trim().toUpperCase(Locale.ROOT);
        if (!DATA_SCOPES.contains(up)) {
            throw new BizException("不支持的 dataScope: " + raw + "，合法值: " + DATA_SCOPES);
        }
        return up;
    }

    private String toJson(Map<String, Object> ext) {
        if (ext == null || ext.isEmpty()) return null;
        try {
            return json.writeValueAsString(ext);
        } catch (Exception e) {
            return null;
        }
    }

    private static int intVal(Object o, int def) {
        return o instanceof Number n ? n.intValue() : def;
    }

    private static String str(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }
}
