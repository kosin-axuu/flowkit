package cn.axuu.flowkit.flowable.open.engine;

import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.common.engine.api.delegate.event.FlowableEntityEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEvent;
import org.flowable.engine.delegate.event.AbstractFlowableEngineEventListener;
import org.flowable.identitylink.api.IdentityLink;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.flowable.spring.boot.EngineConfigurationConfigurer;
import org.flowable.task.service.impl.persistence.entity.TaskEntity;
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
 *   <li>支持上一节点审批通过后动态指定下一节点处理人（{@code nextAssignees} 与 {@code nextNodeAssignees}）；</li>
 *   <li>支持启动入参 {@code nodeAssignees} 自动按节点 key 回填处理人。</li>
 * </ol>
 * <p>
 * 引擎将处理人及候选组视为业务方传入的不透明标识，不做额外人员在职校验或外部组织拦截。
 */
@Component
public class OpenTaskAssignConfig implements EngineConfigurationConfigurer<SpringProcessEngineConfiguration> {

    public static final String VAR_NODE_ASSIGNEES = "nodeAssignees";
    public static final String VAR_NEXT_ASSIGNEES = "_flowkit_next_assignees";
    public static final String VAR_OVERRIDE_KEYS = "_flowkit_override_keys";

    private final OpenTaskHookService hookService;

    public OpenTaskAssignConfig(OpenTaskHookService hookService) {
        this.hookService = hookService;
    }

    @Override
    public void configure(SpringProcessEngineConfiguration config) {
        List<org.flowable.common.engine.api.delegate.event.FlowableEventListener> listeners = config.getEventListeners();
        if (listeners == null) {
            listeners = new ArrayList<>();
            config.setEventListeners(listeners);
        }
        listeners.add(new AbstractFlowableEngineEventListener(
                Set.of(FlowableEngineEventType.TASK_CREATED, FlowableEngineEventType.TASK_COMPLETED)) {
            @Override
            public void onEvent(FlowableEvent event) {
                if (event instanceof FlowableEntityEvent entityEvent && entityEvent.getEntity() instanceof TaskEntity task) {
                    if (event.getType() == FlowableEngineEventType.TASK_CREATED) {
                        onTaskCreate(task);
                    } else if (event.getType() == FlowableEngineEventType.TASK_COMPLETED) {
                        onTaskComplete(task);
                    }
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
        List<String> nextTokens = extractTokens(nextRaw);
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
                    List<String> tokens = extractTokens(nodeMap.get(taskKey));
                    if (!tokens.isEmpty()) {
                        if (forceOverride) clearExistingAssignees(task);
                        applyTokens(task, tokens);
                    }
                }
            }
        }

        // 3. 异步推送 task.created 节点到达回调（仅对配置了 callbackUrl 的开放实例生效）
        String callbackUrl = strVar(task, OpenTaskHookService.VAR_CALLBACK_URL);
        if (callbackUrl != null) {
            List<String> candUsers = new ArrayList<>();
            List<String> candGroups = new ArrayList<>();
            if (task.getCandidates() != null) {
                for (IdentityLink l : task.getCandidates()) {
                    if (l.getUserId() != null) candUsers.add(l.getUserId());
                    if (l.getGroupId() != null) candGroups.add(l.getGroupId());
                }
            }
            hookService.onTaskCreatedAsync(
                    callbackUrl,
                    strVar(task, OpenTaskHookService.VAR_PROCESS_KEY),
                    strVar(task, OpenTaskHookService.VAR_BUSINESS_KEY),
                    task.getProcessInstanceId(),
                    task.getId(),
                    taskKey,
                    task.getName(),
                    task.getAssignee(),
                    candUsers,
                    candGroups
            );
        }
    }

    void onTaskComplete(TaskEntity task) {
        String callbackUrl = strVar(task, OpenTaskHookService.VAR_CALLBACK_URL);
        if (callbackUrl == null) return;
        Object approvedRaw = task.getVariable("approved");
        Boolean approved = approvedRaw instanceof Boolean b ? b
                : (approvedRaw != null && "true".equalsIgnoreCase(String.valueOf(approvedRaw)) ? Boolean.TRUE
                : (approvedRaw != null && "false".equalsIgnoreCase(String.valueOf(approvedRaw)) ? Boolean.FALSE : null));
        hookService.checkBeforeComplete(
                callbackUrl,
                strVar(task, OpenTaskHookService.VAR_PROCESS_KEY),
                strVar(task, OpenTaskHookService.VAR_BUSINESS_KEY),
                task.getProcessInstanceId(),
                task.getId(),
                task.getTaskDefinitionKey(),
                task.getName(),
                task.getAssignee(),
                approved,
                task.getVariables()
        );
    }

    private static String strVar(TaskEntity task, String name) {
        Object v = task.getVariable(name);
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    public static List<String> extractTokens(Object raw) {
        if (raw == null) return List.of();
        Set<String> out = new LinkedHashSet<>();
        if (raw instanceof Collection<?> col) {
            for (Object item : col) {
                if (item != null) splitInto(String.valueOf(item), out);
            }
        } else {
            splitInto(String.valueOf(raw), out);
        }
        return new ArrayList<>(out);
    }

    private static void splitInto(String s, Set<String> out) {
        if (s == null || s.isBlank()) return;
        for (String part : s.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) out.add(trimmed);
        }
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
