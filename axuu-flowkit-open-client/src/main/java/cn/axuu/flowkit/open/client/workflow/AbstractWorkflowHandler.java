package cn.axuu.flowkit.open.client.workflow;

import cn.axuu.flowkit.open.client.FlowkitOpenClient;
import cn.axuu.flowkit.open.client.FlowkitOpenException;
import cn.axuu.flowkit.open.client.OpenModels.CcReq;
import cn.axuu.flowkit.open.client.OpenModels.CompleteTaskReq;
import cn.axuu.flowkit.open.client.OpenModels.ReturnTaskReq;
import cn.axuu.flowkit.open.client.OpenModels.SignTaskReq;
import cn.axuu.flowkit.open.client.OpenModels.StartInstanceReq;
import cn.axuu.flowkit.open.client.OpenModels.StartResult;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.CallbackEvent;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.CcContext;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.CompleteContext;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.DelegateContext;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.GuardDecision;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.NotifyEvent;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.ReturnContext;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.SignContext;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.StartContext;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.TaskEvent;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.TaskGuardEvent;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.TransferContext;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 流程全生命周期模板基类（模板方法 + 钩子 + 可选并发锁 + 回调幂等）。
 * <p>
 * 外部业务系统为每类业务单据（如请假单、立项单、采购单）编写一个子类继承本类，只需实现 3 个必填方法：
 * <ol>
 *   <li>{@link #processKey()}：声明绑定的 BPMN 流程定义 key；</li>
 *   <li>{@link #businessKeyOf(Object)}：提取业务单据唯一编号；</li>
 *   <li>{@link #buildStartVariables(Object, StartContext)}：将业务单据转换为流程启动变量。</li>
 * </ol>
 * 其余生命周期节点（前置校验、落库回写、失败补偿、动态指定下一节点处理人、办结/通知回调与幂等判定）均以可选钩子开放，
 * 而「加锁 → 前置钩子 → 调用 {@link FlowkitOpenClient} → 后置钩子 → 异常补偿 → 释放锁」的标准骨架由本类 {@code final} 方法统一固化。
 *
 * @param <T> 业务单据类型
 */
public abstract class AbstractWorkflowHandler<T> {

    private final FlowkitOpenClient client;
    private final WorkflowLock lock;

    protected AbstractWorkflowHandler(FlowkitOpenClient client) {
        this(client, WorkflowLock.NOOP);
    }

    protected AbstractWorkflowHandler(FlowkitOpenClient client, WorkflowLock lock) {
        this.client = Objects.requireNonNull(client, "client 不能为空");
        this.lock = lock == null ? WorkflowLock.NOOP : lock;
    }

    /**
     * 获取本次调用使用的 {@link FlowkitOpenClient}。默认返回构造注入的客户端，子类可按需覆写以实现动态多租户路由。
     */
    protected FlowkitOpenClient client() {
        return client;
    }

    protected WorkflowLock lock() {
        return lock;
    }

    // ==================== 必填抽象方法 ====================

    /**
     * 绑定的 BPMN 流程定义 key（也是 {@link WorkflowCallbackDispatcher} 路由主键）。
     */
    public abstract String processKey();

    /**
     * 从业务单据提取唯一业务单号（{@code businessKey}）。
     */
    protected abstract String businessKeyOf(T biz);

    /**
     * 构建流程发起时的初始变量。
     */
    protected abstract Map<String, Object> buildStartVariables(T biz, StartContext<T> ctx);

    // ==================== 固化模板方法：发起 ====================

    /**
     * 快捷发起流程实例（使用默认回调地址与幂等键）。
     */
    public final WorkflowExecutionResult start(T biz, String operator) {
        return start(StartContext.of(biz, operator));
    }

    /**
     * 标准流程发起模板：加锁 → {@link #beforeStart} → 组装变量/处理人 → 调引擎发起 → {@link #afterStart} → 失败补偿 {@link #onStartError} → 解锁。
     */
    public final WorkflowExecutionResult start(StartContext<T> ctx) {
        Objects.requireNonNull(ctx, "StartContext 不能为空");
        T biz = Objects.requireNonNull(ctx.business(), "business 不能为空");
        String operator = requireNonBlank(ctx.operator(), "operator 不能为空");
        String pKey = requireNonBlank(processKey(), "processKey 不能为空");
        String businessKey = requireNonBlank(businessKeyOf(biz), "businessKey 不能为空");

        String lockKey = lockKeyForStart(businessKey);
        acquireLock(lockKey);
        try {
            beforeStart(biz, ctx);

            Map<String, Object> vars = new LinkedHashMap<>();
            Map<String, Object> baseVars = buildStartVariables(biz, ctx);
            if (baseVars != null)
                vars.putAll(baseVars);
            if (ctx.extraVariables() != null)
                vars.putAll(ctx.extraVariables());

            Map<String, Object> assignees = new LinkedHashMap<>();
            Map<String, Object> baseAssignees = buildNodeAssignees(biz, ctx);
            if (baseAssignees != null)
                assignees.putAll(baseAssignees);
            if (ctx.nodeAssignees() != null)
                assignees.putAll(ctx.nodeAssignees());

            String callbackUrl = firstNonBlank(ctx.callbackUrl(), defaultCallbackUrl(biz, ctx));
            String idemKey = firstNonBlank(ctx.idempotencyKey(), buildIdemKey(biz, ctx));

            StartInstanceReq req = new StartInstanceReq(
                    pKey,
                    businessKey,
                    callbackUrl,
                    vars,
                    assignees.isEmpty() ? null : assignees
            );
            StartResult raw = client().startInstance(operator, req, idemKey);
            WorkflowExecutionResult result = WorkflowExecutionResult.from(raw);
            afterStart(biz, result, ctx);
            return result;
        } catch (RuntimeException ex) {
            onStartError(biz, ctx, ex);
            throw ex;
        } finally {
            lock().unlock(lockKey);
        }
    }

    // ==================== 固化模板方法：审批办理 ====================

    /** 快捷审批通过（自动注入 {@code approved=true}）。 */
    public final void approve(String taskId, String operator, String message) {
        approve(CompleteContext.of(taskId, operator, message));
    }

    /** 审批通过（自动注入 {@code approved=true}，支持节点前置校验、动态指定下一节点处理人与抄送）。 */
    public final void approve(CompleteContext ctx) {
        completeWithDecision(ctx, Boolean.TRUE);
    }

    /** 快捷审批驳回（自动注入 {@code approved=false}）。 */
    public final void reject(String taskId, String operator, String message) {
        reject(CompleteContext.of(taskId, operator, message));
    }

    /** 审批驳回（自动注入 {@code approved=false}）。 */
    public final void reject(CompleteContext ctx) {
        completeWithDecision(ctx, Boolean.FALSE);
    }

    /** 通用任务办理（不强制写入 {@code approved} 变量，适用于填报/确认类节点）。 */
    public final void complete(CompleteContext ctx) {
        completeWithDecision(ctx, null);
    }

    private void completeWithDecision(CompleteContext ctx, Boolean decision) {
        Objects.requireNonNull(ctx, "CompleteContext 不能为空");
        String taskId = requireNonBlank(ctx.taskId(), "taskId 不能为空");
        String operator = requireNonBlank(ctx.operator(), "operator 不能为空");

        String lockKey = lockKeyForTask(taskId);
        acquireLock(lockKey);
        try {
            beforeComplete(ctx, decision);
            if (ctx.nodeKey() != null && !ctx.nodeKey().isBlank()) {
                beforeNodeComplete(ctx.nodeKey().trim(), ctx, decision);
            }

            Map<String, Object> vars = new LinkedHashMap<>();
            Map<String, Object> hookVars = buildCompleteVariables(ctx, decision);
            if (hookVars != null) vars.putAll(hookVars);
            if (ctx.variables() != null) vars.putAll(ctx.variables());
            if (decision != null) {
                vars.put("approved", decision);
            }

            Map<String, Object> nextNodeAssignees = new LinkedHashMap<>();
            Map<String, Object> hookNextNodes = resolveNextNodeAssignees(ctx, decision);
            if (hookNextNodes != null) nextNodeAssignees.putAll(hookNextNodes);
            if (ctx.nextNodeAssignees() != null) nextNodeAssignees.putAll(ctx.nextNodeAssignees());

            List<String> nextAssignees = (ctx.nextAssignees() != null && !ctx.nextAssignees().isEmpty())
                    ? ctx.nextAssignees()
                    : resolveNextAssignees(ctx, decision);

            CompleteTaskReq req = new CompleteTaskReq(
                    ctx.message(),
                    vars.isEmpty() ? null : vars,
                    ctx.ccUsers(),
                    nextNodeAssignees.isEmpty() ? null : nextNodeAssignees,
                    (nextAssignees == null || nextAssignees.isEmpty()) ? null : nextAssignees
            );
            client().completeTask(operator, taskId, req);
            afterComplete(ctx, decision);
        } catch (RuntimeException ex) {
            onCompleteError(ctx, decision, ex);
            throw ex;
        } finally {
            lock().unlock(lockKey);
        }
    }

    // ==================== 固化模板方法：退回 / 撤回 / 转办 / 委派 / 加签 / 抄送 ====================

    public final void returnTask(ReturnContext ctx) {
        Objects.requireNonNull(ctx, "ReturnContext 不能为空");
        String taskId = requireNonBlank(ctx.taskId(), "taskId 不能为空");
        String operator = requireNonBlank(ctx.operator(), "operator 不能为空");
        String toKey = requireNonBlank(ctx.toKey(), "toKey 不能为空");

        String lockKey = lockKeyForTask(taskId);
        acquireLock(lockKey);
        try {
            beforeReturn(ctx);
            client().returnTask(operator, taskId, new ReturnTaskReq(toKey, ctx.reason()));
            afterReturn(ctx);
        } finally {
            lock().unlock(lockKey);
        }
    }

    public final void withdraw(String processInstanceId, String operator) {
        String pid = requireNonBlank(processInstanceId, "processInstanceId 不能为空");
        String op = requireNonBlank(operator, "operator 不能为空");

        String lockKey = lockKeyForInstance(pid);
        acquireLock(lockKey);
        try {
            beforeWithdraw(pid, op);
            client().withdraw(op, pid);
            afterWithdraw(pid, op);
        } finally {
            lock().unlock(lockKey);
        }
    }

    public final void transfer(TransferContext ctx) {
        Objects.requireNonNull(ctx, "TransferContext 不能为空");
        String taskId = requireNonBlank(ctx.taskId(), "taskId 不能为空");
        String operator = requireNonBlank(ctx.operator(), "operator 不能为空");
        String toUser = requireNonBlank(ctx.toUser(), "toUser 不能为空");

        String lockKey = lockKeyForTask(taskId);
        acquireLock(lockKey);
        try {
            beforeTransfer(ctx);
            client().transferTask(operator, taskId, toUser);
            afterTransfer(ctx);
        } finally {
            lock().unlock(lockKey);
        }
    }

    public final void delegate(DelegateContext ctx) {
        Objects.requireNonNull(ctx, "DelegateContext 不能为空");
        String taskId = requireNonBlank(ctx.taskId(), "taskId 不能为空");
        String operator = requireNonBlank(ctx.operator(), "operator 不能为空");
        String toUser = requireNonBlank(ctx.toUser(), "toUser 不能为空");

        String lockKey = lockKeyForTask(taskId);
        acquireLock(lockKey);
        try {
            beforeDelegate(ctx);
            client().delegateTask(operator, taskId, toUser);
            afterDelegate(ctx);
        } finally {
            lock().unlock(lockKey);
        }
    }

    public final void resolve(String taskId, String operator) {
        String tid = requireNonBlank(taskId, "taskId 不能为空");
        String op = requireNonBlank(operator, "operator 不能为空");

        String lockKey = lockKeyForTask(tid);
        acquireLock(lockKey);
        try {
            beforeResolve(tid, op);
            client().resolveTask(op, tid);
            afterResolve(tid, op);
        } finally {
            lock().unlock(lockKey);
        }
    }

    public final List<Map<String, Object>> sign(SignContext ctx) {
        Objects.requireNonNull(ctx, "SignContext 不能为空");
        String taskId = requireNonBlank(ctx.taskId(), "taskId 不能为空");
        String operator = requireNonBlank(ctx.operator(), "operator 不能为空");
        if (ctx.users() == null || ctx.users().isEmpty()) {
            throw new IllegalArgumentException("加签目标用户 users 不能为空");
        }

        String lockKey = lockKeyForTask(taskId);
        acquireLock(lockKey);
        try {
            beforeSign(ctx);
            List<Map<String, Object>> records = client().signTask(
                    operator, taskId, new SignTaskReq(ctx.type(), ctx.users(), ctx.reason()));
            afterSign(ctx, records);
            return records;
        } finally {
            lock().unlock(lockKey);
        }
    }

    public final int cc(CcContext ctx) {
        Objects.requireNonNull(ctx, "CcContext 不能为空");
        String pid = requireNonBlank(ctx.processInstanceId(), "processInstanceId 不能为空");
        String operator = requireNonBlank(ctx.operator(), "operator 不能为空");
        if (ctx.users() == null || ctx.users().isEmpty()) {
            throw new IllegalArgumentException("抄送目标用户 users 不能为空");
        }
        beforeCc(ctx);
        int notified = client().cc(operator, pid, new CcReq(ctx.users(), ctx.reason()));
        afterCc(ctx, notified);
        return notified;
    }

    // ==================== 固化模板方法：回调分发与幂等 ====================

    /**
     * 处理 {@code process.completed} 办结回调：加锁 → 幂等检查 → {@link #onApproved} / {@link #onRejected} → {@link #onCompleted} → 解锁。
     *
     * @return {@code true} 表示实际执行了回调；{@code false} 表示已被 {@link #isCallbackProcessed} 判定为重复回调并跳过
     */
    public final boolean handleCompletedCallback(CallbackEvent event) {
        Objects.requireNonNull(event, "CallbackEvent 不能为空");
        String lockKey = lockKeyForCallback(event);
        acquireLock(lockKey);
        try {
            if (isCallbackProcessed(event)) {
                return false;
            }
            if (event.isApproved()) {
                onApproved(event);
            } else if (event.isRejected()) {
                onRejected(event);
            }
            onCompleted(event);
            return true;
        } finally {
            lock().unlock(lockKey);
        }
    }

    /**
     * 处理 {@code process.notify} 通知回调（催办 / 退回 / 撤回 / 加签 / 抄送）。
     */
    public final void handleNotifyCallback(NotifyEvent event) {
        Objects.requireNonNull(event, "NotifyEvent 不能为空");
        onNotify(event);
    }

    /**
     * 处理 {@code task.created} 节点到达回调（引擎在任务创建时异步推送）。
     */
    public final void handleTaskCreatedCallback(TaskEvent event) {
        Objects.requireNonNull(event, "TaskEvent 不能为空");
        onNodeEntered(event);
    }

    /**
     * 处理 {@code task.before_complete} 节点办理前同步门禁回调（同时覆盖 SDK 与 Admin 后台办理）。
     * <p>
     * 子类在 {@link #checkNodeBeforeComplete} 中返回 {@link GuardDecision#deny(String)} 或直接抛出异常，
     * 均会转换为拒绝结论返回给引擎并回滚办理事务。
     */
    public final GuardDecision handleTaskGuardCallback(TaskGuardEvent event) {
        Objects.requireNonNull(event, "TaskGuardEvent 不能为空");
        try {
            GuardDecision decision = checkNodeBeforeComplete(event);
            return decision == null ? GuardDecision.allow() : decision;
        } catch (RuntimeException ex) {
            return GuardDecision.deny(ex.getMessage());
        }
    }

    // ==================== 可选钩子（子类按需覆写） ====================

    /**
     * 默认回调地址（当 {@link StartContext#callbackUrl()} 为空时使用，返回 {@code null} 表示沿用应用授权默认回调）。
     */
    protected String defaultCallbackUrl(T biz, StartContext<T> ctx) {
        return null;
    }

    /**
     * 默认发起幂等键（默认 {@code processKey:businessKey}）。
     */
    protected String buildIdemKey(T biz, StartContext<T> ctx) {
        return processKey() + ":" + businessKeyOf(biz);
    }

    /**
     * 发起时按节点 key 预设处理人（选填）。
     */
    protected Map<String, Object> buildNodeAssignees(T biz, StartContext<T> ctx) {
        return Map.of();
    }

    /**
     * 发起前钩子：可做业务状态校验、单据草稿入库等。
     */
    protected void beforeStart(T biz, StartContext<T> ctx) {
    }

    /**
     * 发起后钩子：可回写 {@code processInstanceId}、更新单据状态为审批中等。
     */
    protected void afterStart(T biz, WorkflowExecutionResult result, StartContext<T> ctx) {
    }

    /**
     * 发起失败补偿钩子（调用完成后仍会向上抛出原异常）。
     */
    protected void onStartError(T biz, StartContext<T> ctx, RuntimeException ex) {
    }

    /**
     * 办理前钩子（{@code decision} 在 {@code approve} 为 {@code true}，{@code reject} 为 {@code false}，{@code complete} 为 {@code null}）。
     */
    protected void beforeComplete(CompleteContext ctx, Boolean decision) {
    }

    /**
     * 节点级办理前钩子（当 {@link CompleteContext#nodeKey()} 非空时触发，适合业务端同步前置校验，抛出异常即可阻止调用引擎）。
     */
    protected void beforeNodeComplete(String nodeKey, CompleteContext ctx, Boolean decision) {
    }

    /**
     * 办理时额外注入的变量。
     */
    protected Map<String, Object> buildCompleteVariables(CompleteContext ctx, Boolean decision) {
        return Map.of();
    }

    /**
     * 动态决定下一节点处理人列表（当 {@link CompleteContext#nextAssignees()} 为空时生效）。
     */
    protected List<String> resolveNextAssignees(CompleteContext ctx, Boolean decision) {
        return null;
    }

    /**
     * 动态按后续节点 key 指定处理人映射（与 {@link CompleteContext#nextNodeAssignees()} 合并）。
     */
    protected Map<String, Object> resolveNextNodeAssignees(CompleteContext ctx, Boolean decision) {
        return null;
    }

    /**
     * 办理后钩子。
     */
    protected void afterComplete(CompleteContext ctx, Boolean decision) {
    }

    /**
     * 办理失败补偿钩子（调用完成后仍会向上抛出原异常）。
     */
    protected void onCompleteError(CompleteContext ctx, Boolean decision, RuntimeException ex) {
    }

    protected void beforeReturn(ReturnContext ctx) {
    }

    protected void afterReturn(ReturnContext ctx) {
    }

    protected void beforeWithdraw(String processInstanceId, String operator) {
    }

    protected void afterWithdraw(String processInstanceId, String operator) {
    }

    protected void beforeTransfer(TransferContext ctx) {
    }

    protected void afterTransfer(TransferContext ctx) {
    }

    protected void beforeDelegate(DelegateContext ctx) {
    }

    protected void afterDelegate(DelegateContext ctx) {
    }

    protected void beforeResolve(String taskId, String operator) {
    }

    protected void afterResolve(String taskId, String operator) {
    }

    protected void beforeSign(SignContext ctx) {
    }

    protected void afterSign(SignContext ctx, List<Map<String, Object>> records) {
    }

    protected void beforeCc(CcContext ctx) {
    }

    protected void afterCc(CcContext ctx, int notifiedCount) {
    }

    /**
     * 办结回调幂等判定钩子。
     * <p>
     * 子类可查询业务单据是否已处于终态（如 {@code APPROVED} / {@code REJECTED} / {@code COMPLETED}），
     * 返回 {@code true} 时将直接跳过 {@link #onApproved} / {@link #onRejected} / {@link #onCompleted}，避免重复回写或重复发奖/入库。
     */
    protected boolean isCallbackProcessed(CallbackEvent event) {
        return false;
    }

    /**
     * 办结且 {@code approved == true} 时触发。
     */
    protected void onApproved(CallbackEvent event) {
    }

    /**
     * 办结且 {@code approved == false} 时触发。
     */
    protected void onRejected(CallbackEvent event) {
    }

    /**
     * 流程办结统一收尾钩子（无论通过、驳回或无布尔审批结论均会触发）。
     */
    protected void onCompleted(CallbackEvent event) {
    }

    /**
     * 收到催办 / 退回 / 撤回 / 加签 / 抄送通知回调时触发。
     */
    protected void onNotify(NotifyEvent event) {
    }

    /**
     * 流程流转到达某个 UserTask 节点时触发（对应引擎推送的 {@code task.created} 回调）。
     * <p>
     * 子类可按 {@code event.nodeKey()} 感知流程已到达指定节点，例如更新业务单据当前审批环节、触发其他业务系统的前置任务等。
     */
    protected void onNodeEntered(TaskEvent event) {
    }

    /**
     * 节点办理前同步门禁钩子（对应引擎同步请求的 {@code task.before_complete} 回调，同时拦截 SDK 与 Admin 后台点击办理）。
     * <p>
     * 子类可按 {@code event.nodeKey()} 与 {@code event.isApproved()} 调用其他业务校验前置事项是否完成；
     * 未完成时返回 {@link GuardDecision#deny(String)}（或直接抛异常），引擎将回滚事务并把原因提示给操作人。
     */
    protected GuardDecision checkNodeBeforeComplete(TaskGuardEvent event) {
        return GuardDecision.allow();
    }

    // ==================== 锁键生成（可覆写） ====================

    protected String lockKeyForStart(String businessKey) {
        return "fk:start:" + processKey() + ":" + businessKey;
    }

    protected String lockKeyForTask(String taskId) {
        return "fk:task:" + taskId;
    }

    protected String lockKeyForInstance(String processInstanceId) {
        return "fk:inst:" + processInstanceId;
    }

    protected String lockKeyForCallback(CallbackEvent event) {
        String id = firstNonBlank(event.businessKey(), event.processInstanceId());
        return "fk:cb:" + processKey() + ":" + (id == null ? "unknown" : id);
    }

    // ==================== 内部工具 ====================

    private void acquireLock(String lockKey) {
        if (!lock().tryLock(lockKey)) {
            throw new FlowkitOpenException(409, "并发锁获取失败，请稍后重试: " + lockKey);
        }
    }

    private static String requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value.trim();
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a.trim();
        if (b != null && !b.isBlank()) return b.trim();
        return null;
    }
}
