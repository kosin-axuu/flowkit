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

源码位于 `cn.axuu.flowkit.open.client`（共 5 个类）：

| 类名 | 职责与作用 |
|---|---|
| `FlowkitOpenClient` | **业务侧开放接口主客户端**（线程安全，Builder 构建）：封装免登录接入申请/状态查询（`submitApply` / `getApplyStatus`）以及需授权码鉴权的全部实例与任务操作（幂等发起、按单号查实例/任务、轨迹、变量读写、撤回、抄送、待办/已办、认领/取消认领、办理、可退回节点、退回、转办、委派/归还、催办、前后加签/减签）。内置 `withAuth(authCode, client)` 支持多租户复用底层 `HttpClient` 连接池动态切换授权码。 |
| `FlowkitOpenAdminClient` | **运维/管理侧 HMAC-SHA256 客户端**：直调目标引擎 `/api/open/admin/**`，自动生成 `X-FK-Timestamp` 与 `X-FK-Signature` 签名头；适用于无 `axuu-flowkit-admin` 的单引擎独立部署或自动化运维脚本，覆盖审批流绑定、申请查询/交付/吊销/重试回调、审计日志、实例取消与回调重试、Scope 列表，以及带可选 `tenantId` 的原生 BPMN 部署（`deploy`）。 |
| `OpenModels` | **强类型请求与响应 DTO 集合**（13 个 Java 17 `record`，与引擎端 `OpenRequests` 字段完全一致，均带 `@JsonIgnoreProperties(ignoreUnknown = true)`）：<br>- 请求体：`AccessApplyReq`、`StartInstanceReq`、`CompleteTaskReq`、`ReturnTaskReq`、`SignTaskReq`、`CcReq`<br>- 响应体：`ApplyResult`、`ApplyStatus`、`StartResult`、`CurrentNode`、`InstanceInfo`、`ReturnableNode`、`DeployResult` |
| `OpenScopes` | **常量类**：集中声明 13 项可申请动作 Scope（`INSTANCE_*`、`TASK_*`、`ALL_ACTIONS`）、调用端类型（`CLIENT_WEB` / `CLIENT_APP` / `CLIENT_SERVER`）与环境标识（`ENV_DEV` / `ENV_TEST` / `ENV_PROD`）。 |
| `FlowkitOpenException` | **统一运行时异常**：封装服务端返回的 HTTP 状态码（`getHttpStatus()`，网络或本地序列化异常为 `0`）与可读错误信息（自动解析引擎 `ApiResponse.error`）。 |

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
