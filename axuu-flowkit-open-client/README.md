# axuu-flowkit-open-client

零引擎依赖、零 Spring 依赖、零管理端依赖的 FlowKit 开放接口 Java SDK（**兼容 JDK 8 / 11 / 17 / 21**）。  
仅依赖 `jackson-databind` 与 JDK 原生 `HttpURLConnection`，同时兼容 **Flowable（`:8082`）** 与 **Camunda（`:8081`）** 单引擎直调。

## 坐标与本地安装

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

## 核心类

- `FlowkitOpenClient`：面向业务系统的开放接口客户端，覆盖免登录申请/查状态与全套实例、任务运行接口（发起、按 `businessKey` 查询、待办/已办、认领、办理、可退回节点、退回、撤回、转办、委派/归还、前后加签/减签、催办、抄送、变量读写、轨迹查询）。
- `FlowkitOpenAdminClient`：面向运维/管理脚本的 HMAC-SHA256 客户端，覆盖 `/api/open/admin/**`（绑定审批流、申请管理、授权码吊销/确认交付、回调重发、审计查询以及带可选 `tenantId` 的原生 BPMN 部署）。
- `OpenModels` / `OpenScopes` / `FlowkitOpenException`：兼容 JDK 8+ 的强类型不可变请求/响应 DTO（同时支持 `getXxx()` 与 record 风格同名访问器）、Scope/调用端/环境常量与统一异常封装。

## 快速上手

```java
import cn.axuu.flowkit.open.client.*;
import cn.axuu.flowkit.open.client.OpenModels.*;
import java.util.Collections;
import java.util.List;
import java.util.Map;

FlowkitOpenClient client = FlowkitOpenClient.builder()
        .baseUrl("http://localhost:8082") // Flowable (:8082) 或 Camunda (:8081)
        .authCode("fk_xxxxxxxx_yyyyyyyy")
        .client(OpenScopes.CLIENT_SERVER)
        .build();

// 1. 发起流程（带幂等键）
StartResult started = client.startInstance("zhang",
        new StartInstanceReq("leave", "LEAVE-1001", Collections.<String, Object>singletonMap("days", 3)),
        "crm-leave-1001");

// 2. 查待办并办理
List<Map<String, Object>> todos = client.todoTasks("boss", "LEAVE-1001");
String taskId = String.valueOf(todos.get(0).get("taskId"));
client.completeTask("boss", taskId, new CompleteTaskReq("同意", Collections.<String, Object>singletonMap("approved", true)));
```

### 多租户 / 多授权码复用

`FlowkitOpenClient` 线程安全，建议在业务系统中注册为单例 Bean，每次调用显式传入当前业务操作人 `operator`。如需按租户或业务线动态切换授权码，可调用 `client.withAuth(authCode, OpenScopes.CLIENT_WEB)` 复用配置与 `ObjectMapper`。
