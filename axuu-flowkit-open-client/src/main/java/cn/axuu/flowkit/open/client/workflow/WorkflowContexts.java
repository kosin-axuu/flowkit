package cn.axuu.flowkit.open.client.workflow;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 流程模板方法上下文与回调事件 DTO 集合（Java 17 {@code record}，零 Spring 依赖）。
 */
public final class WorkflowContexts {
    private WorkflowContexts() {
    }

    /**
     * 发起流程上下文。
     *
     * @param business       业务单据对象（必填）
     * @param operator       发起人账号（必填，写入 {@code X-FK-Operator}）
     * @param callbackUrl    本实例专属回调地址（选填；为空时回落至 {@link AbstractWorkflowHandler#defaultCallbackUrl}）
     * @param idempotencyKey 幂等键（选填；为空时回落至 {@link AbstractWorkflowHandler#buildIdemKey}）
     * @param extraVariables 额外覆盖变量（选填，合并覆盖 {@link AbstractWorkflowHandler#buildStartVariables}）
     * @param nodeAssignees  按节点 key 指定的处理人映射（选填，合并覆盖 {@link AbstractWorkflowHandler#buildNodeAssignees}）
     */
    public record StartContext<T>(
            T business,
            String operator,
            String callbackUrl,
            String idempotencyKey,
            Map<String, Object> extraVariables,
            Map<String, Object> nodeAssignees) {

        public static <T> StartContext<T> of(T business, String operator) {
            return new StartContext<>(business, operator, null, null, Map.of(), Map.of());
        }

        public static <T> StartContext<T> of(T business, String operator, String callbackUrl) {
            return new StartContext<>(business, operator, callbackUrl, null, Map.of(), Map.of());
        }

        public static <T> StartContext<T> of(T business, String operator, String callbackUrl, String idempotencyKey) {
            return new StartContext<>(business, operator, callbackUrl, idempotencyKey, Map.of(), Map.of());
        }
    }

    /**
     * 任务办理（审批通过 / 驳回 / 普通完成）上下文。
     *
     * @param taskId            任务 ID（必填）
     * @param operator          办理人账号（必填）
     * @param message           审批意见（选填）
     * @param variables         提交变量（选填）
     * @param ccUsers           同步抄送人列表（选填）
     * @param nextNodeAssignees 按后续节点 key 指定的处理人映射（选填）
     * @param nextAssignees     即将产生的下一节点处理人列表（选填）
     * @param nodeKey           当前任务节点定义 key（选填，传入时将触发 {@link AbstractWorkflowHandler#beforeNodeComplete}）
     * @param businessKey       业务单据号（选填，便于节点前置校验直接定位单据）
     */
    public record CompleteContext(
            String taskId,
            String operator,
            String message,
            Map<String, Object> variables,
            List<String> ccUsers,
            Map<String, Object> nextNodeAssignees,
            List<String> nextAssignees,
            String nodeKey,
            String businessKey) {

        public CompleteContext(String taskId, String operator, String message,
                               Map<String, Object> variables, List<String> ccUsers,
                               Map<String, Object> nextNodeAssignees, List<String> nextAssignees) {
            this(taskId, operator, message, variables, ccUsers, nextNodeAssignees, nextAssignees, null, null);
        }

        public static CompleteContext of(String taskId, String operator, String message) {
            return new CompleteContext(taskId, operator, message, Map.of(), null, null, null, null, null);
        }

        public static CompleteContext of(String taskId, String operator, String message, Map<String, Object> variables) {
            return new CompleteContext(taskId, operator, message, variables == null ? Map.of() : variables, null, null, null, null, null);
        }

        public static CompleteContext ofNode(String taskId, String nodeKey, String businessKey, String operator, String message) {
            return new CompleteContext(taskId, operator, message, Map.of(), null, null, null, nodeKey, businessKey);
        }
    }

    /**
     * 任务退回上下文。
     */
    public record ReturnContext(String taskId, String operator, String toKey, String reason) {
        public static ReturnContext of(String taskId, String operator, String toKey, String reason) {
            return new ReturnContext(taskId, operator, toKey, reason);
        }
    }

    /**
     * 任务转办上下文。
     */
    public record TransferContext(String taskId, String operator, String toUser) {
        public static TransferContext of(String taskId, String operator, String toUser) {
            return new TransferContext(taskId, operator, toUser);
        }
    }

    /**
     * 任务委派上下文。
     */
    public record DelegateContext(String taskId, String operator, String toUser) {
        public static DelegateContext of(String taskId, String operator, String toUser) {
            return new DelegateContext(taskId, operator, toUser);
        }
    }

    /**
     * 任务加签上下文（{@code type} 为 {@code before} 或 {@code after}）。
     */
    public record SignContext(String taskId, String operator, String type, List<String> users, String reason) {
        public static SignContext before(String taskId, String operator, List<String> users, String reason) {
            return new SignContext(taskId, operator, "before", users, reason);
        }

        public static SignContext after(String taskId, String operator, List<String> users, String reason) {
            return new SignContext(taskId, operator, "after", users, reason);
        }
    }

    /**
     * 手动抄送上下文。
     */
    public record CcContext(String processInstanceId, String operator, List<String> users, String reason) {
        public static CcContext of(String processInstanceId, String operator, List<String> users, String reason) {
            return new CcContext(processInstanceId, operator, users, reason);
        }
    }

    /**
     * 流程办结回调事件（{@code event = "process.completed"}）。
     */
    public record CallbackEvent(
            String event,
            String engine,
            String processKey,
            String businessKey,
            String processInstanceId,
            Boolean approved,
            String finalStatus,
            Map<String, Object> raw) {

        public boolean isApproved() {
            return Boolean.TRUE.equals(approved);
        }

        public boolean isRejected() {
            return Boolean.FALSE.equals(approved);
        }

        public static CallbackEvent fromMap(Map<String, Object> body) {
            Map<String, Object> safe = body == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(body));
            String event = str(safe.get("event"));
            String engine = str(safe.get("engine"));
            String processKey = str(safe.get("processKey"));
            String businessKey = str(safe.get("businessKey"));
            String processInstanceId = str(safe.get("processInstanceId"));
            Boolean approved = boolOrNull(safe.get("approved"));
            String status = str(safe.get("status"));
            String finalStatus = approved != null
                    ? (approved ? "APPROVED" : "REJECTED")
                    : (status != null ? status : "COMPLETED");
            return new CallbackEvent(event, engine, processKey, businessKey, processInstanceId, approved, finalStatus, safe);
        }
    }

    /**
     * 流程通知回调事件（{@code event = "process.notify"}，覆盖催办 / 退回 / 撤回 / 加签 / 抄送）。
     */
    public record NotifyEvent(
            String event,
            String engine,
            String processKey,
            String businessKey,
            String processInstanceId,
            String notifyType,
            List<String> receivers,
            String title,
            String content,
            Map<String, Object> raw) {

        public static NotifyEvent fromMap(Map<String, Object> body) {
            Map<String, Object> safe = body == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(body));
            String event = str(safe.get("event"));
            String engine = str(safe.get("engine"));
            String processKey = str(safe.get("processKey"));
            String businessKey = str(safe.get("businessKey"));
            String processInstanceId = str(safe.get("processInstanceId"));
            String notifyType = str(safe.get("notifyType"));
            List<String> receivers = stringList(safe.get("receivers"));
            String title = str(safe.get("title"));
            String content = str(safe.get("content"));
            return new NotifyEvent(event, engine, processKey, businessKey, processInstanceId, notifyType, receivers, title, content, safe);
        }
    }

    /**
     * 节点到达回调事件（{@code event = "task.created"}，引擎在任务创建时异步推送）。
     */
    public record TaskEvent(
            String event,
            String engine,
            String processKey,
            String businessKey,
            String processInstanceId,
            String taskId,
            String nodeKey,
            String nodeName,
            String assignee,
            List<String> candidateUsers,
            List<String> candidateGroups,
            Map<String, Object> raw) {

        public static TaskEvent fromMap(Map<String, Object> body) {
            Map<String, Object> safe = body == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(body));
            return new TaskEvent(
                    str(safe.get("event")),
                    str(safe.get("engine")),
                    str(safe.get("processKey")),
                    str(safe.get("businessKey")),
                    str(safe.get("processInstanceId")),
                    str(safe.get("taskId")),
                    str(safe.get("nodeKey")),
                    str(safe.get("nodeName")),
                    str(safe.get("assignee")),
                    stringList(safe.get("candidateUsers")),
                    stringList(safe.get("candidateGroups")),
                    safe
            );
        }
    }

    /**
     * 节点办理前同步门禁校验事件（{@code event = "task.before_complete"}，引擎在任务办理前同步请求，同时覆盖 SDK 与 Admin 后台点击办理）。
     */
    public record TaskGuardEvent(
            String event,
            String engine,
            String processKey,
            String businessKey,
            String processInstanceId,
            String taskId,
            String nodeKey,
            String nodeName,
            String assignee,
            Boolean approved,
            Map<String, Object> variables,
            Map<String, Object> raw) {

        public boolean isApproved() {
            return Boolean.TRUE.equals(approved);
        }

        public boolean isRejected() {
            return Boolean.FALSE.equals(approved);
        }

        @SuppressWarnings("unchecked")
        public static TaskGuardEvent fromMap(Map<String, Object> body) {
            Map<String, Object> safe = body == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(body));
            Map<String, Object> vars = safe.get("variables") instanceof Map<?, ?> m
                    ? Collections.unmodifiableMap(new LinkedHashMap<>((Map<String, Object>) m))
                    : Map.of();
            return new TaskGuardEvent(
                    str(safe.get("event")),
                    str(safe.get("engine")),
                    str(safe.get("processKey")),
                    str(safe.get("businessKey")),
                    str(safe.get("processInstanceId")),
                    str(safe.get("taskId")),
                    str(safe.get("nodeKey")),
                    str(safe.get("nodeName")),
                    str(safe.get("assignee")),
                    boolOrNull(safe.get("approved")),
                    vars,
                    safe
            );
        }
    }

    /**
     * 节点办理前门禁校验结论：返回 {@link #deny(String)} 时引擎将回滚办理事务并把 {@code reason} 透传给调用方（含 Admin 后台）。
     */
    public record GuardDecision(boolean allowed, String reason) {
        private static final GuardDecision ALLOW = new GuardDecision(true, null);

        public static GuardDecision allow() {
            return ALLOW;
        }

        public static GuardDecision deny(String reason) {
            String msg = (reason == null || reason.isBlank()) ? "前置业务校验未通过，暂不能办理当前节点" : reason.trim();
            return new GuardDecision(false, msg);
        }
    }

    static String str(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }

    private static Boolean boolOrNull(Object o) {
        if (o == null) return null;
        if (o instanceof Boolean b) return b;
        String s = String.valueOf(o).trim();
        if ("true".equalsIgnoreCase(s)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(s)) return Boolean.FALSE;
        return null;
    }

    private static List<String> stringList(Object o) {
        if (o == null) return List.of();
        List<String> out = new ArrayList<>();
        if (o instanceof Collection<?> c) {
            for (Object item : c) {
                String s = str(item);
                if (s != null) out.add(s);
            }
        } else {
            String s = str(o);
            if (s != null) {
                for (String part : s.split(",")) {
                    String p = part.trim();
                    if (!p.isEmpty()) out.add(p);
                }
            }
        }
        return Collections.unmodifiableList(out);
    }
}
