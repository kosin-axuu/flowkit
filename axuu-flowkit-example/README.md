# axuu-flowkit-example

独立业务接入示例工程（默认端口 **`:10084`**，数据库 `flowkit_example`），与 `axuu-flowkit-admin` 及双流程引擎（Camunda / Flowable）保持**零引擎依赖、零管理端依赖**，仅复用轻量客户端 [`axuu-flowkit-open-client`](../axuu-flowkit-open-client/README.md)，平级演示三条互不耦合的业务线：

| 业务线 | 数据表（`flowkit_example`） | CUSTOM 表单适配器 | 业务 API（SDK 直调 `/api/open/**`） | 参考流程模板（`resources/bpmn/`） |
|---|---|---|---|---|
| 请假 `leave` | `sample_leave` | `/leave/ff-adapter/**` | — | `biz-leave.bpmn` |
| 立项审批 `initiation` | `biz_proj_initiation`、`biz_budget_change` | `/initiation/ff-adapter/**` | `GET/POST /api/biz/initiation/**` | `biz-initiation.bpmn` |
| 粮食轮转 `grain` | `biz_storage_house`、`biz_grain_receipt`、`biz_rotation_plan` | `/grain/ff-adapter/**` | `GET/POST /api/biz/grain/**` | `biz-grain-receipt.bpmn`、`biz-rotation-plan.bpmn` |

应用启动时按 `src/main/resources/schema.sql` 自动创建业务表并初始化演示仓房数据。领域说明另见 [initiation/README.md](./initiation/README.md) 与 [grain/README.md](./grain/README.md)。

---

## 1. 职责边界

- **仅作为外部业务系统接入参考范例**：生产落地时无需部署本工程；
- **严禁耦合引擎/管理端坐标**：不依赖 Camunda / Flowable / `axuu-flowkit-admin` 任何模块，完整演示业务系统如何以最小成本对接 FlowKit；
- **三条业务线彼此隔离**：请假、立项、粮食各自独立数据表、控制器与实体，不相互调用。

---

## 2. 包结构与类职责说明

源码位于 `cn.axuu.flowkit.example`：

### 启动与公共接入层（根包 / `common`）

| 包 / 类名 | 职责与作用 |
|---|---|
| `FlowKitExampleApplication` | Spring Boot 启动主类（`@SpringBootApplication` + `@MapperScan`）。 |
| `common/AdapterAuth` | CUSTOM 远程表单适配器可选 HMAC-SHA256 验签组件：校验来自 `axuu-flowkit-admin` `BizFormAdapterClient` 的 `X-FK-Timestamp` / `X-FK-Signature` 请求头（密钥留空则跳过验签）。 |
| `common/FlowkitOpenClient` | 对 SDK `cn.axuu.flowkit.open.client.FlowkitOpenClient` 的 Spring Bean 封装：按目标引擎（`camunda` / `flowable`）懒初始化 SDK 实例，读取默认授权码/回调地址并统一调用 `/api/open/instances/start`。 |
| `common/OpenCallbackController` | 业务流办结回调接收端点（`POST /api/biz/hooks/flowkit`）：接收引擎推送的 `event=process.completed` 通知，按 `businessKey` / `processInstanceId` 将立项单、预算变更单、入库单或轮转计划同步回写为 `APPROVED` / `REJECTED` / `COMPLETED`。 |

### 请假业务域（`leave`）

| 类名 | 职责与作用 |
|---|---|
| `leave/LeaveAdapterController` | 请假单 CUSTOM 远程表单适配器（`/ff-adapter/**`）：提供表单 Schema 描述、发起落单与单据回显，字段格式对齐管理台 `FormRender`。 |
| `leave/entity/SampleLeave` & `leave/mapper/SampleLeaveMapper` | 请假单实体与 MyBatis-Plus Mapper（`sample_leave`）。 |

### 立项审批业务域（`initiation`）

独立业务线示例（包路径 `cn.axuu.flowkit.example.initiation`）：

- **业务表**：`biz_proj_initiation`、`biz_budget_change`（位于 `flowkit_example` 库，随应用启动自动建表）
- **CUSTOM 表单适配器**：`http://localhost:10084/initiation`（`/initiation/ff-adapter/**`）
- **独立业务 API**：`/api/biz/initiation`、`/api/biz/initiation/submit`、`/api/biz/initiation/budget-changes/submit`
- **参考流程模板**：`../src/main/resources/bpmn/biz-initiation.bpmn`（可在管理台「流程设计」导入发布）


| 类名 | 职责与作用 |
|---|---|
| `initiation/InitiationAdapterController` | 立项审批 CUSTOM 远程表单适配器（`/initiation/ff-adapter/**`）：在管理台绑定 `code=initiation` 后可直接挂入工作台发起与审批。 |
| `initiation/InitiationBizController` | 立项与预算变更独立业务 API（`/api/biz/initiation/**`）：演示外部系统先落本地业务单，再经 `FlowkitOpenClient` 直调目标引擎发起流程并等待办结回调。 |
| `initiation/entity/{ProjInitiation,BudgetChange}` & `mapper/*` | 立项申请单、预算变更单实体与 MyBatis-Plus Mapper。 |

### 粮食轮转业务域（`grain`）

独立业务线示例（包路径 `cn.axuu.flowkit.example.grain`）：

- **业务表**：`biz_storage_house`（启动自动初始化 3 个演示仓房）、`biz_grain_receipt`、`biz_rotation_plan`（位于 `flowkit_example` 库）
- **CUSTOM 表单适配器**：`http://localhost:10084/grain`（`/grain/ff-adapter/**`）
- **独立业务 API**：`/api/biz/grain/houses`、`/api/biz/grain/receipts/submit`、`/api/biz/grain/rotations/submit`
- **参考流程模板**：`../src/main/resources/bpmn/biz-grain-receipt.bpmn`、`../src/main/resources/bpmn/biz-rotation-plan.bpmn`


| 类名 | 职责与作用 |
|---|---|
| `grain/GrainAdapterController` | 粮食入库单 CUSTOM 远程表单适配器（`/grain/ff-adapter/**`）：在管理台绑定 `code=grain` 后即可挂入工作台。 |
| `grain/GrainBizController` | 仓房台账、粮食入库单、轮换计划独立业务 API（`/api/biz/grain/**`）：演示落单 + SDK 发起流程 + 办结回调回写。 |
| `grain/GrainSeedRunner` | 启动种子装配器（`ApplicationRunner`）：幂等初始化演示仓房台账数据（`biz_storage_house`）。 |
| `grain/entity/{StorageHouse,GrainReceipt,RotationPlan}` & `mapper/*` | 仓房、入库单、轮换计划实体与 MyBatis-Plus Mapper。 |

### 资源文件（`src/main/resources/`）

- `application.yml`：服务配置（支持根目录 `application-local.yml` 本地覆盖）；
- `schema.sql`：6 张业务示例表的幂等建表脚本（由 Spring Boot `spring.sql.init.mode=always` 自动执行）；
- `bpmn/biz-leave.bpmn`、`bpmn/biz-initiation.bpmn`、`bpmn/biz-grain-receipt.bpmn`、`bpmn/biz-rotation-plan.bpmn`：供管理台导入发布的参考 BPMN 流程模板。

---

## 3. 两种对接方式

1. **管理台 CUSTOM 远程表单适配器**（[ADR-0018](../docs/adr/0018-custom-form-remote-adapters.md)）：
   - [`sql/03_biz_admin.sql`](../sql/03_biz_admin.sql) 已预置 `leave` / `initiation` / `grain` 三条适配器配置；
   - 在管理台「流程设计 → 流程模型」导入 `src/main/resources/bpmn/` 下模板，将表单类型设为 `CUSTOM` 并绑定对应适配器编码，即可在工作台直接渲染并提交业务表单。
2. **业务系统经 SDK 直调引擎开放接口 + 办结回调**：
   - 先向目标引擎（Camunda `:10081` 或 Flowable `:10082`）提交 `POST /api/open/access-applications` 申请授权码；
   - 通过环境变量 `FLOWKIT_OPEN_AUTH_CODE` 或请求头 `X-FK-App` 传入授权码；
   - 调用 `/api/biz/initiation/submit` 或 `/api/biz/grain/receipts/submit` 时，先落本地业务单再通过 `FlowkitOpenClient` 直调目标引擎 `POST /api/open/instances/start`；
   - 流程办结后引擎自动回调 `POST /api/biz/hooks/flowkit`，本工程按 `businessKey` / `processInstanceId` 将业务单据回写为 `APPROVED` / `REJECTED` / `COMPLETED`。

---

## 4. 核心配置说明（`src/main/resources/application.yml`）

| 配置项 | 环境变量 | 默认值 | 说明 |
|---|---|---|---|
| `server.port` | — | `10084` | 服务端口 |
| `spring.datasource.*` | `MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_USER` / `MYSQL_PASSWORD` | `localhost:3306/flowkit_example` | 业务案例数据库 |
| `flowkit.open.camunda-base-url` | `FLOWKIT_CAMUNDA_URL` | `http://localhost:10081` | Camunda 引擎地址 |
| `flowkit.open.flowable-base-url` | `FLOWKIT_FLOWABLE_URL` | `http://localhost:10082` | Flowable 引擎地址 |
| `flowkit.open.auth-code` | `FLOWKIT_OPEN_AUTH_CODE` | 空 | 开放接口授权码（也可每次请求通过 `X-FK-App` 头传入） |
| `flowkit.open.client` | `FLOWKIT_OPEN_CLIENT` | `server` | 默认调用端标识 |
| `flowkit.open.callback-url` | `FLOWKIT_OPEN_CALLBACK_URL` | `http://localhost:10084/api/biz/hooks/flowkit` | 流程办结回调地址 |
| `flowkit.adapter-secret` | `FLOWKIT_ADAPTER_SECRET` | 空 | CUSTOM 适配器可选 HMAC 验签密钥（需与 `bpm_form_adapter.hmac_secret` 对齐） |

---

## 5. 启动

```bash
./gradlew :axuu-flowkit-example:bootRun
# 或先打包后运行
./gradlew :axuu-flowkit-example:bootJar
java -jar axuu-flowkit-example/build/libs/axuu-flowkit-example-1.0.0.jar
```
