package cn.axuu.flowkit.flowable.open.org;

import cn.axuu.flowkit.flowable.common.BizException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 引擎运行期用户/组织目录 SPI。
 * <p>按接入申请的 {@code orgMode} 路由：SELF_MANAGED -> 本地 open_org_*；PUBLIC_OA -> 公共人事 OA。
 * 所有运行期组织解析、校验与数据范围都只依赖此接口，不直接依赖某一种组织存储。</p>
 */
public interface OrgDirectoryProvider {
    record DataScope(boolean all, Set<String> deptCodes, String selfUser) {
        public boolean allows(String startUser, String startDeptCode) {
            if (all) return true;
            if (selfUser != null && selfUser.equals(startUser)) return true;
            return startDeptCode != null && !startDeptCode.isBlank() && deptCodes != null && deptCodes.contains(startDeptCode);
        }
    }

    boolean isUserActive(String tenantId, String username);
    boolean isRoleActive(String tenantId, String roleCode);
    boolean isDeptActive(String tenantId, String deptCode);
    boolean isPositionActive(String tenantId, String positionCode);

    /** 候选组支持裸角色码、{@code role:CODE}、{@code group:CODE}、{@code dept-CODE}、{@code post-CODE}。 */
    default boolean isCandidateGroupActive(String tenantId, String groupId) {
        String g = normalize(groupId);
        if (g == null) return false;
        if (g.startsWith("role:")) return isRoleActive(tenantId, g.substring(5));
        if (g.startsWith("group:")) return isCandidateGroupActive(tenantId, g.substring(6));
        if (g.startsWith("dept-")) return isDeptActive(tenantId, g.substring(5));
        if (g.startsWith("post-")) return isPositionActive(tenantId, g.substring(5));
        return isRoleActive(tenantId, g);
    }

    /** 处理人令牌支持用户账号、role:/group:/dept:/post: 前缀。 */
    default boolean isTokenActive(String tenantId, String token) {
        String t = normalize(token);
        if (t == null) return false;
        if (t.startsWith("role:")) return isRoleActive(tenantId, t.substring(5));
        if (t.startsWith("group:")) return isCandidateGroupActive(tenantId, t.substring(6));
        if (t.startsWith("dept:")) return isDeptActive(tenantId, t.substring(5));
        if (t.startsWith("post:")) return isPositionActive(tenantId, t.substring(5));
        return isUserActive(tenantId, t);
    }

    default void assertUserValid(String tenantId, String username, String scene) {
        if (!isUserActive(tenantId, username)) {
            throw new BizException(scene + "：用户不存在或已停用 [" + username + "]");
        }
    }

    default void assertTokensValid(String tenantId, Collection<String> tokens, String scene) {
        if (tokens == null || tokens.isEmpty()) return;
        List<String> invalid = new ArrayList<>();
        for (String raw : tokens) {
            String t = normalize(raw);
            if (t != null && !isTokenActive(tenantId, t)) invalid.add(t);
        }
        if (!invalid.isEmpty()) {
            throw new BizException(scene + "：存在无效或已停用的处理人/角色/部门 " + invalid);
        }
    }

    default void assertNodeAssigneesValid(String tenantId, Map<String, Object> nodeAssignees, String scene) {
        if (nodeAssignees == null || nodeAssignees.isEmpty()) return;
        List<String> invalid = new ArrayList<>();
        for (Map.Entry<String, Object> e : nodeAssignees.entrySet()) {
            for (String token : extractTokens(e.getValue())) {
                if (!isTokenActive(tenantId, token)) invalid.add(e.getKey() + "=" + token);
            }
        }
        if (!invalid.isEmpty()) {
            throw new BizException(scene + "：以下节点处理人无效或已停用 " + invalid);
        }
    }

    String resolveUserDept(String tenantId, String username);
    String resolveActiveDeptLeader(String tenantId, String username);
    DataScope resolveDataScope(String tenantId, String username);
    List<String> resolveUserGroups(String tenantId, String username);

    List<Map<String, Object>> listDepts(String tenantId);
    List<Map<String, Object>> listUsers(String tenantId, String deptCode, Integer status, String keyword);
    List<Map<String, Object>> listRoles(String tenantId);
    default List<Map<String, Object>> listPositions(String tenantId) { return List.of(); }

    static List<String> extractTokens(Object value) {
        List<String> out = new ArrayList<>();
        if (value == null) return out;
        if (value instanceof Collection<?> col) {
            for (Object item : col) {
                String s = normalize(item == null ? null : String.valueOf(item));
                if (s != null) out.add(s);
            }
        } else {
            String s = normalize(String.valueOf(value));
            if (s != null) {
                for (String part : s.split(",")) {
                    String p = normalize(part);
                    if (p != null) out.add(p);
                }
            }
        }
        return new ArrayList<>(new LinkedHashSet<>(out));
    }

    private static String normalize(Object raw) {
        if (raw == null) return null;
        String s = String.valueOf(raw).trim();
        return s.isEmpty() ? null : s;
    }
}
