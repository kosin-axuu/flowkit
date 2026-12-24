package cn.axuu.flowkit.open.client.workflow;

import cn.axuu.flowkit.open.client.FlowkitOpenClient;
import cn.axuu.flowkit.open.client.FlowkitOpenException;
import cn.axuu.flowkit.open.client.OpenScopes;
import cn.axuu.flowkit.open.client.workflow.WorkflowCallbackDispatcher.DispatchResult;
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
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class WorkflowFrameworkTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static HttpServer server;
    private static String baseUrl;
    private static final List<RecordedRequest> RECORDED = new CopyOnWriteArrayList<>();
    private static final AtomicBoolean FAIL_NEXT_START = new AtomicBoolean(false);

    record RecordedRequest(String method, String path, Map<String, String> headers, Map<String, Object> body) {
    }

    record DemoLeave(String bizNo, int days, String reason) {
    }

    static class RecordingLock implements WorkflowLock {
        final List<String> acquired = new ArrayList<>();
        final List<String> released = new ArrayList<>();
        final Set<String> active = new HashSet<>();
        boolean rejectNext = false;

        @Override
        public boolean tryLock(String key) {
            if (rejectNext || !active.add(key)) {
                return false;
            }
            acquired.add(key);
            return true;
        }

        @Override
        public void unlock(String key) {
            active.remove(key);
            released.add(key);
        }
    }

    static class DemoLeaveHandler extends AbstractWorkflowHandler<DemoLeave> {
        final List<String> trace = new ArrayList<>();
        final Set<String> processedCallbacks = new HashSet<>();
        String lastStartedPid;
        String lastErrorMessage;
        NotifyEvent lastNotify;
        TaskEvent lastTaskEntered;
        boolean nodeCReady = false;

        DemoLeaveHandler(FlowkitOpenClient client, WorkflowLock lock) {
            super(client, lock);
        }

        @Override
        public String processKey() {
            return "biz_leave";
        }

        @Override
        protected String businessKeyOf(DemoLeave biz) {
            return biz.bizNo();
        }

        @Override
        protected Map<String, Object> buildStartVariables(DemoLeave biz, StartContext<DemoLeave> ctx) {
            return Map.of("days", biz.days(), "reason", biz.reason());
        }

        @Override
        protected String defaultCallbackUrl(DemoLeave biz, StartContext<DemoLeave> ctx) {
            return "http://biz.local/hooks/flowkit";
        }

        @Override
        protected Map<String, Object> buildNodeAssignees(DemoLeave biz, StartContext<DemoLeave> ctx) {
            return Map.of("dept_approve", "manager_a");
        }

        @Override
        protected void beforeStart(DemoLeave biz, StartContext<DemoLeave> ctx) {
            trace.add("beforeStart:" + biz.bizNo());
        }

        @Override
        protected void afterStart(DemoLeave biz, WorkflowExecutionResult result, StartContext<DemoLeave> ctx) {
            lastStartedPid = result.processInstanceId();
            trace.add("afterStart:" + result.processInstanceId());
        }

        @Override
        protected void onStartError(DemoLeave biz, StartContext<DemoLeave> ctx, RuntimeException ex) {
            lastErrorMessage = ex.getMessage();
            trace.add("onStartError:" + biz.bizNo());
        }

        @Override
        protected void beforeComplete(CompleteContext ctx, Boolean decision) {
            trace.add("beforeComplete:" + decision);
        }

        @Override
        protected List<String> resolveNextAssignees(CompleteContext ctx, Boolean decision) {
            return Boolean.TRUE.equals(decision) ? List.of("hr_boss") : null;
        }

        @Override
        protected void afterComplete(CompleteContext ctx, Boolean decision) {
            trace.add("afterComplete:" + decision);
        }

        @Override
        protected void beforeReturn(ReturnContext ctx) {
            trace.add("beforeReturn:" + ctx.toKey());
        }

        @Override
        protected void afterReturn(ReturnContext ctx) {
            trace.add("afterReturn:" + ctx.toKey());
        }

        @Override
        protected void beforeWithdraw(String processInstanceId, String operator) {
            trace.add("beforeWithdraw:" + processInstanceId);
        }

        @Override
        protected void afterWithdraw(String processInstanceId, String operator) {
            trace.add("afterWithdraw:" + processInstanceId);
        }

        @Override
        protected void beforeTransfer(TransferContext ctx) {
            trace.add("beforeTransfer:" + ctx.toUser());
        }

        @Override
        protected void afterTransfer(TransferContext ctx) {
            trace.add("afterTransfer:" + ctx.toUser());
        }

        @Override
        protected void beforeDelegate(DelegateContext ctx) {
            trace.add("beforeDelegate:" + ctx.toUser());
        }

        @Override
        protected void afterDelegate(DelegateContext ctx) {
            trace.add("afterDelegate:" + ctx.toUser());
        }

        @Override
        protected void beforeSign(SignContext ctx) {
            trace.add("beforeSign:" + ctx.type());
        }

        @Override
        protected void afterSign(SignContext ctx, List<Map<String, Object>> records) {
            trace.add("afterSign:" + records.size());
        }

        @Override
        protected void beforeCc(CcContext ctx) {
            trace.add("beforeCc:" + ctx.users().size());
        }

        @Override
        protected void afterCc(CcContext ctx, int notifiedCount) {
            trace.add("afterCc:" + notifiedCount);
        }

        @Override
        protected boolean isCallbackProcessed(CallbackEvent event) {
            return processedCallbacks.contains(event.businessKey());
        }

        @Override
        protected void onApproved(CallbackEvent event) {
            trace.add("onApproved:" + event.businessKey());
        }

        @Override
        protected void onRejected(CallbackEvent event) {
            trace.add("onRejected:" + event.businessKey());
        }

        @Override
        protected void onCompleted(CallbackEvent event) {
            processedCallbacks.add(event.businessKey());
            trace.add("onCompleted:" + event.finalStatus());
        }

        @Override
        protected void onNotify(NotifyEvent event) {
            lastNotify = event;
            trace.add("onNotify:" + event.notifyType());
        }

        @Override
        protected void onNodeEntered(TaskEvent event) {
            lastTaskEntered = event;
            trace.add("onNodeEntered:" + event.nodeKey());
        }

        @Override
        protected GuardDecision checkNodeBeforeComplete(TaskGuardEvent event) {
            if ("node_c".equals(event.nodeKey()) && event.isApproved() && !nodeCReady) {
                return GuardDecision.deny("前置事项尚未完成，节点 C 暂不能同意");
            }
            return GuardDecision.allow();
        }

        @Override
        protected void beforeNodeComplete(String nodeKey, CompleteContext ctx, Boolean decision) {
            if ("node_c".equals(nodeKey) && Boolean.TRUE.equals(decision) && !nodeCReady) {
                throw new IllegalStateException("本地节点门禁拦截: " + ctx.businessKey());
            }
        }
    }

    @BeforeAll
    static void startMockServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/open/", WorkflowFrameworkTest::handleMock);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterAll
    static void stopMockServer() {
        if (server != null) server.stop(0);
    }

    @BeforeEach
    void resetState() {
        RECORDED.clear();
        FAIL_NEXT_START.set(false);
    }

    private static void handleMock(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();
        String rawBody = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, Object> parsed = rawBody.isBlank()
                ? Map.of()
                : JSON.readValue(rawBody, new TypeReference<>() {});
        Map<String, String> headers = new LinkedHashMap<>();
        ex.getRequestHeaders().forEach((k, v) -> headers.put(k.toLowerCase(), String.join(",", v)));
        RECORDED.add(new RecordedRequest(method, path, headers, parsed));

        int status = 200;
        Object resp;
        if ("/api/open/instances/start".equals(path)) {
            if (FAIL_NEXT_START.getAndSet(false)) {
                status = 500;
                resp = Map.of("ok", false, "error", "模拟引擎发起异常");
            } else {
                resp = Map.of("ok", true, "data", Map.of(
                        "engine", "camunda",
                        "tenantId", "",
                        "processKey", parsed.getOrDefault("processKey", ""),
                        "businessKey", parsed.getOrDefault("businessKey", ""),
                        "processInstanceId", "pid-10001",
                        "definitionId", "biz_leave:1:def"
                ));
            }
        } else if (path.endsWith("/sign")) {
            resp = Map.of("ok", true, "data", List.of(Map.of("subTaskId", "sub-1", "assignee", "wang")));
        } else if (path.endsWith("/cc")) {
            resp = Map.of("ok", true, "data", 2);
        } else {
            resp = Map.of("ok", true, "data", Map.of());
        }

        byte[] bytes = JSON.writeValueAsBytes(resp);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private FlowkitOpenClient newClient() {
        return FlowkitOpenClient.builder()
                .baseUrl(baseUrl)
                .authCode("fk_test_secret")
                .client(OpenScopes.CLIENT_SERVER)
                .build();
    }

    @Test
    void startLifecycleAndLockRelease() {
        RecordingLock lock = new RecordingLock();
        DemoLeaveHandler handler = new DemoLeaveHandler(newClient(), lock);
        DemoLeave leave = new DemoLeave("LEAVE-001", 3, "年假");

        WorkflowExecutionResult res = handler.start(leave, "zhang");

        assertEquals("pid-10001", res.processInstanceId());
        assertEquals("pid-10001", handler.lastStartedPid);
        assertEquals(List.of("beforeStart:LEAVE-001", "afterStart:pid-10001"), handler.trace);
        assertEquals(List.of("fk:start:biz_leave:LEAVE-001"), lock.acquired);
        assertEquals(List.of("fk:start:biz_leave:LEAVE-001"), lock.released);
        assertTrue(lock.active.isEmpty());

        assertEquals(1, RECORDED.size());
        RecordedRequest req = RECORDED.get(0);
        assertEquals("zhang", req.headers().get("x-fk-operator"));
        assertEquals("biz_leave:LEAVE-001", req.headers().get("idempotency-key"));
        assertEquals("biz_leave", req.body().get("processKey"));
        assertEquals("LEAVE-001", req.body().get("businessKey"));
        assertEquals("http://biz.local/hooks/flowkit", req.body().get("callbackUrl"));
        assertEquals(Map.of("dept_approve", "manager_a"), req.body().get("nodeAssignees"));
    }

    @Test
    void startErrorInvokesCompensationAndReleasesLock() {
        RecordingLock lock = new RecordingLock();
        DemoLeaveHandler handler = new DemoLeaveHandler(newClient(), lock);
        FAIL_NEXT_START.set(true);

        FlowkitOpenException ex = assertThrows(FlowkitOpenException.class,
                () -> handler.start(new DemoLeave("LEAVE-ERR", 2, "事假"), "zhang"));

        assertEquals(500, ex.getHttpStatus());
        assertEquals("模拟引擎发起异常", handler.lastErrorMessage);
        assertEquals(List.of("beforeStart:LEAVE-ERR", "onStartError:LEAVE-ERR"), handler.trace);
        assertTrue(lock.active.isEmpty());
        assertEquals(List.of("fk:start:biz_leave:LEAVE-ERR"), lock.released);
    }

    @Test
    void lockConflictThrows409() {
        RecordingLock lock = new RecordingLock();
        lock.rejectNext = true;
        DemoLeaveHandler handler = new DemoLeaveHandler(newClient(), lock);

        FlowkitOpenException ex = assertThrows(FlowkitOpenException.class,
                () -> handler.start(new DemoLeave("LEAVE-LOCK", 1, "病假"), "zhang"));
        assertEquals(409, ex.getHttpStatus());
        assertTrue(RECORDED.isEmpty());
    }

    @Test
    void approveRejectAndTaskOperations() {
        RecordingLock lock = new RecordingLock();
        DemoLeaveHandler handler = new DemoLeaveHandler(newClient(), lock);

        handler.approve("task-1", "manager_a", "同意请假");
        handler.reject("task-2", "hr_boss", "排班冲突");
        handler.returnTask(ReturnContext.of("task-3", "hr_boss", "dept_approve", "补充证明"));
        handler.withdraw("pid-10001", "zhang");
        handler.transfer(TransferContext.of("task-4", "manager_a", "manager_b"));
        handler.delegate(DelegateContext.of("task-5", "manager_a", "assistant"));
        List<Map<String, Object>> signs = handler.sign(SignContext.before("task-6", "manager_a", List.of("wang"), "会签"));
        int ccCount = handler.cc(CcContext.of("pid-10001", "zhang", List.of("hr1", "hr2"), "知会"));

        assertEquals(1, signs.size());
        assertEquals(2, ccCount);
        assertTrue(lock.active.isEmpty());

        // 验证 approve 注入 approved=true 与 resolveNextAssignees=["hr_boss"]
        RecordedRequest approveReq = RECORDED.get(0);
        assertEquals("/api/open/tasks/task-1/complete", approveReq.path());
        assertEquals(Map.of("approved", true), approveReq.body().get("variables"));
        assertEquals(List.of("hr_boss"), approveReq.body().get("nextAssignees"));

        // 验证 reject 注入 approved=false 且不注入 nextAssignees
        RecordedRequest rejectReq = RECORDED.get(1);
        assertEquals("/api/open/tasks/task-2/complete", rejectReq.path());
        assertEquals(Map.of("approved", false), rejectReq.body().get("variables"));
        assertNull(rejectReq.body().get("nextAssignees"));
    }

    @Test
    void callbackDispatcherRoutingIdempotencyAndNotify() {
        RecordingLock lock = new RecordingLock();
        DemoLeaveHandler handler = new DemoLeaveHandler(newClient(), lock);
        WorkflowCallbackDispatcher dispatcher = new WorkflowCallbackDispatcher(handler);

        Map<String, Object> approvedBody = Map.of(
                "event", "process.completed",
                "engine", "camunda",
                "processKey", "biz_leave",
                "businessKey", "LEAVE-001",
                "processInstanceId", "pid-10001",
                "approved", true
        );

        // 首次办结回调：命中并执行 onApproved + onCompleted
        DispatchResult r1 = dispatcher.dispatch(approvedBody);
        assertTrue(r1.matched());
        assertFalse(r1.duplicate());
        assertEquals("APPROVED", r1.status());
        assertEquals(List.of("onApproved:LEAVE-001", "onCompleted:APPROVED"), handler.trace);

        // 重复投递同一办结回调：被 isCallbackProcessed 拦截，不再重复触发钩子
        DispatchResult r2 = dispatcher.dispatch(approvedBody);
        assertTrue(r2.matched());
        assertTrue(r2.duplicate());
        assertEquals(2, handler.trace.size());

        // 驳回回调：新单号命中 onRejected + onCompleted
        DispatchResult r3 = dispatcher.dispatch(Map.of(
                "event", "process.completed",
                "processKey", "biz_leave",
                "businessKey", "LEAVE-002",
                "processInstanceId", "pid-10002",
                "approved", false
        ));
        assertTrue(r3.matched());
        assertFalse(r3.duplicate());
        assertEquals("REJECTED", r3.status());
        assertTrue(handler.trace.contains("onRejected:LEAVE-002"));

        // 通知回调：路由至 onNotify
        DispatchResult r4 = dispatcher.dispatch(Map.of(
                "event", "process.notify",
                "processKey", "biz_leave",
                "businessKey", "LEAVE-001",
                "notifyType", "URGE",
                "receivers", List.of("manager_a"),
                "title", "请尽快审批",
                "content", "LEAVE-001 已超时"
        ));
        assertTrue(r4.matched());
        assertEquals("URGE", r4.status());
        assertNotNull(handler.lastNotify);
        assertEquals(List.of("manager_a"), handler.lastNotify.receivers());

        // 未注册 processKey：安全忽略
        DispatchResult r5 = dispatcher.dispatch(Map.of(
                "event", "process.completed",
                "processKey", "unknown_proc",
                "businessKey", "X-1",
                "approved", true
        ));
        assertFalse(r5.matched());
        assertTrue(r5.ignored());
        assertTrue(lock.active.isEmpty());
    }

    @Test
    void nodeEnteredAndBeforeCompleteGuard() {
        RecordingLock lock = new RecordingLock();
        DemoLeaveHandler handler = new DemoLeaveHandler(newClient(), lock);
        WorkflowCallbackDispatcher dispatcher = new WorkflowCallbackDispatcher(handler);

        // 1. 节点到达回调 task.created
        DispatchResult entered = dispatcher.dispatch(Map.of(
                "event", "task.created",
                "engine", "camunda",
                "processKey", "biz_leave",
                "businessKey", "LEAVE-009",
                "processInstanceId", "pid-9",
                "taskId", "t-9",
                "nodeKey", "node_c",
                "nodeName", "财务复核",
                "assignee", "finance"
        ));
        assertTrue(entered.matched());
        assertEquals("node_c", entered.status());
        assertNotNull(handler.lastTaskEntered);
        assertEquals("finance", handler.lastTaskEntered.assignee());

        // 2. 节点 C 前置未完成 -> task.before_complete 拦截返回 allow=false
        Map<String, Object> guardBody = Map.of(
                "event", "task.before_complete",
                "engine", "camunda",
                "processKey", "biz_leave",
                "businessKey", "LEAVE-009",
                "taskId", "t-9",
                "nodeKey", "node_c",
                "approved", true
        );
        Map<String, Object> denied = dispatcher.dispatchToMap(guardBody);
        assertEquals(Boolean.FALSE, denied.get("allow"));
        assertEquals("前置事项尚未完成，节点 C 暂不能同意", denied.get("reason"));

        // 3. SDK 端带 nodeKey 调用 approve 也会被 beforeNodeComplete 同步拦截且不发 HTTP
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> handler.approve(CompleteContext.ofNode("t-9", "node_c", "LEAVE-009", "finance", "同意")));
        assertTrue(ex.getMessage().contains("LEAVE-009"));
        assertTrue(RECORDED.isEmpty());

        // 4. 前置事项完成后 -> task.before_complete 放行，SDK approve 也正常放行
        handler.nodeCReady = true;
        Map<String, Object> allowed = dispatcher.dispatchToMap(guardBody);
        assertEquals(Boolean.TRUE, allowed.get("allow"));
        assertNull(allowed.get("reason"));

        handler.approve(CompleteContext.ofNode("t-9", "node_c", "LEAVE-009", "finance", "同意"));
        assertEquals(1, RECORDED.size());

        // 5. 未注册的 processKey 收到 task.before_complete 默认放行，不误伤其他流程
        Map<String, Object> unmatched = dispatcher.dispatchToMap(Map.of(
                "event", "task.before_complete",
                "processKey", "other_proc",
                "nodeKey", "node_c",
                "approved", true
        ));
        assertEquals(Boolean.TRUE, unmatched.get("allow"));
        assertEquals(Boolean.TRUE, unmatched.get("ignored"));
    }
}
