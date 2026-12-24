package cn.axuu.flowkit.open.client.workflow;

import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.CallbackEvent;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.GuardDecision;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.NotifyEvent;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.TaskEvent;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.TaskGuardEvent;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 统一回调分发器（纯 Java、零 Spring 依赖、线程安全）。
 * <p>
 * 按 {@link AbstractWorkflowHandler#processKey()} 注册全部业务处理器；业务系统的单个回调入口只需将请求体
 * {@code Map<String, Object>} 交给 {@link #dispatch(Map)} 或 {@link #dispatchToMap(Map)}，即可自动完成：
 * <ul>
 *   <li>{@code event = "process.completed"} → 路由至 {@link AbstractWorkflowHandler#handleCompletedCallback}（含加锁与幂等判定）；</li>
 *   <li>{@code event = "process.notify"} → 路由至 {@link AbstractWorkflowHandler#handleNotifyCallback}；</li>
 *   <li>{@code event = "task.created"} → 路由至 {@link AbstractWorkflowHandler#handleTaskCreatedCallback}（节点到达感知）；</li>
 *   <li>{@code event = "task.before_complete"} → 路由至 {@link AbstractWorkflowHandler#handleTaskGuardCallback}（节点办理前同步门禁，覆盖 SDK 与 Admin 后台）。</li>
 * </ul>
 */
public class WorkflowCallbackDispatcher {

    public static final String EVENT_COMPLETED = "process.completed";
    public static final String EVENT_NOTIFY = "process.notify";
    public static final String EVENT_TASK_CREATED = "task.created";
    public static final String EVENT_TASK_BEFORE_COMPLETE = "task.before_complete";

    private final Map<String, AbstractWorkflowHandler<?>> handlers;

    public WorkflowCallbackDispatcher(AbstractWorkflowHandler<?>... handlers) {
        this(handlers == null ? Collections.emptyList() : Arrays.asList(handlers));
    }

    public WorkflowCallbackDispatcher(Collection<? extends AbstractWorkflowHandler<?>> handlers) {
        Map<String, AbstractWorkflowHandler<?>> map = new LinkedHashMap<>();
        if (handlers != null) {
            for (AbstractWorkflowHandler<?> h : handlers) {
                if (h == null) {
                    continue;
                }
                String key = h.processKey();
                if (key == null || key.isBlank()) {
                    throw new IllegalArgumentException("Handler " + h.getClass().getName() + " 的 processKey() 不能为空");
                }
                String trimmed = key.trim();
                if (map.containsKey(trimmed)) {
                    throw new IllegalArgumentException("重复注册的 processKey: " + trimmed);
                }
                map.put(trimmed, h);
            }
        }
        this.handlers = Collections.unmodifiableMap(map);
    }

    public Optional<AbstractWorkflowHandler<?>> findHandler(String processKey) {
        if (processKey == null || processKey.isBlank()) return Optional.empty();
        return Optional.ofNullable(handlers.get(processKey.trim()));
    }

    public Set<String> registeredProcessKeys() {
        return handlers.keySet();
    }

    /**
     * 分发一条引擎回调报文。
     */
    public DispatchResult dispatch(Map<String, Object> body) {
        if (body == null || body.isEmpty()) {
            return DispatchResult.ignored(null, null, null, null);
        }
        String event = WorkflowContexts.str(body.get("event"));
        if (EVENT_TASK_BEFORE_COMPLETE.equals(event)) {
            TaskGuardEvent guard = TaskGuardEvent.fromMap(body);
            AbstractWorkflowHandler<?> handler = guard.processKey() == null ? null : handlers.get(guard.processKey());
            if (handler == null) {
                return new DispatchResult(true, event, guard.processKey(), guard.businessKey(),
                        false, false, true, null, Boolean.TRUE, null);
            }
            GuardDecision decision = handler.handleTaskGuardCallback(guard);
            return new DispatchResult(true, event, guard.processKey(), guard.businessKey(),
                    true, false, false, guard.nodeKey(), decision.allowed(), decision.reason());
        }
        if (EVENT_TASK_CREATED.equals(event)) {
            TaskEvent task = TaskEvent.fromMap(body);
            AbstractWorkflowHandler<?> handler = task.processKey() == null ? null : handlers.get(task.processKey());
            if (handler == null) {
                return DispatchResult.ignored(event, task.processKey(), task.businessKey(), task.nodeKey());
            }
            handler.handleTaskCreatedCallback(task);
            return new DispatchResult(true, event, task.processKey(), task.businessKey(),
                    true, false, false, task.nodeKey(), null, null);
        }
        if (EVENT_NOTIFY.equals(event)) {
            NotifyEvent notify = NotifyEvent.fromMap(body);
            AbstractWorkflowHandler<?> handler = notify.processKey() == null ? null : handlers.get(notify.processKey());
            if (handler == null) {
                return DispatchResult.ignored(event, notify.processKey(), notify.businessKey(), null);
            }
            handler.handleNotifyCallback(notify);
            return new DispatchResult(true, event, notify.processKey(), notify.businessKey(),
                    true, false, false, notify.notifyType(), null, null);
        }
        if (EVENT_COMPLETED.equals(event)) {
            CallbackEvent cb = CallbackEvent.fromMap(body);
            AbstractWorkflowHandler<?> handler = cb.processKey() == null ? null : handlers.get(cb.processKey());
            if (handler == null) {
                return DispatchResult.ignored(event, cb.processKey(), cb.businessKey(), cb.finalStatus());
            }
            boolean processed = handler.handleCompletedCallback(cb);
            return new DispatchResult(true, event, cb.processKey(), cb.businessKey(),
                    true, !processed, false, cb.finalStatus(), null, null);
        }
        String processKey = WorkflowContexts.str(body.get("processKey"));
        String businessKey = WorkflowContexts.str(body.get("businessKey"));
        return DispatchResult.ignored(event, processKey, businessKey, null);
    }

    /**
     * 分发回调并直接返回适合 HTTP Controller 序列化的 {@code Map}。
     */
    public Map<String, Object> dispatchToMap(Map<String, Object> body) {
        return dispatch(body).toMap();
    }

    /**
     * 回调分发结果。
     */
    public record DispatchResult(
            boolean ok,
            String event,
            String processKey,
            String businessKey,
            boolean matched,
            boolean duplicate,
            boolean ignored,
            String status,
            Boolean allow,
            String reason) {

        static DispatchResult ignored(String event, String processKey, String businessKey, String status) {
            return new DispatchResult(true, event, processKey, businessKey, false, false, true, status, null, null);
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("ok", ok);
            if (event != null) map.put("event", event);
            if (processKey != null) map.put("processKey", processKey);
            if (businessKey != null) map.put("businessKey", businessKey);
            map.put("matched", matched);
            if (duplicate) map.put("duplicate", true);
            if (ignored) map.put("ignored", true);
            if (status != null) map.put("status", status);
            if (allow != null) map.put("allow", allow);
            if (reason != null) map.put("reason", reason);
            return Collections.unmodifiableMap(map);
        }
    }
}
