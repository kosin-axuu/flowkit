# axuu-flowkit-open-client

零引擎依赖、零 Spring 依赖、零管理端依赖的 FlowKit 开放接口 Java 17 SDK。  
仅依赖 `jackson-databind` 与 JDK 17 内置 `java.net.http.HttpClient`，同时兼容 **Flowable（`:10082`）** 与 **Camunda（`:10081`）** 单引擎直调。

> **分支兼容提示**：`master` 分支最低要求 JDK 17（使用 `java.net.http.HttpClient` 与 Java 17 `record`）；如外部业务系统运行在 JDK 8 环境，请切换至 `main` 分支构建 JDK 8+ 兼容版本。

---

## 1. 职责边界

- **纯 HTTP 协议封装**：不引入 Spring、MyBatis 或任何 Camunda / Flowable 引擎 JAR，可直接嵌入任意 Java 应用或定时任务脚本；
- **单引擎无感切换**：底层对接完全对称的 `/api/open/**` 与 `/api/open/admin/**` 契约，只需更换 `baseUrl`（`:10081` 或 `:10082`）即可无缝切换底层流程引擎；
- **线程安全设计**：客户端实例内置连接池与只读配置，推荐注册为单例复用，每次调用显式传入业务操作人 `operator`。

---

## 2. 包结构与类职责说明

源码分为两个包：

- **基础客户端包 `cn.axuu.flowkit.open.client`**（5 个类）：

| 类名 | 职责与作用 |
|---|---|
| `FlowkitOpenClient` | **业务侧开放接口主客户端**（线程安全，Builder 构建）：封装免登录接入申请/状态查询（`submitApply` / `getApplyStatus`）以及需授权码鉴权的全部实例与任务操作（幂等发起、按单号查实例/任务、轨迹、变量读写、撤回、抄送、待办/已办、认领/取消认领、办理、可退回节点、退回、转办、委派/归还、催办、前后加签/减签）。内置 `withAuth(authCode, client)` 支持多租户复用底层 `HttpClient` 连接池动态切换授权码。 |
| `FlowkitOpenAdminClient` | **运维/管理侧 HMAC-SHA256 客户端**：直调目标引擎 `/api/open/admin/**`，自动生成 `X-FK-Timestamp` 与 `X-FK-Signature` 签名头；适用于无 `axuu-flowkit-admin` 的单引擎独立部署或自动化运维脚本，覆盖审批流绑定、申请查询/交付/吊销/重试回调、审计日志、实例取消与回调重试、Scope 列表，以及带可选 `tenantId` 的原生 BPMN 部署（`deploy`）。 |
| `OpenModels` | **强类型请求与响应 DTO 集合**（13 个 Java 17 `record`，与引擎端 `OpenRequests` 字段完全一致，均带 `@JsonIgnoreProperties(ignoreUnknown = true)`）：<br>- 请求体：`AccessApplyReq`、`StartInstanceReq`、`CompleteTaskReq`、`ReturnTaskReq`、`SignTaskReq`、`CcReq`<br>- 响应体：`ApplyResult`、`ApplyStatus`、`StartResult`、`CurrentNode`、`InstanceInfo`、`ReturnableNode`、`DeployResult` |
| `OpenScopes` | **常量类**：集中声明 13 项可申请动作 Scope（`INSTANCE_*`、`TASK_*`、`ALL_ACTIONS`）、调用端类型（`CLIENT_WEB` / `CLIENT_APP` / `CLIENT_SERVER`）与环境标识（`ENV_DEV` / `ENV_TEST` / `ENV_PROD`）。 |
| `FlowkitOpenException` | **统一运行时异常**：封装服务端返回的 HTTP 状态码（`getHttpStatus()`，网络或本地序列化异常为 `0`）与可读错误信息（自动解析引擎 `ApiResponse.error`）。 |

- **流程全生命周期模板框架 `cn.axuu.flowkit.open.client.workflow`**（5 个类，可选引入，纯 Java 零 Spring 依赖）：

| 类名 | 职责与作用 |
|---|---|
| `AbstractWorkflowHandler<T>` | **模板方法抽象基类**：固化「加锁 → 前置钩子 → 调引擎 SDK → 后置钩子 → 异常补偿 → 解锁」的标准骨架（`final` 方法覆盖 `start` / `approve` / `reject` / `complete` / `returnTask` / `withdraw` / `transfer` / `delegate` / `resolve` / `sign` / `cc` 及办结/通知回调）；子类只需实现 `processKey()`、`businessKeyOf(T)`、`buildStartVariables(T, StartContext)` 三个必填方法，按需覆写生命周期与幂等钩子（`beforeStart`、`afterStart`、`onStartError`、`resolveNextAssignees`、`isCallbackProcessed`、`onApproved`、`onRejected`、`onCompleted`、`onNotify` 等）。 |
| `WorkflowCallbackDispatcher` | **统一回调分发器**：按 `processKey()` 注册全部 `AbstractWorkflowHandler<?>`，单回调入口只需调用 `dispatcher.dispatchToMap(body)` 即可自动按 `event`（`process.completed` / `process.notify`）与 `processKey` 路由并执行并发锁与幂等判定。 |
| `WorkflowLock` | **可选并发锁 SPI**：定义 `tryLock(String key)` / `unlock(String key)`，默认 `WorkflowLock.NOOP` 无锁直通，接入方可基于 Redis / Redisson / 数据库锁自行实现并注入。 |
| `WorkflowContexts` | **上下文与回调事件 DTO 集合**：包含 `StartContext<T>`、`CompleteContext`、`ReturnContext`、`TransferContext`、`DelegateContext`、`SignContext`、`CcContext`、`CallbackEvent`、`NotifyEvent`。 |
| `WorkflowExecutionResult` | **发起结果包装**：封装 `engine` / `tenantId` / `processKey` / `businessKey` / `processInstanceId` / `definitionId` 与原始 `StartResult`。 |

---

## 3. 坐标与本地安装

在仓库根目录发布到本地 Maven 仓库（`~/.m2`）：

```bash
./gradlew :axuu-flowkit-open-client:publishToMavenLocal
# Windows: .\gradlew.bat :axuu-flowkit-open-client:publishToMavenLocal
```

Gradle：

```groovy
implementation 'cn.axuu.flowkit:axuu-flowkit-open-client:1.0.0'
```

Maven：

```xml
<dependency>
    <groupId>cn.axuu.flowkit</groupId>
    <artifactId>axuu-flowkit-open-client</artifactId>
    <version>1.0.0</version>
</dependency>
```

---

## 4. 配置项（构造参数说明）

本 SDK 不依赖 Spring 配置文件，全部参数通过代码显式注入：

| 参数 | 适用类 | 默认值 | 说明 |
|---|---|---|---|
| `baseUrl` | 两者 | 必填 | 目标单引擎根地址（如 `http://localhost:10082` 或 `http://localhost:10081`，不含 `/api/open`） |
| `authCode` | `FlowkitOpenClient` | 可空（仅申请时） | 授权码（`fk_<8位前缀>_<密钥>`），写入 `X-FK-App` 请求头 |
| `client` | `FlowkitOpenClient` | `server` | 调用端标识（`web` / `app` / `server`），写入 `X-FK-Client` 请求头 |
| `secret` | `FlowkitOpenAdminClient` | 必填 | 与目标引擎一致的 HMAC 密钥（取引擎 `flowkit.open.admin-secret` 或 `flowkit.bridge.hook-secret`） |
| `connectTimeout` / `readTimeout` | 两者 | `5s` / `15s` | 连接与读取超时时间 |
| `objectMapper` | 两者 | 内置默认实例 | 可注入宿主系统已有的 Jackson `ObjectMapper` |

---

## 5. 快速上手

```java
import cn.axuu.flowkit.open.client.*;
import cn.axuu.flowkit.open.client.OpenModels.*;
import java.util.Map;

FlowkitOpenClient client = FlowkitOpenClient.builder()
        .baseUrl("http://localhost:10082") // Flowable (:10082) 或 Camunda (:10081)
        .authCode("fk_xxxxxxxx_yyyyyyyy")
        .client(OpenScopes.CLIENT_SERVER)
        .build();

// 1. 发起流程（带幂等键）
StartResult started = client.startInstance("zhang",
        new StartInstanceReq("leave", "LEAVE-1001", Map.of("days", 3)),
        "crm-leave-1001");

// 2. 查待办并办理
var todos = client.todoTasks("boss", "LEAVE-1001");
String taskId = String.valueOf(todos.get(0).get("taskId"));
client.completeTask("boss", taskId, new CompleteTaskReq("同意", Map.of("approved", true)));
```

### 多租户 / 多授权码复用

`FlowkitOpenClient` 线程安全，建议在业务系统中注册为单例 Bean，每次调用显式传入当前业务操作人 `operator`。如需按租户或业务线动态切换授权码，可调用 `client.withAuth(authCode, OpenScopes.CLIENT_WEB)` 复用底层 `HttpClient` 连接池。

---

## 6. 流程全生命周期模板框架（推荐）

业务方可通过继承 `AbstractWorkflowHandler<T>` 将每类审批单据的**发起、办理、退回、撤回、转办、委派、加签、抄送、办结回调与通知回调**统一收口到一个处理器类中，并借助 `WorkflowLock` 与 `isCallbackProcessed` 获得并发锁保护和回调幂等保障：

```java
public class LeaveWorkflowHandler extends AbstractWorkflowHandler<LeaveOrder> {
    public LeaveWorkflowHandler(FlowkitOpenClient client, WorkflowLock lock) {
        super(client, lock); // 无分布式锁需求时可直接 super(client)
    }

    @Override public String processKey() { return "biz_leave"; }
    @Override protected String businessKeyOf(LeaveOrder biz) { return biz.getBizNo(); }

    @Override
    protected Map<String, Object> buildStartVariables(LeaveOrder biz, StartContext<LeaveOrder> ctx) {
        return Map.of("days", biz.getDays(), "reason", biz.getReason());
    }

    @Override protected void beforeStart(LeaveOrder biz, StartContext<LeaveOrder> ctx) { /* 校验并落库 */ }
    @Override protected void afterStart(LeaveOrder biz, WorkflowExecutionResult res, StartContext<LeaveOrder> ctx) { /* 回写 processInstanceId */ }
    @Override protected void onStartError(LeaveOrder biz, StartContext<LeaveOrder> ctx, RuntimeException ex) { /* 异常补偿 */ }
    @Override protected boolean isCallbackProcessed(CallbackEvent e) { /* 查询单据是否已终态，防重入 */ return false; }
    @Override protected void onApproved(CallbackEvent e) { /* 审批通过业务动作 */ }
    @Override protected void onRejected(CallbackEvent e) { /* 审批驳回业务动作 */ }
    @Override protected void onNodeEntered(TaskEvent e) { /* 流程到达指定节点（task.created）时触发外部业务 */ }
    @Override protected GuardDecision checkNodeBeforeComplete(TaskGuardEvent e) {
        // 指定节点点击同意前校验前置业务是否完成（同时拦截业务端 SDK 与 Admin 后台点击审批）
        if ("node_c".equals(e.nodeKey()) && e.isApproved() && !isReady(e.businessKey())) {
            return GuardDecision.deny("前置事项尚未完成，暂不能审批通过");
        }
        return GuardDecision.allow();
    }
}
```

统一回调入口只需一行分发（完整示例见 `axuu-flowkit-example` 中的 `InitiationWorkflowHandler` 与 `OpenCallbackController`）：

```java
WorkflowCallbackDispatcher dispatcher = new WorkflowCallbackDispatcher(handlers);

@PostMapping("/api/biz/hooks/flowkit")
public Map<String, Object> onHook(@RequestBody Map<String, Object> body) {
    return dispatcher.dispatchToMap(body);
}
```
