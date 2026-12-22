# flowable-common

Flowable 引擎侧**零引擎依赖**的公共基础契约库，供 `flowable-tour`、`flowable-open` 与 `flowable-boot` 共同引用。严格遵循 [ADR-0005](../../docs/adr/0005-two-isolated-engine-apps-in-one-agg-repo.md)，与 `camunda-common` 完全隔离、互不依赖。

---

## 1. 职责边界

- **只放纯基础契约**：统一 REST 响应体、业务异常、全局异常处理、常量表与内存环形审计日志；
- **严禁引入**：不依赖 Flowable 引擎 API、不依赖数据库/MyBatis、不含具体业务领域模型。

---

## 2. 包结构与类职责说明

源码位于 `cn.axuu.flowkit.flowable.common`：

| 类名 | 职责与作用 |
|---|---|
| `ApiResponse` | 统一 REST 返回包装 `{ ok, data, error }`，提供 `ok(...)` 与 `fail(...)` 静态工厂，保障接口返回结构一致。 |
| `BizException` | 业务校验失败与可控拒绝的运行时异常，由全局异常处理器映射为 HTTP 400 返回调用方。 |
| `Constants` | Flowable 侧常量集中定义（`f*` 巡展流程 Key、变量名、消息/信号名、租户常量等），避免魔法字符串。 |
| `GlobalExceptionHandler` | Spring MVC 全局异常处理器（`@RestControllerAdvice`）：将 `BizException` 映射为 HTTP 400、兜底异常映射为 HTTP 500（`/api/open/**` 由更高优先级的 `OpenExceptionHandler` 优先接管）。 |
| `InMemoryAudit` | 线程安全的内存环形审计日志（供 `flowable-tour` 的执行/任务监听器与全局事件监听器写入事件记录，供巡展接口查询，不落库）。 |

---

## 3. 配置说明

本模块为纯库模块，无独立配置项，不依赖外部中间件或数据库。
