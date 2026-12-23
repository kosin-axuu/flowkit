package cn.axuu.flowkit.camunda.open.engine;

import cn.axuu.flowkit.camunda.common.BizException;
import cn.axuu.flowkit.camunda.open.config.OpenIdentityProperties;
import cn.axuu.flowkit.camunda.open.security.OpenOrgMode;
import cn.axuu.flowkit.camunda.open.service.OpenOrgService;
import org.camunda.bpm.engine.delegate.DelegateTask;
import org.camunda.bpm.engine.delegate.TaskListener;
import org.camunda.bpm.engine.impl.bpmn.behavior.UserTaskActivityBehavior;
import org.camunda.bpm.engine.impl.bpmn.parser.AbstractBpmnParseListener;
import org.camunda.bpm.engine.impl.bpmn.parser.BpmnParseListener;
import org.camunda.bpm.engine.impl.cfg.AbstractProcessEnginePlugin;
import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.impl.pvm.process.ActivityImpl;
import org.camunda.bpm.engine.impl.pvm.process.ScopeImpl;
import org.camunda.bpm.engine.impl.util.xml.Element;
import org.camunda.bpm.engine.task.IdentityLink;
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
 * Camunda 全局 UserTask 创建监听插件：
 * <ol>
 *   <li>支持启动入参 {@code nodeAssignees} 自动按节点 key 回填处理人（即使 BPMN 未手写 EL 表达式亦可生效）；</li>
 *   <li>支持上一节点审批通过后动态指定下一节点处理人（{@code nextAssignees} 一次性变量与 {@code nextNodeAssignees} 节点覆盖）；</li>
 *   <li>在 {@code flowkit.open.identity.mode=managed} 且 {@code validate-on-task=true} 时，对任务最终处理人做运行期二次校验并按策略兜底（{@code REJECT} / {@code LEADER} / {@code UNASSIGNED}）。</li>
 * </ol>
 */
@Component
public class OpenTaskAssignPlugin extends AbstractProcessEnginePlugin {
    private static final Logger log = LoggerFactory.getLogger(OpenTaskAssignPlugin.class);

    public static final String VAR_NODE_ASSIGNEES = "nodeAssignees";
    public static final String VAR_NEXT_ASSIGNEES = "_flowkit_next_assignees";
    public static final String VAR_OVERRIDE_KEYS = "_flowkit_override_keys";

    private final ObjectProvider<OpenOrgService> orgServiceProvider;

    public OpenTaskAssignPlugin(ObjectProvider<OpenOrgService> orgServiceProvider) {
        this.orgServiceProvider = orgServiceProvider;
    }

    @Override
    public void preInit(ProcessEngineConfigurationImpl config) {
        List<BpmnParseListener> listeners = config.getCustomPreBPMNParseListeners();
        if (listeners == null) {
            listeners = new ArrayList<>();
            config.setCustomPreBPMNParseListeners(listeners);
        }
        listeners.add(new AbstractBpmnParseListener() {
            @Override
            public void parseUserTask(Element userTaskElement, ScopeImpl scope, ActivityImpl activity) {
                if (activity.getActivityBehavior() instanceof UserTaskActivityBehavior behavior) {
                    behavior.getTaskDefinition().addTaskListener(TaskListener.EVENTNAME_CREATE, OpenTaskAssignPlugin.this::onTaskCreate);
                }
            }
        });
    }

    @SuppressWarnings("unchecked")
    void onTaskCreate(DelegateTask task) {
        String taskKey = task.getTaskDefinitionKey();
        if (taskKey == null || taskKey.isBlank()) return;

        // 1. 优先应用上一节点办理时动态指定的即时下一节点处理人（_flowkit_next_assignees）
        Object nextRaw = task.getVariable(VAR_NEXT_ASSIGNEES);
        List<String> nextTokens = OpenOrgService.extractTokens(nextRaw);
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
                    List<String> tokens = OpenOrgService.extractTokens(nodeMap.get(taskKey));
                    if (!tokens.isEmpty()) {
                        if (forceOverride) clearExistingAssignees(task);
                        applyTokens(task, tokens);
                    }
                }
            }
        }

        // 3. 仅对「自维护组织（_flowkit_org_mode=SELF_MANAGED）」且开启 managed 校验的实例执行引擎内建组织表二次校验与兜底；
        //    使用公司外部公共人事 OA（orgMode=PUBLIC_OA）的实例由外部 OA / 调用方决策处理人，引擎不拿 open_org_* 拦截。
        OpenOrgService orgService = orgServiceProvider.getIfAvailable();
        if (orgService == null || !orgService.shouldValidateOnTask()) return;
        if (task.getVariable("_flowkit_system") == null) return;
        if (!OpenOrgMode.fromStored(task.getVariable("_flowkit_org_mode")).isSelfManaged()) return;

        String tenantId = task.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            Object tv = task.getVariable("_flowkit_tenant");
            tenantId = tv == null ? "" : String.valueOf(tv);
        }
        String policy = orgService.properties().getInvalidAssigneePolicy();

        String assignee = task.getAssignee();
        if (assignee != null && !assignee.isBlank() && !orgService.isUserActive(tenantId, assignee)) {
            handleInvalidAssignee(task, orgService, tenantId, taskKey, assignee, policy);
        }

        Set<IdentityLink> candidates = task.getCandidates();
        if (candidates != null && !candidates.isEmpty()) {
            for (IdentityLink link : new ArrayList<>(candidates)) {
                if (link.getUserId() != null && !orgService.isUserActive(tenantId, link.getUserId())) {
                    if (OpenIdentityProperties.POLICY_REJECT.equals(policy)) {
                        throw new BizException("节点[" + taskKey + "]候选人无效或已停用: " + link.getUserId());
                    }
                    task.deleteCandidateUser(link.getUserId());
                    log.warn("节点[{}]已自动剔除无效/停用候选人: {}", taskKey, link.getUserId());
                }
                if (link.getGroupId() != null && !orgService.isRoleActive(tenantId, link.getGroupId())) {
                    if (OpenIdentityProperties.POLICY_REJECT.equals(policy)) {
                        throw new BizException("节点[" + taskKey + "]候选角色无效或已停用: " + link.getGroupId());
                    }
                    task.deleteCandidateGroup(link.getGroupId());
                    log.warn("节点[{}]已自动剔除无效/停用候选角色: {}", taskKey, link.getGroupId());
                }
            }
        }
    }

    private void handleInvalidAssignee(DelegateTask task, OpenOrgService orgService,
                                       String tenantId, String taskKey, String assignee, String policy) {
        if (OpenIdentityProperties.POLICY_REJECT.equals(policy)) {
            throw new BizException("节点[" + taskKey + "]处理人无效或已停用: " + assignee);
        }
        if (OpenIdentityProperties.POLICY_LEADER.equals(policy)) {
            String leader = orgService.resolveActiveDeptLeader(tenantId, assignee);
            if (leader != null) {
                task.setAssignee(leader);
                log.warn("节点[{}]原处理人[{}]已停用，按 LEADER 策略转交部门负责人[{}]", taskKey, assignee, leader);
                return;
            }
            task.setAssignee(null);
            log.warn("节点[{}]原处理人[{}]已停用且无有效部门负责人，已置空待管理员转办", taskKey, assignee);
            return;
        }
        // UNASSIGNED
        task.setAssignee(null);
        log.warn("节点[{}]原处理人[{}]已停用，按 UNASSIGNED 策略置空待管理员转办", taskKey, assignee);
    }

    private static boolean consumeOverrideKey(DelegateTask task, String taskKey) {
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

    private static void clearExistingAssignees(DelegateTask task) {
        task.setAssignee(null);
        Set<IdentityLink> candidates = task.getCandidates();
        if (candidates != null && !candidates.isEmpty()) {
            for (IdentityLink l : new ArrayList<>(candidates)) {
                if (l.getUserId() != null) task.deleteCandidateUser(l.getUserId());
                if (l.getGroupId() != null) task.deleteCandidateGroup(l.getGroupId());
            }
        }
    }

    private static void applyTokens(DelegateTask task, List<String> tokens) {
        if (tokens.size() == 1) {
            String t = tokens.get(0);
            if (t.startsWith("role:") || t.startsWith("group:")) {
                task.addCandidateGroup(t.substring(t.indexOf(':') + 1).trim());
            } else {
                task.setAssignee(t);
            }
            return;
        }
        for (String t : tokens) {
            if (t.startsWith("role:") || t.startsWith("group:")) {
                task.addCandidateGroup(t.substring(t.indexOf(':') + 1).trim());
            } else {
                task.addCandidateUser(t);
            }
        }
    }
}
