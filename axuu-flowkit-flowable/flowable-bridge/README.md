# flowable-bridge

Flowable 侧引擎反向桥接模块（[ADR-0017](../../docs/adr/0017-candidate-strategy-layered-computation.md)）：向 Flowable 引擎暴露两个极薄的通用能力 Bean，使动态派单与边界定时器超时事件经 **HMAC-SHA256 签名 HTTP** 回调 `axuu-flowkit-admin`，避免引擎反向耦合管理端数据库。

---

## 1. 职责边界

- **仅包含纯技术桥接出口**：不含任何管理端业务逻辑、不直连 `flowkit_admin` 库；
- **非阻塞容错**：通知类回调异常仅记 `WARN` 日志，不影响流程主链路流转；
- **独立部署兼容**：不部署 `axuu-flowkit-admin` 且流程未挂载 `${fkAssignListener}` / `${fkTimeoutNotifyDelegate}` 时无任何回调开销。

---

## 2. 包结构与类职责说明

源码位于 `cn.axuu.flowkit.flowable.bridge`：

| 类名 | 职责与作用 |
|---|---|
| `FkBridgeProperties` | 绑定 `flowkit.bridge.*` 配置项：`admin-base-url`（管理端基址）与 `hook-secret`（HMAC-SHA256 共享密钥）。 |
| `FkHookClient` | 引擎 → 管理端 HTTP 回调客户端：按 `hex(HMAC-SHA256(secret, "<timestamp>.<rawBody>"))` 签名并携带 `X-FK-Timestamp` / `X-FK-Signature` 请求管理端 `/api/admin/hooks/**`。 |
| `FkAssignListener` | Spring Bean `fkAssignListener`（实现 `TaskListener`）：挂在 BPMN `<flowable:taskListener event="create" delegateExpression="${fkAssignListener}"/>`，任务创建时回调 `/api/admin/hooks/resolve-assignee` 获取动态候选人名单并写入办理人/候选池。 |
| `FkTimeoutNotifyDelegate` | Spring Bean `fkTimeoutNotifyDelegate`（实现 `JavaDelegate`）：挂在非中断边界定时器的 `<serviceTask flowable:delegateExpression="${fkTimeoutNotifyDelegate}"/>`，触发时回调 `/api/admin/hooks/timeout` 发出催办通知。 |

---

## 3. 配置说明

| 配置项 | 环境变量 | 默认值 | 说明 |
|---|---|---|---|
| `flowkit.bridge.admin-base-url` | `FF_ADMIN_URL` | `http://localhost:10083` | `axuu-flowkit-admin` 管理端服务基址 |
| `flowkit.bridge.hook-secret` | `HOOK_SECRET` | 占位值（生产必改） | 与 `axuu-flowkit-admin` 保持一致的 HMAC-SHA256 共享密钥 |
