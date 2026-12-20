# flowkit

> 面向 Java 开发者的双引擎 BPM 平台与开放接入实践仓库：集成两套**完全隔离、可任选其一独立部署**的流程引擎（**Camunda 7.24 CE** / **Flowable 7.1**）、零引擎依赖的 Java 17 开放接入 SDK（**axuu-flowkit-open-client**）、统一运行时流程管理平台（**axuu-flowkit-admin** + Vue 3 管理台）以及独立业务接入范例（**axuu-flowkit-biz-example**）。

![Java](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.2.12-6DB33F?logo=springboot&logoColor=white)
![Camunda](https://img.shields.io/badge/Camunda-7.24.0%20CE-FC5D0D)
![Flowable](https://img.shields.io/badge/Flowable-7.1.0-0080C0)
![Vue 3](https://img.shields.io/badge/Vue-3.4-4FC08D?logo=vuedotjs&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL-8.x-4479A1?logo=mysql&logoColor=white)
![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)

[架构总览](#1-架构总览) · [核心能力](#2-核心能力) · [技术栈](#3-技术栈与版本) · [快速开始](#4-快速开始) · [开放接入与 SDK](#5-开放接入与-java-sdk) · [技术巡展与官方 REST](#6-技术巡展官方-rest-与接口测试) · [文档导航](#8-文档导航)

---

## 核心定位

- **双引擎零耦合，单引擎即可落地**：`axuu-flowkit-camunda`（`:8081`）与 `axuu-flowkit-flowable`（`:8082`）互不引用、互不调用（[ADR-0005](./docs/adr/0005-two-isolated-engine-apps-in-one-agg-repo.md)）；企业或业务线只需部署其中任意一套引擎即可完成全部流程运行与外部系统接入。
- **单引擎原生开放接入 + 零依赖 SDK**：双引擎各自内置 `*-open` 模块，直调本引擎 Java API 提供完全对称的 `/api/open/**` 契约（路径与请求体均不含引擎标识），支持免登录接入申请/审批发码、可选 `tenantId` 隔离、全套实例与任务操作及办结回调，启动自动初始化 9 张 `open_*` 轻量表，可脱离管理端独立运行；外部 Java 应用可直接引入零引擎、零 Spring 依赖的 [`axuu-flowkit-open-client`](./axuu-flowkit-open-client/README.md)。
- **运行时流程管理平台**：`axuu-flowkit-admin`（`:8083`）+ [`axuu-flowkit-admin-ui`](./axuu-flowkit-admin-ui/README.md) 提供在线 `bpmn-js` 建模、校验部署、版本管理、任务工作台、实例轨迹/变量/迁移/打印导出、流程 BI、RBAC 与正交数据权限、开放接入与租户管理，以及 **CUSTOM 远程表单适配器**（[ADR-0018](./docs/adr/0018-custom-form-remote-adapters.md)）。
- **引擎能力对照与业务范例分离**：`*-tour` 覆盖 BPMN 2.0 / DMN / CMMN / 作业 / 历史 / 迁移 / 多租户等原生特性对照；具体业务域（请假、立项审批、粮食轮转）统一放在外部示例工程 [`axuu-flowkit-biz-example`](./axuu-flowkit-biz-example/README.md)，引擎与管理平台均不内嵌业务代码。

---

## 1. 架构总览

```mermaid
flowchart LR
    subgraph repo[flowkit]
        subgraph C[axuu-flowkit-camunda :8081]
            CC[camunda-common] --> CT[camunda-tour]
            CC --> CO[camunda-open /api/open/**]
            CT --> CA[camunda-boot]
            CO --> CA
            CX[camunda-bridge] --> CA
        end
        subgraph F[axuu-flowkit-flowable :8082]
            FC[flowable-common] --> FT[flowable-tour]
            FC --> FO[flowable-open /api/open/**]
            FT --> FA[flowable-boot]
            FO --> FA
            FX[flowable-bridge] --> FA
        end
        subgraph AD[axuu-flowkit-admin :8083]
            UI[admin-ui Vue 3] --> AM[管理平台 /api/admin/**]
        end
        SDK[axuu-flowkit-open-client SDK]
        EX[axuu-flowkit-biz-example :8084<br/>leave / initiation / grain]
    end

    CA --> DB1[(flowkit_camunda)]
    FA --> DB2[(flowkit_flowable)]
    AM --> DB3[(flowkit_admin)]
    EX --> DB4[(flowkit_biz_example)]

    AM -->|官方 REST + HMAC /api/open/admin/**| CA
    AM -->|官方 REST + HMAC /api/open/admin/**| FA
    AM -->|CUSTOM 表单适配器| EX
    EX -->|使用 SDK 直调 /api/open/**| SDK
    SDK -->|HTTP + X-FK-App| CA
    SDK -->|HTTP + X-FK-App| FA
    CA -.->|办结回调| EX
    FA -.->|办结回调| EX
    CX -.->|HMAC /api/admin/hooks/**| AM
    FX -.->|HMAC /api/admin/hooks/**| AM
```

### 模块划分（13 个 Gradle 子模块 + 1 个 Vue 3 前端）

| 模块 | 端口 / 形态 | 职责 |
|---|---|---|
| `camunda-common` / `flowable-common` | 库模块 | 零引擎依赖的基础契约：常量、统一响应 `ApiResponse`、全局异常处理、内存审计环形日志 |
| `camunda-tour` / `flowable-tour` | 库模块 | 双引擎原生能力技术巡展（`/api/tour/**`）：BPMN / DMN / CMMN / 作业 / 历史 / 迁移 / 多租户 |
| `camunda-open` / `flowable-open` | 库模块 | 单引擎开放接入（`/api/open/**` 与 HMAC `/api/open/admin/**`）：直调本引擎 Java API，启动自动建 9 张 `open_*` 表 |
| `camunda-bridge` / `flowable-bridge` | 库模块 | 引擎反向桥接出口（`fkAssignListener` / `fkTimeoutNotifyDelegate`）：派单回调与超时催办经 HMAC-SHA256 通知 admin |
| `camunda-boot` / `flowable-boot` | `8081` / `8082` | 独立引擎可运行应用：装配对应模块、官方 REST、巡展部署初始化与基础身份种子 |
| `axuu-flowkit-admin` | `8083` | 统一运行时流程管理平台：RBAC、组织主数据同步、模型设计部署、工作台、实例运维、BI、开放接入与租户管理 |
| `axuu-flowkit-admin-ui` | `5173`（或内置 `8083`） | Vue 3 + TypeScript + Element Plus + bpmn-js 管理台前端，支持独立托管或打包进 `admin` 一体化部署 |
| `axuu-flowkit-open-client` | Java 17 SDK | 零引擎、零 Spring 依赖的开放接口客户端（仅依赖 `jackson-databind` + JDK `HttpClient`） |
| `axuu-flowkit-biz-example` | `8084` | 业务接入参考实现（请假 / 立项审批 / 粮食轮转），演示 CUSTOM 远程表单适配器与 SDK 直调开放接口 + 办结回调 |

### 仓库目录

```text
flowkit/
├── settings.gradle · build.gradle · gradle.properties · gradle/libs.versions.toml
├── gradlew · gradlew.bat · gradle/wrapper/        # Gradle 8.10.2
├── README.md · GLOSSARY.md
├── docs/adr/                                      # 架构决策记录（ADR-0001 ~ ADR-0018）
├── sql/                                           # 数据库初始化脚本（00_create_schemas.sql / 03_biz_admin.sql）
├── http/                                          # IntelliJ HTTP Client / VS Code REST Client 联调脚本
├── axuu-flowkit-camunda/                     # 独立 Camunda 引擎 :8081（common / tour / open / bridge / boot）
├── axuu-flowkit-flowable/                    # 独立 Flowable 引擎 :8082（common / tour / open / bridge / boot）
├── axuu-flowkit-admin/                       # 运行时流程管理平台 :8083
├── axuu-flowkit-admin-ui/                    # Vue 3 管理台前端 :5173
├── axuu-flowkit-open-client/                 # 零依赖开放接口 Java SDK
└── axuu-flowkit-biz-example/                 # 独立业务案例仓 :8084（leave / initiation / grain）
```

---

## 2. 核心能力

### 运行时流程管理（`axuu-flowkit-admin` + `admin-ui`）

- **在线建模与部署闭环**：内置 `bpmn-js` 设计器与引擎命名空间隔离校验、内嵌官方 XSD 校验、自动 DI 布局补齐、候选人策略分层翻译（静态策略部署期展开，动态策略运行时经 `*-bridge` 回调派单）、BPMN 导入/导出（单文件 / ZIP）、多版本快照与部署自动挂起旧版。
- **任务工作台**：聚合待办 / 已办 / 我发起 / 我的抄送，支持认领/取消认领、审批/驳回、可退回节点查询（反向 BFS + 历史轨迹过滤）与退回、撤回、撤销、转办、委派/归还、前/后加签与减签、站内信提醒与催办。
- **表单体系**：支持平台内置动态表单（`NORMAL`，含节点字段级权限 `EDIT / READ / HIDDEN / REQUIRED` 及服务端提交校验）与 **CUSTOM 远程表单适配器**（[ADR-0018](./docs/adr/0018-custom-form-remote-adapters.md)）。
- **实例运维与流程 BI**：运行实例多条件分页检索、流程图轨迹高亮叠加、运行时/历史变量读写、实例版本迁移向导、A4 审批单 HTML 预览与 PDF 导出、节点耗时/滞留/退回率统计驾驶舱。
- **权限与安全**：RBAC 菜单/按钮权限与数据范围（`ALL` / `DEPT` / `SELF`）两层正交；组织主数据单向同步双引擎身份表（带失败重试队列）；登录与改密默认强制 RSA-OAEP(SHA-256) 密文传输；预留可插拔 SSO（`SsoTicketVerifier`）与通知通道（`NotifyChannel`）扩展点。
- **开放接入与租户管理**：统一「系统管理 → 开放接入」页面（内含「接入授权」与「租户管理」双 Tab）与「调用审计」页面，按所选引擎 HMAC 签名代理管理对应引擎的审批流绑定、授权码交付/吊销、回调重发与引擎原生 `tenantId` 注册。

### 单引擎开放接入（`*-open`）

- **独立自治**：`camunda-open` 与 `flowable-open` 在启动时幂等创建 9 张 `open_*` 表，各自直调本引擎 Java API，无需依赖 `admin` 即可对外服务；提供完整 OpenAPI 3 / Swagger 文档。
- **发码与鉴权闭环**：业务系统免登录提交接入申请 → 走引擎内绑定审批流 → 末节点写入 `approved=true` 后自动签发 365 天授权码（`fk_<8位前缀>_<密钥>`，库内仅存 SHA-256，明文仅保留至回调成功或管理员确认交付后清除）→ 支持随时吊销即时生效。
- **租户与系统隔离**：运行接口按 `systemCode + env` 与可选 `tenantId` 严格隔离，支持 `Idempotency-Key` 发起幂等、全量调用审计与办结通用回调（`event="process.completed"`，失败自动重试最多 5 次）。

### 业务案例范例（`axuu-flowkit-biz-example`）

在 `8084` 端口独立承载三条互不耦合的业务线（自动在 `flowkit_biz_example` 建表并初始化演示数据），演示零引擎侵入的两种对接方式（详情见 [`axuu-flowkit-biz-example/README.md`](./axuu-flowkit-biz-example/README.md)）：

| 业务线 | 数据表 | CUSTOM 表单适配器 | 开放接口演示入口 | 参考模板（`resources/bpmn/`） |
|---|---|---|---|---|
| 请假 `leave` | `sample_leave` | `/ff-adapter/**` | — | — |
| 立项审批 `initiation` | `biz_proj_initiation`、`biz_budget_change` | `/initiation/ff-adapter/**` | `/api/biz/initiation/**` | `biz-initiation.bpmn` |
| 粮食轮转 `grain` | `biz_storage_house`、`biz_grain_receipt`、`biz_rotation_plan` | `/grain/ff-adapter/**` | `/api/biz/grain/**` | `biz-grain-receipt.bpmn`、`biz-rotation-plan.bpmn` |

---

## 3. 技术栈与版本

所有 Java 依赖版本统一收口在 [`gradle/libs.versions.toml`](./gradle/libs.versions.toml)：

| 类别 | 组件 | 版本 | 说明 |
|---|---|---|---|
| 构建 | JDK / Gradle | 17 / 8.10.2 | Gradle Groovy DSL + Version Catalog + foojay toolchain |
| 后端底座 | Spring Boot | 3.2.12 | Spring MVC / Security / JDBC / Validation |
| 流程引擎 | Camunda BPM | 7.24.0 CE | **社区版已 EOL**，选型与替代路线见 [ADR-0002](./docs/adr/0002-adopt-camunda-7-24-despite-ce-eol.md) |
| 流程引擎 | Flowable | 7.1.0 | 聚合 Process / CMMN / DMN / IDM / EventRegistry（不含 FormEngine） |
| 数据层 | MySQL / MyBatis-Plus / JdbcTemplate | 8.x / 3.5.7 | 驱动 `mysql-connector-j 8.4.0`；`*-open` 轻量走 `JdbcTemplate`，`admin` / `biz-example` 用 MyBatis-Plus |
| 脚本与文档 | Groovy / SpringDoc OpenAPI | 4.0.22 / 2.6.0 | 脚本任务统一 Groovy（JSR-223）；Swagger UI 路径 `/swagger-ui.html` |
| 前端管理台 | Vue / Vite / Element Plus / bpmn-js | 3.4 / 5.4 / 2.8 / 17.11 | TypeScript + Pinia + Vue Router 4 |

---

## 4. 快速开始

### 环境准备

- **JDK 17**、**MySQL 8.x**（字符集 `utf8mb4`）
- **Node.js ≥ 18** 与 **pnpm**（仅开发或重新打包前端管理台时需要）

### 第一步：初始化数据库

执行 [`sql/`](./sql/README.md) 下仅有的两份幂等脚本：

```bash
mysql -uroot -p < sql/00_create_schemas.sql
mysql -uroot -p < sql/03_biz_admin.sql
```

- 引擎 `ACT_*` 表由各引擎首次启动时通过 `schema-update` 自动创建；
- 各引擎的 9 张 `open_*` 表由 `*-open` 模块在启动时幂等创建；
- `flowkit_biz_example` 业务表由 `axuu-flowkit-biz-example` 启动时自动创建。

### 第二步：配置数据源与密钥环境变量

各可运行模块的 `application.yml` 默认连接 `localhost:3306`，并支持通过环境变量或仓库根目录下的本地覆盖文件 `application-local.yml`（已加入 `.gitignore`，不会提交也不会打进 jar）注入配置（**切勿把真实密码与密钥提交到代码仓库**）：

| 环境变量 / 配置键 | 适用模块 | 说明 |
|---|---|---|
| `MYSQL_HOST` / `MYSQL_PORT` | 全部应用 | MySQL 主机与端口，默认 `localhost` / `3306` |
| `MYSQL_USER` / `MYSQL_PASSWORD` | 全部应用 | MySQL 账号与密码（`flowkit_camunda` / `flowkit_flowable` / `flowkit_admin` / `flowkit_biz_example`） |
| `HOOK_SECRET` | `camunda-boot` / `flowable-boot` / `admin` | 引擎桥接回调与 `/api/open/admin/**` 的 HMAC-SHA256 共享密钥，三进程必须保持一致 |
| `JWT_SECRET` | `admin` | 管理端 JWT 签名密钥（生产必须覆盖为随机强密钥） |
| `RSA_PRIVATE_KEY` | `admin` | 可选，登录口令解密用 PKCS#8 RSA 私钥（留空则每次启动自动生成 2048 位密钥；多实例部署建议固定） |
| `FF_ADMIN_URL` | `camunda-boot` / `flowable-boot` | 引擎回调管理端基址，默认 `http://localhost:8083` |
| `FLOWKIT_OPEN_AUTH_CODE` | `biz-example` | 业务案例直调 `/api/open/**` 的授权码（也可在请求头 `X-FK-App` 传入） |
| `FLOWKIT_ADAPTER_SECRET` | `biz-example` | CUSTOM 表单适配器可选 HMAC 验签密钥（需与 `bpm_form_adapter.hmac_secret` 一致） |

### 第三步：构建与启动

可按需只启动其中任意一套引擎（Camunda **或** Flowable）+ `admin`，或全部启动进行双引擎对照：

```bash
# 全量构建可执行 jar
./gradlew bootJar           # Windows 使用 .\gradlew.bat bootJar

# 1. 启动引擎（任选其一，或同时启动）
java -jar axuu-flowkit-camunda/camunda-boot/build/libs/camunda-boot-1.0.0.jar
java -jar axuu-flowkit-flowable/flowable-boot/build/libs/flowable-boot-1.0.0.jar

# 2. 启动管理平台（可选：先按 axuu-flowkit-admin-ui/README.md 打包前端并拷入 static/）
java -jar axuu-flowkit-admin/build/libs/axuu-flowkit-admin-1.0.0.jar

# 3. 启动业务案例仓（可选）
java -jar axuu-flowkit-biz-example/build/libs/axuu-flowkit-biz-example-1.0.0.jar
```

前端独立开发模式（详见 [`axuu-flowkit-admin-ui/README.md`](./axuu-flowkit-admin-ui/README.md)）：

```bash
cd axuu-flowkit-admin-ui
pnpm install
pnpm dev                    # http://localhost:5173（代理 /api -> http://localhost:8083）
```

> **IDE 提示**：在 IntelliJ IDEA 中分别运行 `FlowKitCamundaApplication`（8081）、`FlowKitFlowableApplication`（8082）、`FlowKitAdminApplication`（8083）、`FlowKitBizExampleApplication`（8084）。根 [`build.gradle`](./build.gradle) 已为所有模块配置 `-parameters` 编译选项，修改根构建后请先执行 **Reload Gradle Project**。

### 第四步：访问入口与体验剧本

| 服务 | 地址 | API 文档 / 默认账号 |
|---|---|---|
| Camunda 引擎 | `http://localhost:8081` | `/swagger-ui.html` · 官方 REST `/engine-rest` |
| Flowable 引擎 | `http://localhost:8082` | `/swagger-ui.html` · 官方 REST `/process-api` 等 |
| 管理平台（后端 / 一体化 UI） | `http://localhost:8083` | `/swagger-ui.html` · 超管 `admin / admin123`，演示用户 `zhang / li / wang / keeper`（密码 `flowkit`，首次登录请改密） |
| 管理台前端（开发模式） | `http://localhost:5173` | 代理 `/api` → `8083` |
| 业务案例仓 | `http://localhost:8084` | `/ff-adapter/**`、`/api/biz/**` |

**快速体验两条核心链路**：

1. **开放接入全链路**：登录管理台 →「流程设计 → 流程模型」发布审批流 →「系统管理 → 开放接入」绑定审批流 → 业务系统免登录调用目标引擎 `POST /api/open/access-applications` → 在工作台审批通过（写入 `approved=true`）获取授权码 → 使用授权码或 `FlowkitOpenClient` 发起业务流程、办理/退回并接收办结回调 `event=process.completed`。
2. **CUSTOM 远程表单适配器**：在「流程设计 → 流程模型」导入 `axuu-flowkit-biz-example/src/main/resources/bpmn/` 下模板，表单类型选 `CUSTOM` 并绑定已内置的 `leave` / `initiation` / `grain` 适配器 → 在工作台直接拉取 `8084` 业务表单完成发起与审批。

---

## 5. 开放接入与 Java SDK

双引擎各自对外暴露完全对称的 `/api/open/**` 接口（直连目标引擎 `8081` 或 `8082`，无需经过 `admin`）。除免登录申请与状态查询外，其余运行接口通过请求头鉴权：

- `X-FK-App`：授权码（`fk_<prefix>_<secret>`）
- `X-FK-Client`：调用端类型（`web` / `app` / `server`）
- `X-FK-Operator`：当前业务操作人账号
- `Idempotency-Key`：可选，发起流程防重幂等键

| 分类 | 主要端点 |
|---|---|
| 接入申请（免登录） | `POST /api/open/access-applications` · `GET /api/open/access-applications/{applyNo}` |
| 流程实例 | `POST /api/open/instances/start` · `GET /api/open/instances?businessKey=` · `GET /api/open/instances/{pid}/{tasks\|trace\|variables}` · `PUT .../variables` · `POST .../{withdraw\|cc}` |
| 任务办理 | `GET /api/open/tasks/{todo\|done}` · `GET /api/open/tasks?businessKey=` · `GET /api/open/tasks/{taskId}/{returnable-nodes\|signs}` · `POST /api/open/tasks/{taskId}/{claim\|unclaim\|complete\|return\|transfer\|delegate\|resolve\|urge\|sign}` · `POST /api/open/tasks/{subTaskId}/sign-remove` |
| 管理接口（HMAC-SHA256） | `/api/open/admin/{binding\|applies\|audits\|instances\|scopes\|deploy}`（含带 `tenantId` 原生 BPMN 部署） |

可申请的 13 项动作 Scope：`instance:start`、`instance:query`、`instance:withdraw`、`instance:variable`、`task:query`、`task:claim`、`task:complete`、`task:return`、`task:transfer`、`task:delegate`、`task:sign`、`task:urge`、`task:cc`。

### Java SDK（`axuu-flowkit-open-client`）

零引擎依赖、零 Spring 依赖，可发布到本地 Maven 仓库直接供外部业务系统使用（完整文档见 [`axuu-flowkit-open-client/README.md`](./axuu-flowkit-open-client/README.md)）：

```java
FlowkitOpenClient client = FlowkitOpenClient.builder()
        .baseUrl("http://localhost:8082") // Flowable (:8082) 或 Camunda (:8081)
        .authCode("fk_xxxxxxxx_yyyyyyyy")
        .client(OpenScopes.CLIENT_SERVER)
        .build();

// 发起流程（带幂等键）
StartResult started = client.startInstance("zhang",
        new StartInstanceReq("leave", "LEAVE-1001", Map.of("days", 3)),
        "crm-leave-1001");

// 查待办并办理
var todos = client.todoTasks("boss", "LEAVE-1001");
String taskId = String.valueOf(todos.get(0).get("taskId"));
client.completeTask("boss", taskId, new CompleteTaskReq("同意", Map.of("approved", true)));
```

---

## 6. 技术巡展、官方 REST 与接口测试

### 双引擎技术覆盖矩阵（`/api/tour/**`）

两套引擎启动时通过 `DeploymentInitializer` 程序化部署各自的技术巡展定义，覆盖共性能力对照与独门能力演示（[ADR-0003](./docs/adr/0003-common-tech-dual-write-exclusive-tech-single-write.md)）：

| 能力领域 | Camunda（`:8081`） | Flowable（`:8082`） | 说明 |
|---|---|---|---|
| 网关与事件 | `t01`–`t06`（排他/并行/包容/事件网关、定时、信号、错误、补偿、升级） | `f01`–`f06`（同构对照，补偿采用 `isForCompensation + association`） | 信号在 Flowable 额外演示外部广播 `/signal` |
| 多实例与子流程 | `t07` 多实例、`t08` 嵌入/事件子流程与调用活动、`t09` 异步延续 | `f07`、`f08`、`f09` | 共性双写 |
| 脚本与 DMN 决策 | `t10` Groovy 脚本 + `amountTier`（FEEL 区间语法） | `f10` Groovy 脚本 + `fAmountTier`（UEL 单目比较 + `FIRST`） | 方言差异实证见 [ADR-0010](./docs/adr/0010-engine-dialect-and-schema.md) |
| 用户任务与表单 | `t11` 候选人/组、认领、委派、嵌入表单 | `f11` 同构 + `f22` 动态 `.form` 资源样例 | Flowable 7.1 starter 不含 FormEngine |
| 监听器与全局事件 | `t12` 执行/任务监听 + `ProcessEnginePlugin` 自定义 `HistoryEventHandler` | `f12` 执行/任务监听 + `FlowableEventListener` | Camunda 7.24 已移除旧 `delegate.event` 包 |
| 历史与清理 | `t14`（`history-level: full`，含 `details` 与原生 SQL） | `f14`（`history-level: audit`）+ `POST /api/tour/process/history-clean` | 历史清理为 Flowable 独有 |
| 作业、迁移与多租户 | `t15` 作业重试、`t16` v1→v2 迁移、`tenant-demo` 按需带租户部署 | `f15` timer/async/deadletter 三视图、`f16` 迁移、`tenant-demo` | — |
| CMMN 案例管理 | `c-tour-mini.cmmn` + `CaseService` | `f19-mini.cmmn.xml` + `CmmnEngine`（含 `manualActivationRule`） | API 风格对照 |
| 引擎独有能力 | `t17` External Task（内嵌 Worker）、Authorization 授权对象 | `f20` 运行时任意跳转（`changeActivityState`） | 退回能力在管理端与开放接口层统一抹平差异 |

### 引擎桥接契约（`*-bridge`）

引擎内的派单监听器（`${fkAssignListener}`）与边界定时器超时出口（`${fkTimeoutNotifyDelegate}`）不直连管理端数据库，统一通过 HMAC-SHA256 回调管理端：

```text
POST {FF_ADMIN_URL}/api/admin/hooks/{resolve-assignee|timeout}
Headers: X-FK-Timestamp: <epoch-ms>
         X-FK-Signature: hex(HMAC-SHA256(HOOK_SECRET, "<ts>.<rawBody>"))
```

### 官方引擎 REST

| 引擎 | 官方 REST 路径 | 说明 |
|---|---|---|
| Camunda 7 | `http://localhost:8081/engine-rest` | 默认不引入 `camunda-bpm-spring-boot-starter-webapp`；如需 Cockpit/Tasklist 可自行引入该依赖并重启（配置已预留 `/camunda` 与 `index-redirect-enabled: false`） |
| Flowable 7 | `http://localhost:8082/{process-api\|cmmn-api\|dmn-api\|idm-api}` | Flowable 7 开源版不再内置官方 Webapp，可结合本仓库管理台或 [Camunda Modeler](https://camunda.com/download/modeler/) 使用 |

### HTTP 联调脚本（`http/`）

仓库 [`http/`](./http) 目录提供 6 份 IntelliJ HTTP Client / VS Code REST Client 集合：

| 文件 | 用途 |
|---|---|
| `http/camunda.http` / `http/flowable.http` | 双引擎 `/api/tour/**` 巡展联调 |
| `http/camunda-official-rest.http` / `http/flowable-official-rest.http` | 双引擎官方 REST 演示（以 `t11` / `f11`、`DMN`、`CMMN` 为主，不产生业务脏数据） |
| `http/camunda-original.http` / `http/flowable-original.http` | 早期完整流程脚本归档（请保留 `{{}}` 变量占位） |

---

## 7. 安全与生产部署须知

1. **引擎 REST 仅限内网可达**：`8081` / `8082` 的官方 REST 与 `/api/tour/**` 不设内置鉴权（[ADR-0016](./docs/adr/0016-engine-rest-unauthenticated-on-lan.md)），生产环境必须置于内网或经网关统一收口；对外管理入口统一走 `admin`（`/api/admin/**`，JWT + RBAC），外部业务系统统一走开放接入（`/api/open/**`，授权码鉴权）。
2. **强制覆盖敏感配置**：上线前务必通过环境变量覆盖 `MYSQL_PASSWORD`、`HOOK_SECRET`、`JWT_SECRET`；管理端多实例部署时通过 `flowkit.security.rsa-private-key` 注入固定 PKCS#8 RSA 私钥，并修改默认种子账号密码。
3. **数据源隔离级别**：Camunda 要求事务隔离级别为 `TRANSACTION_READ_COMMITTED`（MySQL 默认 `REPEATABLE_READ` 会触发 `ENGINE-12019`），两套引擎 `application.yml` 已统一配置。
4. **Camunda 根路径与 EOL 提示**：保持 `camunda.bpm.webapp.index-redirect-enabled: false` 以免 `/` 被重定向拦截；Camunda 7 CE 已 EOL，长期生产演进请评估 [ADR-0002](./docs/adr/0002-adopt-camunda-7-24-despite-ce-eol.md) 中提到的替代方案（如 CIB seven）或直接采用本仓库的 Flowable 7 引擎。

---

## 8. 文档导航

- 领域术语表：[GLOSSARY.md](./GLOSSARY.md)
- 架构决策记录（ADR-0001 ~ ADR-0018）：[docs/adr/](./docs/adr)（含引擎 API 版本漂移实证 [ADR-0008](./docs/adr/0008-engine-api-drift.md)、配置打包规范 [ADR-0009](./docs/adr/0009-config-packaging.md) 与 BPMN/DMN/CMMN 方言差异 [ADR-0010](./docs/adr/0010-engine-dialect-and-schema.md)）
- 数据库初始化：[sql/README.md](./sql/README.md)
- 管理台前端：[axuu-flowkit-admin-ui/README.md](./axuu-flowkit-admin-ui/README.md)
- 开放接口 Java SDK：[axuu-flowkit-open-client/README.md](./axuu-flowkit-open-client/README.md)
- 独立业务案例仓：[axuu-flowkit-biz-example/README.md](./axuu-flowkit-biz-example/README.md)

---

## 9. 开源协议

本项目采用 [Apache License 2.0](./LICENSE) 开源协议。
