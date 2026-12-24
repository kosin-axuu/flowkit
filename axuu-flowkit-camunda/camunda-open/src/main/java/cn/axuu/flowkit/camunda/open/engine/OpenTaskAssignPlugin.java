package cn.axuu.flowkit.camunda.open.engine;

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
 *   <li>支持上一节点审批通过后动态指定下一节点处理人（{@code nextAssignees} 一次性变量与 {@code nextNodeAssignees} 节点覆盖）；</li>
 *   <li>支持启动入参 {@code nodeAssignees} 自动按节点 key 回填处理人（即使 BPMN 未手写 EL 表达式亦可生效）。</li>
 * </ol>
 * <p>
 * 引擎将处理人及候选组视为业务方传入的不透明标识，不做额外人员在职校验或外部组织拦截。
 */
@Component
public class OpenTaskAssignPlugin extends AbstractProcessEnginePlugin {

    public static final String VAR_NODE_ASSIGNEES = "nodeAssignees";
    public static final String VAR_NEXT_ASSIGNEES = "_flowkit_next_assignees";
    public static final String VAR_OVERRIDE_KEYS = "_flowkit_override_keys";

    private final OpenTaskHookService hookService;

    public OpenTaskAssignPlugin(OpenTaskHookService hookService) {
        this.hookService = hookService;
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
                    behavior.getTaskDefinition().addTaskListener(TaskListener.EVENTNAME_COMPLETE, OpenTaskAssignPlugin.this::onTaskComplete);
                }
            }
        });
    }

    void onTaskCreate(DelegateTask task) {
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
            String bk = strVar(task, OpenTaskHookService.VAR_BUSINESS_KEY);
            if (bk == null && task.getExecution() != null) bk = task.getExecution().getProcessBusinessKey();
            hookService.onTaskCreatedAsync(
                    callbackUrl,
                    strVar(task, OpenTaskHookService.VAR_PROCESS_KEY),
                    bk,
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

    void onTaskComplete(DelegateTask task) {
        String callbackUrl = strVar(task, OpenTaskHookService.VAR_CALLBACK_URL);
        if (callbackUrl == null) return;
        String bk = strVar(task, OpenTaskHookService.VAR_BUSINESS_KEY);
        if (bk == null && task.getExecution() != null) bk = task.getExecution().getProcessBusinessKey();
        Object approvedRaw = task.getVariable("approved");
        Boolean approved = approvedRaw instanceof Boolean b ? b
                : (approvedRaw != null && "true".equalsIgnoreCase(String.valueOf(approvedRaw)) ? Boolean.TRUE
                : (approvedRaw != null && "false".equalsIgnoreCase(String.valueOf(approvedRaw)) ? Boolean.FALSE : null));
        hookService.checkBeforeComplete(
                callbackUrl,
                strVar(task, OpenTaskHookService.VAR_PROCESS_KEY),
                bk,
                task.getProcessInstanceId(),
                task.getId(),
                task.getTaskDefinitionKey(),
                task.getName(),
                task.getAssignee(),
                approved,
                task.getVariables()
        );
    }

    private static String strVar(DelegateTask task, String name) {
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
            if (!applyGroupToken(task, t)) task.setAssignee(t);
            return;
        }
        for (String t : tokens) {
            if (!applyGroupToken(task, t)) task.addCandidateUser(t);
        }
    }

    private static boolean applyGroupToken(DelegateTask task, String token) {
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
