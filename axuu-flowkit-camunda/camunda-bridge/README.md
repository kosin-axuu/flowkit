# camunda-bridge

Camunda 侧引擎反向桥接模块（[ADR-0017](../../docs/adr/0017-candidate-strategy-layered-computation.md)）：向 Camunda 流程引擎暴露极薄的通用能力 Bean，使运行时动态派单与超时催办事件通过 **HMAC-SHA256 签名 HTTP** 回调 `axuu-flowkit-admin`，避免引擎直接连接管理端数据库。

---

## 1. 职责边界

- **仅包含纯技术桥接出口**：不内嵌任何管理端业务逻辑、不直连 `flowkit_admin` 库；
- **非阻塞容错**：超时通知失败仅记录 `WARN` 日志，不阻断正常流程推进；
- **独立部署兼容**：若生产环境不部署 `axuu-flowkit-admin` 且流程定义未引用 `${fkAssignListener}` / `${fkTimeoutNotifyDelegate}`，本模块不会主动发起任何回调。

---

## 2. 包结构与类职责说明

源码位于 `cn.axuu.flowkit.camunda.bridge`：

| 类名 | 职责与作用 |
|---|---|
| `FkBridgeProperties` | 绑定 `flowkit.bridge.*` 配置项：`admin-base-url`（管理端基址）与 `hook-secret`（与管理端共享的 HMAC-SHA256 签名密钥）。 |
| `FkHookClient` | 引擎 → 管理端 HTTP 回调客户端：按 `hex(HMAC-SHA256(secret, "<timestamp>.<rawBody>"))` 写入 `X-FK-Timestamp` 与 `X-FK-Signature` 请求头，向 `{admin-base-url}/api/admin/hooks/**` 发起签名请求并解包 `ApiResponse`。 |
| `FkAssignListener` | Spring Bean `fkAssignListener`（实现 `TaskListener`）：挂在 BPMN `<camunda:taskListener event="create" delegateExpression="${fkAssignListener}"/>`，任务创建时回调管理端 `/api/admin/hooks/resolve-assignee` 计算动态候选人策略（如发起人部门负责人、表单选人等）并自动指派办理人/候选池。 |
| `FkTimeoutNotifyDelegate` | Spring Bean `fkTimeoutNotifyDelegate`（实现 `JavaDelegate`）：挂在用户任务非中断边界定时器的 `<serviceTask camunda:delegateExpression="${fkTimeoutNotifyDelegate}"/>`，定时器触发时回调 `/api/admin/hooks/timeout` 触发管理端超时催办通知。 |

---

## 3. 配置说明

| 配置项 | 环境变量 | 默认值 | 说明 |
|---|---|---|---|
| `flowkit.bridge.admin-base-url` | `FF_ADMIN_URL` | `http://localhost:10083` | `axuu-flowkit-admin` 管理端服务基址 |
| `flowkit.bridge.hook-secret` | `HOOK_SECRET` | 占位值（生产必改） | 与 `axuu-flowkit-admin` 保持一致的 HMAC-SHA256 共享密钥 |

### 回调签名契约

```text
POST {FF_ADMIN_URL}/api/admin/hooks/{resolve-assignee|timeout}
Headers:
  X-FK-Timestamp: <epoch-ms>
  X-FK-Signature: hex(HMAC-SHA256(HOOK_SECRET, "<ts>.<rawBody>"))
```
