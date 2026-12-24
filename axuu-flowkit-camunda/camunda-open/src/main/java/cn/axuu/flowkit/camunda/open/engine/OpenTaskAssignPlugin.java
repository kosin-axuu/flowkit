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
 * Camunda 全局 UserTask 生命周期监听插件（挂接在 BPMN 解析阶段，覆盖所有部署流程的每个 UserTask）：
 * <ol>
 *   <li><b>动态派单（CREATE）</b>：优先应用上一节点办理时指定的 {@code nextAssignees}，其次按启动入参 {@code nodeAssignees} 自动回填处理人；</li>
 *   <li><b>节点到达感知（CREATE）</b>：对配置了 {@code callbackUrl} 的开放实例，异步推送 {@code event="task.created"} 通知业务方；</li>
 *   <li><b>办理前同步门禁（COMPLETE）</b>：无论是业务端 SDK 还是 Admin 后台点击办理，均在事务提交前同步请求 {@code event="task.before_complete"}，业务方返回拒绝即回滚事务并停留在当前节点。</li>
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

    /**
     * 任务创建回调：先完成动态处理人回填，再异步推送 {@code task.created} 节点到达事件（不阻塞引擎事务）。
     */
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
            // 2. 按 nodeAssignees[taskDefinitionKey] 覆盖回填（支持 Map 或 REST 传入的 JSON 字符串）
            Map<?, ?> nodeMap = parseNodeAssignees(task.getVariable(VAR_NODE_ASSIGNEES));
            if (nodeMap != null && nodeMap.containsKey(taskKey)) {
                consumeOverrideKey(task, taskKey);
                List<String> tokens = extractTokens(nodeMap.get(taskKey));
                if (!tokens.isEmpty()) {
                    clearExistingAssignees(task);
                    applyTokens(task, tokens);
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

    /**
     * 任务办理前同步门禁回调：在引擎提交完成事务前同步请求业务方 {@code task.before_complete}，拒绝则抛出 {@code BizException} 回滚。
     */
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

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    /**
     * 解析 {@code nodeAssignees} 变量：兼容原生 {@link Map}、REST 传入的 JSON 字符串（{@code {"node":"user"}}）以及历史 {@code Map.toString()} 格式。
     */
    @SuppressWarnings("unchecked")
    private static Map<?, ?> parseNodeAssignees(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Map<?, ?> m) return m;
        String s = String.valueOf(raw).trim();
        if (s.isEmpty() || !s.startsWith("{")) return null;
        try {
            return JSON.readValue(s, Map.class);
        } catch (Exception ignored) {
            // 兜底解析历史遗留的 Java Map.toString() 格式：{k1=v1, k2=v2}
            if (s.endsWith("}")) {
                Map<String, String> out = new java.util.LinkedHashMap<>();
                for (String pair : s.substring(1, s.length() - 1).split(",")) {
                    int eq = pair.indexOf('=');
                    if (eq > 0) {
                        String k = pair.substring(0, eq).trim();
                        String v = pair.substring(eq + 1).trim();
                        if (!k.isEmpty() && !v.isEmpty()) out.put(k, v);
                    }
                }
                return out.isEmpty() ? null : out;
            }
            return null;
        }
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
