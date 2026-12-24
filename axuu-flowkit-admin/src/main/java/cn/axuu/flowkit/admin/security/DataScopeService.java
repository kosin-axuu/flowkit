package cn.axuu.flowkit.admin.security;

import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog;
import cn.axuu.flowkit.admin.model.mapper.BpmInstanceStartLogMapper;
import cn.axuu.flowkit.admin.model.service.EngineGateway;
import cn.axuu.flowkit.admin.system.entity.SysRole;
import cn.axuu.flowkit.admin.system.mapper.SysRoleMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 管理台实例可见性范围（ALL 与 SELF 两档，多角色取最宽）：
 * <ul>
 *   <li>{@code ALL}（或超管）：可查看全部流程实例；</li>
 *   <li>{@code SELF}：仅可查看本人发起的、本人当前有待办/候选任务的、或本人曾办理过的流程实例。</li>
 * </ul>
 */
@Service
public class DataScopeService {
    private final SysRoleMapper roleMapper;
    private final BpmInstanceStartLogMapper startLogMapper;
    private final Map<String, EngineGateway> gateways;

    public DataScopeService(SysRoleMapper roleMapper,
                            BpmInstanceStartLogMapper startLogMapper,
                            List<EngineGateway> gatewayList) {
        this.roleMapper = roleMapper;
        this.startLogMapper = startLogMapper;
        this.gateways = gatewayList.stream().collect(Collectors.toMap(EngineGateway::engine, g -> g));
    }

    /** {@code null} 表示不限制（超管或任一角色为 ALL）；否则返回允许的发起人集合（本人）。 */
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

    /**
     * 收集当前用户在指定引擎中作为在办人、候选人或历史办理人参与过的全部实例 ID（用于 SELF 范围下的实例列表过滤）。
     */
    public Set<String> participatedInstanceIds(LoginPrincipal p, String engine) {
        Set<String> pids = new HashSet<>();
        if (p == null || p.username() == null || p.username().isBlank()) return pids;
        EngineGateway gw = gateways.get(engine);
        if (gw == null) return pids;
        String user = p.username();
        List<String> groups = p.roleCodes() == null ? List.of() : new ArrayList<>(p.roleCodes());
        try {
            collectPids(pids, gw.assignedTasks(user, 500));
            collectPids(pids, gw.candidateTasks(user, groups, 500));
            collectPids(pids, gw.doneTasks(user, 500));
        } catch (Exception ignored) {
            // 引擎短暂不可达时降级仅按发起人判定，不阻断主流程
        }
        return pids;
    }

    /**
     * 实例可见性断言：不可见抛 {@link AccessDeniedException}（HTTP 403）。
     * SELF 范围下，本人是发起人、当前在办/候选人或历史办理人均放行。
     */
    public void assertInstanceVisible(LoginPrincipal p, String engine, String processInstanceId) {
        Set<String> visible = visibleStartUsers(p);
        if (visible == null) return;

        // 1. 本人发起（优先查 admin 发起日志）
        BpmInstanceStartLog log = startLogMapper.selectOne(new QueryWrapper<BpmInstanceStartLog>()
                .eq("engine", engine).eq("process_instance_id", processInstanceId));
        if (log != null && log.getStartUser() != null && visible.contains(log.getStartUser())) {
            return;
        }

        // 2. 本人参与（在办指派 / 历史已办 / 候选任务 / 引擎侧 startUserId）
        EngineGateway gw = gateways.get(engine);
        if (gw != null && isEngineParticipant(gw, p, processInstanceId)) {
            return;
        }
        throw new AccessDeniedException("按当前数据权限范围，该实例不可见");
    }

    private boolean isEngineParticipant(EngineGateway gw, LoginPrincipal p, String pid) {
        String user = p.username();
        try {
            JsonNode hist = gw.historicInstance(pid);
            if (hist != null && user.equals(hist.path("startUserId").asText(null))) {
                return true;
            }
            if (hasAssignee(gw.tasksOf(pid), user)) return true;
            if (hasAssignee(gw.activityTrace(pid), user)) return true;
            List<String> groups = p.roleCodes() == null ? List.of() : new ArrayList<>(p.roleCodes());
            Set<String> candPids = new HashSet<>();
            collectPids(candPids, gw.candidateTasks(user, groups, 200));
            return candPids.contains(pid);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean hasAssignee(JsonNode node, String username) {
        JsonNode arr = unwrap(node);
        if (arr == null || !arr.isArray()) return false;
        for (JsonNode item : arr) {
            if (username.equals(item.path("assignee").asText(null))) return true;
        }
        return false;
    }

    private static void collectPids(Set<String> out, JsonNode node) {
        JsonNode arr = unwrap(node);
        if (arr == null || !arr.isArray()) return;
        for (JsonNode item : arr) {
            String pid = item.path("processInstanceId").asText(null);
            if (pid != null && !pid.isBlank()) out.add(pid);
        }
    }

    private static JsonNode unwrap(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return null;
        return node.isArray() ? node : node.path("data");
    }
}
