# camunda-common

Camunda 引擎侧**零引擎依赖**的公共基础契约库，供 `camunda-tour`、`camunda-open` 与 `camunda-boot` 共同引用。严格遵循 [ADR-0005](../../docs/adr/0005-two-isolated-engine-apps-in-one-agg-repo.md)，与 `flowable-common` 互相独立、零代码共享。

---

## 1. 职责边界

- **只放纯基础契约**：统一 REST 响应体、业务异常、全局异常处理、常量表与内存环形审计日志；
- **严禁引入**：不依赖 Camunda 引擎 API、不依赖数据库/MyBatis、不含具体业务领域模型。

---

## 2. 包结构与类职责说明

源码位于 `cn.axuu.flowkit.camunda.common`：

| 类名 | 职责与作用 |
|---|---|
| `ApiResponse` | 统一 REST 返回包装 `{ ok, data, error }`，提供 `ok(...)` 与 `fail(...)` 静态工厂，保障引擎所有自定义接口返回格式一致。 |
| `BizException` | 业务校验失败与可控拒绝的运行时异常，由全局异常处理器转换为 HTTP 400 并直接返回错误消息给调用方。 |
| `Constants` | Camunda 侧常量集中定义（流程 Key、变量名、消息/信号名、租户演示编码等），避免 `camunda-tour` 等模块散落魔法字符串。 |
| `GlobalExceptionHandler` | Spring MVC 全局异常处理器（`@RestControllerAdvice`）：将 `BizException` 映射为 HTTP 400、兜底未捕获异常为 HTTP 500，统一包装为 `ApiResponse`（`/api/open/**` 由更高优先级的 `OpenExceptionHandler` 优先接管）。 |
| `InMemoryAudit` | 线程安全的内存环形审计缓冲区（供 `camunda-tour` 的执行监听器、任务监听器与全局事件监听器写入事件轨迹，由巡展接口读取展示，不落数据库）。 |

---

## 3. 配置说明

本模块为纯库模块，无独立配置项，不依赖外部中间件或数据库。
