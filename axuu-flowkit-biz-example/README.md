# axuu-flowkit-biz-example

独立业务接入示例工程（端口 **8084**），与 `axuu-flowkit-admin` 及双流程引擎（Camunda / Flowable）保持**零引擎依赖、零管理端依赖**，仅复用轻量客户端 [`axuu-flowkit-open-client`](../axuu-flowkit-open-client/README.md)，平级演示三条业务线：

| 业务线 | 数据表（`flowkit_biz_example`） | CUSTOM 表单适配器 | 业务 API（直调 `/api/open/**`） | 参考流程模板（`resources/bpmn/`） |
|---|---|---|---|---|
| 请假 `leave` | `sample_leave` | `/ff-adapter/**` | — | — |
| 立项审批 `initiation` | `biz_proj_initiation`、`biz_budget_change` | `/initiation/ff-adapter/**` | `GET/POST /api/biz/initiation/**` | `biz-initiation.bpmn` |
| 粮食轮转 `grain` | `biz_storage_house`、`biz_grain_receipt`、`biz_rotation_plan` | `/grain/ff-adapter/**` | `GET/POST /api/biz/grain/**` | `biz-grain-receipt.bpmn`、`biz-rotation-plan.bpmn` |

应用启动时按 `src/main/resources/schema.sql` 自动创建业务表并初始化演示仓房数据。详细说明可参阅 [initiation/README.md](./initiation/README.md) 与 [grain/README.md](./grain/README.md)。

## 两种对接方式

1. **管理台 CUSTOM 远程表单适配器**（[ADR-0018](../docs/adr/0018-custom-form-remote-adapters.md)）：
   - [`sql/03_biz_admin.sql`](../sql/03_biz_admin.sql) 已预置 `leave` / `initiation` / `grain` 三条适配器配置；
   - 在管理台「流程设计 → 流程模型」导入 `src/main/resources/bpmn/` 下模板，将表单类型设为 `CUSTOM` 并绑定对应适配器编码，即可在工作台直接渲染并提交业务表单。
2. **业务系统经 SDK 直调引擎开放接口 + 办结回调**：
   - 先向目标引擎（Camunda `:8081` 或 Flowable `:8082`）提交 `POST /api/open/access-applications` 申请授权码；
   - 通过环境变量 `FLOWKIT_OPEN_AUTH_CODE` 或请求头 `X-FK-App` 传入授权码；
   - 调用 `/api/biz/initiation/submit` 或 `/api/biz/grain/receipts/submit` 时，先落本地业务单再通过 `FlowkitOpenClient` 直调目标引擎 `POST /api/open/instances/start`；
   - 流程办结后引擎自动回调 `POST /api/biz/hooks/flowkit`，本工程按 `businessKey` / `processInstanceId` 将业务单据回写为 `APPROVED` / `REJECTED` / `COMPLETED`。

## 常用环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `MYSQL_USER` / `MYSQL_PASSWORD` | — | `flowkit_biz_example` 数据库账号与密码 |
| `FLOWKIT_CAMUNDA_URL` | `http://localhost:8081` | Camunda 引擎地址 |
| `FLOWKIT_FLOWABLE_URL` | `http://localhost:8082` | Flowable 引擎地址 |
| `FLOWKIT_OPEN_AUTH_CODE` | 空 | 开放接口授权码（也可每次请求通过 `X-FK-App` 头传入） |
| `FLOWKIT_OPEN_CALLBACK_URL` | `http://localhost:8084/api/biz/hooks/flowkit` | 流程办结回调地址 |
| `FLOWKIT_ADAPTER_SECRET` | 空 | CUSTOM 适配器可选 HMAC 验签密钥 |

## 启动

```bash
./gradlew :axuu-flowkit-biz-example:bootRun
# 或先打包后运行
./gradlew :axuu-flowkit-biz-example:bootJar
java -jar axuu-flowkit-biz-example/build/libs/axuu-flowkit-biz-example-1.0.0.jar
```
