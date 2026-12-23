package cn.axuu.flowkit.flowable.open.engine;

import cn.axuu.flowkit.flowable.common.BizException;
import cn.axuu.flowkit.flowable.open.config.OpenIdentityProperties;
import cn.axuu.flowkit.flowable.open.security.OpenOrgMode;
import cn.axuu.flowkit.flowable.open.org.OpenOrgRouter;
import cn.axuu.flowkit.flowable.open.org.OrgDirectoryProvider;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.common.engine.api.delegate.event.FlowableEntityEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEvent;
import org.flowable.engine.delegate.event.AbstractFlowableEngineEventListener;
import org.flowable.identitylink.api.IdentityLink;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.flowable.spring.boot.EngineConfigurationConfigurer;
import org.flowable.task.service.impl.persistence.entity.TaskEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Flowable 全局 {@code TASK_CREATED} 监听配置器（与 Camunda {@code OpenTaskAssignPlugin} 完全对称）：
 * <ol>
 *   <li>支持启动入参 {@code nodeAssignees} 自动按节点 key 回填处理人；</li>
 *   <li>支持上一节点审批通过后动态指定下一节点处理人（{@code nextAssignees} 与 {@code nextNodeAssignees}）；</li>
 *   <li>在 {@code flowkit.open.identity.mode=managed} 且 {@code validate-on-task=true} 时，对任务最终处理人做运行期二次校验并按策略兜底（{@code REJECT} / {@code LEADER} / {@code UNASSIGNED}）。</li>
 * </ol>
 */
@Component
public class OpenTaskAssignConfig implements EngineConfigurationConfigurer<SpringProcessEngineConfiguration> {
    private static final Logger log = LoggerFactory.getLogger(OpenTaskAssignConfig.class);

    public static final String VAR_NODE_ASSIGNEES = "nodeAssignees";
    public static final String VAR_NEXT_ASSIGNEES = "_flowkit_next_assignees";
    public static final String VAR_OVERRIDE_KEYS = "_flowkit_override_keys";

    private final ObjectProvider<OpenOrgRouter> orgRouterProvider;

    public OpenTaskAssignConfig(ObjectProvider<OpenOrgRouter> orgRouterProvider) {
        this.orgRouterProvider = orgRouterProvider;
    }

    @Override
    public void configure(SpringProcessEngineConfiguration config) {
        List<org.flowable.common.engine.api.delegate.event.FlowableEventListener> listeners = config.getEventListeners();
        if (listeners == null) {
            listeners = new ArrayList<>();
            config.setEventListeners(listeners);
        }
        listeners.add(new AbstractFlowableEngineEventListener(Set.of(FlowableEngineEventType.TASK_CREATED)) {
            @Override
            public void onEvent(FlowableEvent event) {
                if (event instanceof FlowableEntityEvent entityEvent && entityEvent.getEntity() instanceof TaskEntity task) {
                    onTaskCreate(task);
                }
            }

            @Override
            public boolean isFailOnException() {
                return true;
            }
        });
    }

    void onTaskCreate(TaskEntity task) {
        String taskKey = task.getTaskDefinitionKey();
        if (taskKey == null || taskKey.isBlank()) return;

        // 1. 优先应用上一节点办理时动态指定的即时下一节点处理人（_flowkit_next_assignees）
        Object nextRaw = task.getVariable(VAR_NEXT_ASSIGNEES);
        List<String> nextTokens = OrgDirectoryProvider.extractTokens(nextRaw);
        if (!nextTokens.isEmpty()) {
            task.removeVariable(VAR_NEXT_ASSIGNEES);
            clearExistingAssignees(task);
            applyTokens(task, nextTokens);
        } else {
            // 2. 按 nodeAssignees[taskDefinitionKey] 覆盖或兜底填充
            Object mapRaw = task.getVariable(VAR_NODE_ASSIGNEES);
            if (mapRaw instanceof Map<?, ?> nodeMap && nodeMap.containsKey(taskKey)) {
                boolean forceOverride = consumeOverrideKey(task, taskKey);
                boolean empty = (task.getAssignee() == null || task.getAssignee().isBlank())
                        && (task.getCandidates() == null || task.getCandidates().isEmpty());
                if (forceOverride || empty) {
                    List<String> tokens = OrgDirectoryProvider.extractTokens(nodeMap.get(taskKey));
                    if (!tokens.isEmpty()) {
                        if (forceOverride) clearExistingAssignees(task);
                        applyTokens(task, tokens);
                    }
                }
            }
        }

        // 3. identity.mode=managed 时，按实例的 _flowkit_org_mode 路由到本地自有组织或公司公共人事 OA；
        //    PUBLIC_OA 同样需要二次校验与停用兜底，避免绕过公共 OA 的在职/组织状态。
        OpenOrgRouter router = orgRouterProvider.getIfAvailable();
        if (router == null || !router.shouldValidateOnTask()) return;
        if (task.getVariable("_flowkit_system") == null) return;

        String tenantId = task.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            Object tv = task.getVariable("_flowkit_tenant");
            tenantId = tv == null ? "" : String.valueOf(tv);
        }
        OpenOrgMode mode = OpenOrgMode.fromStored(task.getVariable("_flowkit_org_mode"));
        OrgDirectoryProvider directory = router.resolve(tenantId, mode);
        String policy = router.invalidAssigneePolicy();

        String assignee = task.getAssignee();
        if (assignee != null && !assignee.isBlank() && !directory.isUserActive(tenantId, assignee)) {
            handleInvalidAssignee(task, directory, tenantId, taskKey, assignee, policy);
        }

        Set<IdentityLink> candidates = task.getCandidates();
        if (candidates != null && !candidates.isEmpty()) {
            for (IdentityLink link : new ArrayList<>(candidates)) {
                if (link.getUserId() != null && !directory.isUserActive(tenantId, link.getUserId())) {
                    if (OpenIdentityProperties.POLICY_REJECT.equals(policy)) {
                        throw new BizException("节点[" + taskKey + "]候选人无效或已停用: " + link.getUserId());
                    }
                    task.deleteCandidateUser(link.getUserId());
                    log.warn("节点[{}]已自动剔除无效/停用候选人: {}", taskKey, link.getUserId());
                }
                if (link.getGroupId() != null && !directory.isCandidateGroupActive(tenantId, link.getGroupId())) {
                    if (OpenIdentityProperties.POLICY_REJECT.equals(policy)) {
                        throw new BizException("节点[" + taskKey + "]候选组无效或已停用: " + link.getGroupId());
                    }
                    task.deleteCandidateGroup(link.getGroupId());
                    log.warn("节点[{}]已自动剔除无效/停用候选组: {}", taskKey, link.getGroupId());
                }
            }
        }
    }

    private void handleInvalidAssignee(TaskEntity task, OrgDirectoryProvider directory,
                                       String tenantId, String taskKey, String assignee, String policy) {
        if (OpenIdentityProperties.POLICY_REJECT.equals(policy)) {
            throw new BizException("节点[" + taskKey + "]处理人无效或已停用: " + assignee);
        }
        if (OpenIdentityProperties.POLICY_LEADER.equals(policy)) {
            String leader = directory.resolveActiveDeptLeader(tenantId, assignee);
            if (leader != null) {
                task.setAssignee(leader);
                log.warn("节点[{}]原处理人[{}]已停用，按 LEADER 策略转交部门负责人[{}]", taskKey, assignee, leader);
                return;
            }
            task.setAssignee(null);
            log.warn("节点[{}]原处理人[{}]已停用且无有效部门负责人，已置空待管理员转办", taskKey, assignee);
            return;
        }
        task.setAssignee(null);
        log.warn("节点[{}]原处理人[{}]已停用，按 UNASSIGNED 策略置空待管理员转办", taskKey, assignee);
    }

    private static boolean consumeOverrideKey(TaskEntity task, String taskKey) {
        Object raw = task.getVariable(VAR_OVERRIDE_KEYS);
        if (!(raw instanceof Collection<?> col) || !col.contains(taskKey)) return false;
        Set<String> remaining = new LinkedHashSet<>();
        for (Object item : col) {
            if (item != null && !taskKey.equals(String.valueOf(item))) {
                remaining.add(String.valueOf(item));
            }
        }
        if (remaining.isEmpty()) task.removeVariable(VAR_OVERRIDE_KEYS);
        else task.setVariable(VAR_OVERRIDE_KEYS, new ArrayList<>(remaining));
        return true;
    }

    private static void clearExistingAssignees(TaskEntity task) {
        task.setAssignee(null);
        Set<IdentityLink> candidates = task.getCandidates();
        if (candidates != null && !candidates.isEmpty()) {
            for (IdentityLink l : new ArrayList<>(candidates)) {
                if (l.getUserId() != null) task.deleteCandidateUser(l.getUserId());
                if (l.getGroupId() != null) task.deleteCandidateGroup(l.getGroupId());
            }
        }
    }

    private static void applyTokens(TaskEntity task, List<String> tokens) {
        if (tokens.size() == 1) {
            String t = tokens.get(0);
            if (!applyGroupToken(task, t)) task.setAssignee(t);
            return;
        }
        for (String t : tokens) {
            if (!applyGroupToken(task, t)) task.addCandidateUser(t);
        }
    }

    private static boolean applyGroupToken(TaskEntity task, String token) {
        String t = token == null ? "" : token.trim();
        if (t.startsWith("role:") || t.startsWith("group:")) {
            task.addCandidateGroup(t.substring(t.indexOf(':') + 1).trim());
            return true;
        }
        if (t.startsWith("dept:")) {
            task.addCandidateGroup("dept-" + t.substring(5).trim());
            return true;
        }
        if (t.startsWith("post:")) {
            task.addCandidateGroup("post-" + t.substring(5).trim());
            return true;
        }
        return false;
    }
}
