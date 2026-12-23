# flowkit

> 面向 Java 开发者的双引擎 BPM 平台与开放接入实践仓库：集成两套**完全隔离、可任选其一独立部署**的流程引擎（**Camunda 7.24 CE** / **Flowable 7.1**）、零引擎依赖的 Java 17 开放接入 SDK（**axuu-flowkit-open-client**）、统一运行时流程管理平台（**axuu-flowkit-admin** + **axuu-flowkit-admin-ui**）独立业务接入范例（**axuu-flowkit-example**）以及公司公共人事 OA 模拟工程（**axuu-flowkit-oa-mock**）。

![Java](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.2.12-6DB33F?logo=springboot&logoColor=white)
![Camunda](https://img.shields.io/badge/Camunda-7.24.0%20CE-FC5D0D)
![Flowable](https://img.shields.io/badge/Flowable-7.1.0-0080C0)
![Vue 3](https://img.shields.io/badge/Vue-3.4-4FC08D?logo=vuedotjs&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL-8.x-4479A1?logo=mysql&logoColor=white)
![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)

[架构总览与模块明细](#1-架构总览与模块功能明细) · [核心术语速查](#2-核心术语与概念速查) · [技术栈与版本](#3-技术栈与版本) · [快速开始](#4-快速开始) · [开放接入与 SDK](#5-开放接入与-java-sdk) · [技术巡展与官方 REST](#6-技术巡展引擎桥接与官方-rest) · [安全与部署须知](#7-安全与生产部署须知) · [文档导航](#8-文档导航)

---

## 核心定位

- **双引擎零耦合，单引擎即可落地**：`axuu-flowkit-camunda`（`:10081`）与 `axuu-flowkit-flowable`（`:10082`）互不引用、互不调用（[ADR-0005](./docs/adr/0005-two-isolated-engine-apps-in-one-agg-repo.md)）；生产或业务落地只需部署其中任意一套引擎即可完成全部流程运行与外部接入。
- **单引擎原生开放接入 + 零依赖 SDK**：两套引擎各自内置 `*-open` 模块，直调本引擎原生 Java API 暴露完全对称的 `/api/open/**` 契约，可脱离管理端独立运行；外部 Java 应用可直接引入零引擎、零 Spring 依赖的 [`axuu-flowkit-open-client`](./axuu-flowkit-open-client/README.md)。
- **运行时流程管理平台**：`axuu-flowkit-admin`（`:10083`）+ [`axuu-flowkit-admin-ui`](./axuu-flowkit-admin-ui/README.md) 仅通过 HTTP 与引擎通信，提供在线建模部署、版本管理、任务工作台、实例运维、流程 BI、组织权限、开放接入与租户管理。
- **纯引擎边界与业务范例分离**：引擎与管理平台均不内嵌业务代码；具体业务域（请假、立项审批、粮食轮转）统一放在外部示例工程 [`axuu-flowkit-example`](axuu-flowkit-example/README.md) 中演示接入方式。
- **公司公共组织目录模拟**：独立 [`axuu-flowkit-oa-mock`](axuu-flowkit-oa-mock/README.md)（`:10085`）模拟公司公共人事 OA，提供部门、岗位、人员、角色与数据范围只读目录；`orgMode=PUBLIC_OA` 的接入应用按需查询它，`SELF_MANAGED` 继续在引擎侧 `open_org_*` 自维护。

---

## 1. 架构总览与模块功能明细

```mermaid
flowchart LR
    subgraph repo[flowkit]
        subgraph C[axuu-flowkit-camunda :10081]
            CC[camunda-common] --> CT[camunda-tour]
            CC --> CO[camunda-open /api/open/**]
            CT --> CA[camunda-boot]
            CO --> CA
            CX[camunda-bridge] --> CA
        end
        subgraph F[axuu-flowkit-flowable :10082]
            FC[flowable-common] --> FT[flowable-tour]
            FC --> FO[flowable-open /api/open/**]
            FT --> FA[flowable-boot]
            FO --> FA
            FX[flowable-bridge] --> FA
        end
        subgraph AD[axuu-flowkit-admin :10083]
            UI[axuu-flowkit-admin-ui Vue 3] --> AM[管理平台 /api/admin/**]
        end
        SDK[axuu-flowkit-open-client SDK]
        EX[axuu-flowkit-example :10084<br/>leave / initiation / grain]
        OA[axuu-flowkit-oa-mock :10085<br/>公共人事 OA 目录]
    end

    CA --> DB1[(flowkit_camunda)]
    FA --> DB2[(flowkit_flowable)]
    AM --> DB3[(flowkit_admin)]
    EX --> DB4[(flowkit_example)]
    OA --> DB5[(flowkit_oa_mock / H2)]

    AM -->|官方 REST + HMAC /api/open/admin/**| CA
    AM -->|官方 REST + HMAC /api/open/admin/**| FA
    AM -->|CUSTOM 表单适配器| EX
    EX -->|使用 SDK 直调 /api/open/**| SDK
    SDK -->|HTTP + X-FK-App| CA
    SDK -->|HTTP + X-FK-App| FA
    CA -.->|PUBLIC_OA 目录查询| OA
    FA -.->|PUBLIC_OA 目录查询| OA
    CA -.->|办结回调| EX
    FA -.->|办结回调| EX
    CX -.->|HMAC /api/admin/hooks/**| AM
    FX -.->|HMAC /api/admin/hooks/**| AM
```

### 仓库目录结构

```text
flowkit/
├── settings.gradle · build.gradle · gradle.properties · gradle/libs.versions.toml
├── gradlew · gradlew.bat · gradle/wrapper/        # Gradle 8.10.2
├── README.md · GLOSSARY.md · LICENSE
├── docs/adr/                                      # 架构决策记录（ADR-0001 ~ ADR-0019）
├── sql/                                           # 数据库初始化脚本（00_create_schemas.sql / 01_oa_mock.sql / 03_biz_admin.sql）
├── http/                                          # IntelliJ HTTP Client / VS Code REST Client 联调脚本
├── axuu-flowkit-camunda/                          # 独立 Camunda 引擎服务 :10081（5 个子模块）
├── axuu-flowkit-flowable/                         # 独立 Flowable 引擎服务 :10082（5 个子模块）
├── axuu-flowkit-admin/                            # 运行时流程管理平台后端 :10083
├── axuu-flowkit-admin-ui/                         # Vue 3 管理台前端 :5173
├── axuu-flowkit-open-client/                      # 零依赖开放接口 Java 17 SDK
├── axuu-flowkit-example/                      # 独立业务案例仓 :10084（leave / initiation / grain）
└── axuu-flowkit-oa-mock/                      # 公司公共人事 OA 模拟 :10085（目录 API + 内置管理页）
```

### 顶层子项目总览（7 个顶层工程，含 14 个 Gradle 子模块 + 1 个前端工程）

| 顶层子项目 | 端口 / 形态 | 生产是否必选 | 一句话定位 |
|---|---|---|---|
| `axuu-flowkit-camunda` | `:10081`（Spring Boot） | 与 Flowable 二选一 | 独立的 Camunda 7.24 CE 流程引擎服务（含开放接入、桥接与可选巡展） |
| `axuu-flowkit-flowable` | `:10082`（Spring Boot） | 与 Camunda 二选一 | 独立的 Flowable 7.1 流程引擎服务（含开放接入、桥接与可选巡展） |
| `axuu-flowkit-admin` | `:10083`（Spring Boot） | 需管理台时必选 | 零引擎 JAR 依赖的运行时流程管理后端，经 HTTP 编排引擎 |
| `axuu-flowkit-admin-ui` | `:5173` 或内置 `:10083` | 需管理台时必选 | Vue 3 + `bpmn-js` 可视化流程设计器、工作台与运维管理界面 |
| `axuu-flowkit-open-client` | Java 17 SDK（JAR） | 外部 Java 系统按需引入 | 零引擎、零 Spring 依赖的开放接口客户端，直连任意单引擎 `/api/open/**` |
| `axuu-flowkit-example` | `:10084`（Spring Boot） | 否（参考示例） | 外部业务接入范例（请假 / 立项审批 / 粮食轮转），演示两种无侵入集成方式 |
| `axuu-flowkit-oa-mock` | `:10085`（Spring Boot） | 公共组织模式按需 | 公司公共人事 OA 模拟（部门 / 岗位 / 人员 / 角色 / 数据范围目录 + 内置管理页） |

---

### 各模块功能详解

#### 1）`axuu-flowkit-camunda`（Camunda 引擎服务，`:10081`）与 `axuu-flowkit-flowable`（Flowable 引擎服务，`:10082`）

两套引擎内部采用完全对称的 **5 子模块结构**，彼此零引用：

| 内部子模块 | 形态 | 核心功能与职责 |
|---|---|---|
| `camunda-common` / `flowable-common` | 库模块 | **零引擎依赖的基础契约**：统一接口响应包装 `ApiResponse`、业务异常与全局异常处理器、常量定义、内存环形审计缓冲（供技术巡展记录事件轨迹）。 |
| `camunda-open` / `flowable-open` | 库模块 | **单引擎原生开放接入核心**：直调本引擎原生 Java API，对外提供完全对称的 `/api/open/**`（路径与请求体均不含引擎标识）及 HMAC-SHA256 保护的 `/api/open/admin/**`。启动时由 `OpenSchemaInitializer` 自动幂等创建 7 张 `open_*` 轻量表，覆盖接入申请→审批发码→授权码鉴权→可选 `tenantId` 隔离→幂等发起→全套任务办理→调用审计→办结与通知回调，**无需依赖 `admin` 即可独立服务外部系统**，并内置完整 OpenAPI 3 / Swagger 注解。 |
| `camunda-bridge` / `flowable-bridge` | 库模块 | **引擎反向桥接出口**（[ADR-0017](./docs/adr/0017-candidate-strategy-layered-computation.md)）：向引擎暴露两个纯技术能力 Bean——动态派单监听器 `${fkAssignListener}` 与定时超时出口 `${fkTimeoutNotifyDelegate}`。引擎绝不直连管理端数据库，而是通过 HMAC-SHA256 签名 HTTP 回调 `axuu-flowkit-admin` 的 `/api/admin/hooks/**` 获取动态候选人名单或触发催办通知。 |
| `camunda-tour` / `flowable-tour` | 库模块 | **引擎原生核心能力巡展（`/api/tour/**`）**：用最小化的 BPMN / DMN / CMMN 样例、REST 接口（含 `ExternalTaskDemoController`）及可开关的 `DeploymentInitializer`（`flowkit.tour.init-enabled`，默认 `true`）集中演示引擎高频原生特性及双引擎方言差异（见第 6 节矩阵）。**仅用于学习、联调与引擎能力对比，生产打包传 `-PincludeTour=false` 可整体移除**。 |
| `camunda-boot` / `flowable-boot` | 可运行应用 | **纯净引擎启动装配层**：仅聚合本引擎的 `open` / `bridge`（及可选 `tour`）、暴露官方引擎 REST（Camunda `/engine-rest`；Flowable `/process-api` 等）与 Swagger UI（`/swagger-ui.html`），不含任何巡展或业务演示代码；Camunda 的 External Task 跨语言拉任务演示已独立拆为 [`camunda-external-worker-python/`](./axuu-flowkit-camunda/camunda-external-worker-python/README.md)。 |

#### 2）`axuu-flowkit-admin`（统一运行时流程管理平台后端，`:10083`）

零引擎 JAR 依赖（[ADR-0011](./docs/adr/0011-axuu-flowkit-admin-as-standalone-third-app.md)），全部通过官方引擎 REST 与 `/api/open/admin/**` 编排单引擎或双引擎，独立使用 `flowkit_admin` 库：

- **流程设计（定义生命周期管理）**：流程分类、流程模型草稿存储（[ADR-0013](./docs/adr/0013-model-drafts-in-admin-not-engine.md)）、能力注册表查询、命名空间隔离校验、内嵌官方 XSD 校验、结构完整性校验、候选人策略分层翻译（静态策略部署期展开，动态策略挂载 `*-bridge` 监听器）、BPMN 导入/导出（单文件与 ZIP）、多版本发布快照、新版本部署自动挂起旧版、版本激活/挂起/删除。
- **表单与适配器体系**：内置 `NORMAL` 动态表单（支持节点级字段权限 `EDIT / READ / HIDDEN / REQUIRED` 及服务端提交校验）与 `CUSTOM` 远程业务表单适配器登记管理（[ADR-0018](./docs/adr/0018-custom-form-remote-adapters.md)）。
- **任务工作台**：聚合待办 / 已办 / 我发起 / 我的抄送，提供认领/取消认领、审批通过/驳回、可退回节点自动计算（反向图遍历 + 历史轨迹过滤）与退回、撤回、撤销、转办、委派/归还、前/后加签与减签、站内信提醒与催办。
- **实例运维与流程 BI**：在途与历史实例多条件分页检索、流程图运行轨迹高亮数据、运行时/历史变量读写、运行实例跨版本迁移向导、A4 审批单 HTML 预览与 PDF 导出；流程分析驾驶舱提供发起/办结趋势、节点耗时 Top 榜、滞留预警与退回统计。
- **组织权限与安全**：用户/部门/岗位/角色权威主数据维护及单向双引擎身份同步（带失败重试队列，[ADR-0012](./docs/adr/0012-org-master-data-as-authority.md)）；RBAC 菜单/按钮权限与正交数据范围权限（`ALL` / `DEPT` / `SELF`）；登录与改密默认强制 RSA-OAEP(SHA-256) 密文传输；操作审计日志；预留可插拔 SSO（`SsoTicketVerifier`）与通知渠道（`NotifyChannel`）扩展点。
- **开放接入与租户管理**：按所选引擎经 HMAC-SHA256 代理调用 `/api/open/admin/**`，统一提供接入审批流绑定、申请审批追踪、授权码确认交付/吊销、调用审计检索、办结回调重发，以及引擎原生 `tenantId` 租户注册（含 Camunda 原生带租户部署）。

#### 3）`axuu-flowkit-admin-ui`（Vue 3 管理台前端，`:5173` / 内置 `:10083`）

基于 Vue 3 + Vite 5 + TypeScript + Element Plus + Pinia + `bpmn-js 17`（详见 [`axuu-flowkit-admin-ui/README.md`](./axuu-flowkit-admin-ui/README.md)）：

- **可视化流程建模**：集成 `bpmn-js` 设计器、自定义扩展属性面板（候选人策略、字段权限矩阵、超时提醒、退回目标配置）与无 DI 图形自动布局补齐（`ensureDiagram.ts`）。
- **完整业务台与管理后台**：驾驶舱、工作台（发起/待办/已办/我发起/抄送/实例运维/消息中心）、流程设计（分类/模型/定义/表单/适配器/用户组）、流程分析 BI、系统管理（用户/部门/岗位/角色/菜单/操作日志/开放接入含「接入授权」与「租户管理」双 Tab / 调用审计）。
- **灵活部署**：开发期经 Vite 代理直连 `:10083`；生产支持 Nginx 前后端分离托管，或将 `dist/` 拷入 `axuu-flowkit-admin/src/main/resources/static/` 单进程一体化运行。

#### 4）`axuu-flowkit-open-client`（零依赖开放接入 Java 17 SDK）

Maven 坐标 `cn.axuu.flowkit:axuu-flowkit-open-client:1.0.0`，仅依赖 `jackson-databind` 与 JDK 17 内置 `HttpClient`（详见 [`axuu-flowkit-open-client/README.md`](./axuu-flowkit-open-client/README.md)）：

- `FlowkitOpenClient`：面向业务系统的线程安全客户端，封装免登录接入申请与全套实例/任务运行 API，支持 `withAuth(...)` 按租户/业务线复用连接池动态切换授权码，一套代码无感切换 Camunda 或 Flowable。
- `FlowkitOpenAdminClient`：面向运维脚本或无管理台场景的 HMAC-SHA256 客户端，覆盖 `/api/open/admin/**` 全部管理动作及带 `tenantId` 的原生 BPMN 部署。
- `OpenModels` / `OpenScopes` / `FlowkitOpenException`：强类型 Java `record` 请求/响应模型、13 项 Scope 常量与统一异常封装。

#### 5）`axuu-flowkit-example`（独立业务接入案例仓，`:10084`）

与双引擎及管理端保持**零引擎依赖、零管理端依赖**，仅依赖 `axuu-flowkit-open-client`，启动时自动在 `flowkit_example` 库建表并初始化演示数据，平级演示三条互不耦合的业务线（详见 [`axuu-flowkit-example`](axuu-flowkit-example/README.md)）：

| 业务线 | 数据表 | CUSTOM 表单适配器 | 开放接口演示入口（SDK 直调） | 参考模板（`resources/bpmn/`） |
|---|---|---|---|---|
| 请假 `leave` | `sample_leave` | `/ff-adapter/**` | — | — |
| 立项审批 `initiation` | `biz_proj_initiation`、`biz_budget_change` | `/initiation/ff-adapter/**` | `/api/biz/initiation/**` | `biz-initiation.bpmn` |
| 粮食轮转 `grain` | `biz_storage_house`、`biz_grain_receipt`、`biz_rotation_plan` | `/grain/ff-adapter/**` | `/api/biz/grain/**` | `biz-grain-receipt.bpmn`、`biz-rotation-plan.bpmn` |

演示两种无引擎侵入的集成模式：① 通过 **CUSTOM 远程表单适配器** 挂入管理台工作台；② 业务系统落本地单据后经 **`FlowkitOpenClient` 直调引擎 `/api/open/**`**，并由 `OpenCallbackController` 接收引擎办结回调（`event="process.completed"`）回写业务终态。

#### 6）`axuu-flowkit-oa-mock`（公司公共人事 OA 模拟，`:10085`）

独立 Spring Boot 3 / JDK 17 子项目，与引擎、管理端、业务示例保持零代码依赖。默认使用文件型 H2（克隆即启动），可切换 MySQL `flowkit_oa_mock`；内置轻量管理页与 Swagger UI，既可直接维护公司部门、岗位、人员和角色数据范围，也向引擎提供只读公共组织目录：

- 目录接口：`/api/oa/depts`、`/api/oa/depts/{code}/sub-codes`、`/api/oa/users`、`/api/oa/users/{username}`、`/api/oa/users/batch-check`、`/api/oa/users/{username}/dept-leader`、`/api/oa/roles`、`/api/oa/positions`；
- `orgMode=PUBLIC_OA` 的接入应用不申请 `org:sync`，由引擎侧 `ExternalOaOrgProvider` 按短 TTL 缓存查询本目录，故障时 fail-closed；
- 可选 HMAC-SHA256 验签统一保护 `/api/oa/**`（`/api/oa/health` 除外），默认密钥留空便于本地联调；
- 详见 [`axuu-flowkit-oa-mock/README.md`](axuu-flowkit-oa-mock/README.md) 与 [ADR-0019](docs/adr/0019-public-oa-as-organization-directory.md)。

---

---

## 2. 核心术语与概念速查

下文解释本仓库文档与界面中高频出现的工作流标准术语与平台架构专有名词；立项审批、粮食轮转等业务域词汇请查阅完整术语表 [GLOSSARY.md](./GLOSSARY.md)。

### 2.1 流程标准与核心对象

| 术语 | 含义说明 |
|---|---|
| **BPMN 2.0** | 业务流程模型与标记法（Business Process Model and Notation），以标准 XML 描述审批节点（UserTask）、服务任务（ServiceTask）、排他/并行/包容网关、定时/信号/错误事件等流程编排逻辑。 |
| **DMN** | 决策模型与标记法（Decision Model and Notation），将金额分级、会签票数门槛等复杂规则抽离为独立的决策表（Camunda 使用 FEEL 表达式，Flowable 使用 UEL 表达式），可被 BPMN 业务规则任务直接调用。 |
| **CMMN** | 案例管理模型与标记法（Case Management Model and Notation），适用于没有固定先后顺序、按事件或人工按需激活的弹性处置场景（如项目执行异常、问题粮处置）。 |
| **流程模型 / 部署 / 流程定义 / 流程实例** | 四者构成流程生命周期链条：**流程模型（Model）**是存在 `admin` 侧的草稿 XML 与表单/策略配置，尚未进入引擎；**部署（Deployment）**是将模型定稿发布进引擎的动作；**流程定义（Process Definition）**是部署后引擎生成的不可变可执行版本（`v1`、`v2`…）；**流程实例（Process Instance）**是每次业务发起审批后按某个定义运行的一条具体在途/历史流转记录。 |
| **DI（Diagram Interchange）** | BPMN XML 中保存各节点坐标与连线折点的图形布局层。缺少 DI 时流程仍可执行但无法直接画图，管理台提供自动 DI 布局补全以便可视化设计与轨迹展示。 |

### 2.2 任务办理与审批动作（易混淆概念辨析）

| 术语 | 含义与边界说明 |
|---|---|
| **办理人 vs 候选人 / 候选组 / 认领** | **办理人（Assignee）**是任务的唯一责任人，直接出现在其待办中；**候选人（Candidate User）**与**候选组（Candidate Group）**是共享认领池，任务创建时尚无归属，池中任一成员执行**认领（Claim）**后独占成为办理人（取消认领则退回池中）。 |
| **会签 vs 或签** | 多实例多人审批的两种聚合规则：**会签**要求全部（或达到约定比例/票数）审批人同意后才进入下一节点；**或签**只要任意一人同意即可通过。 |
| **加签（前加签 / 后加签）与减签** | 在途审批节点临时追加审批人（通过父任务下挂子任务实现，不破坏原会签配置）：**前加签**由新人先审，审完回到原办理人；**后加签**由原办理人先审，再流转给新人。**减签**用于撤销尚未办理的加签子任务。 |
| **转办 vs 委派（归还）** | **转办（Transfer）**将任务所有权彻底移交给他人，原办理人退出本节点；**委派（Delegate）**请他人代为处理，受托人完成后执行**归还（Resolve）**，任务重新回到原办理人名下做最终提交。 |
| **退回（驳回） vs 撤回 vs 撤销** | **退回/驳回（Return）**：审批人把流程打回到前面某个已走过的历史节点重新依次审批（不会误杀无关并行分支）；**撤回（Withdraw）**：审批人把自己刚提交、且下一节点尚未办理的任务取回重办；**撤销（Cancel）**：发起人或管理员提前终止整条流程实例，历史审批记录保留可查。 |
| **催办与抄送** | **催办（Urge）**向当前未办任务的责任人重发提醒，不改变流程状态；**抄送（CC）**将流程进展知会相关人员，抄送人仅可查阅进度与单据，不参与审批。 |

### 2.3 FlowKit 平台架构专有术语

| 术语 | 含义说明 |
|---|---|
| **技术巡展（`*-tour`）** | 双引擎内置的原生能力演示与方言对照模块（`/api/tour/**`），覆盖企业高频核心特性（而非 100% 全量冷门特性）；**不含业务代码**，生产可通过 `flowkit.tour.init-enabled=false` 关闭其启动装配。 |
| **开放接入（`*-open`）与授权码（`X-FK-App`）** | 单引擎原生对外暴露的标准化业务接入层（`/api/open/**`）。外部系统免登录提交接入申请并经引擎内审批流通过后，获得 `fk_<8位前缀>_<密钥>` 授权码（数据库仅存 SHA-256 哈希），凭授权码与申请的 Scope 权限直调目标引擎，无需依赖 `admin`。 |
| **引擎桥接（`*-bridge`）** | 引擎内极薄的反向 HTTP 回调模块（`${fkAssignListener}` 与 `${fkTimeoutNotifyDelegate}`），用于把动态派单与超时事件通过 HMAC-SHA256 签名通知给 `admin`，避免引擎反向耦合管理端数据库。 |
| **候选人策略分层翻译** | 设计器配置的选人规则按计算时机分层处理（[ADR-0017](./docs/adr/0017-candidate-strategy-layered-computation.md)）：静态名单（指定人、角色、岗位、固定部门）在**部署期**直接展开写入 BPMN；动态规则（如发起人部门负责人、表单字段取值）在**运行期**经 `*-bridge` 回调 `admin` 实时计算。 |
| **能力注册表** | 引擎向设计器暴露的、当前 JVM 中已注册的 `JavaDelegate` / 监听器 / 脚本清单。在线设计的流程只能引用清单中已有的能力，避免运行时执行未受控的类。 |
| **NORMAL 动态表单 vs CUSTOM 表单适配器** | `NORMAL` 表单由管理台内置设计器配置，提交后以 JSON 写入流程变量，支持节点级字段权限；`CUSTOM` 表单由管理台按 `bpm_form_adapter` 登记的远程 HTTP 地址拉取外部业务系统表单并回调业务系统落单，管理台本身不内嵌任何业务域代码。 |
| **原生多租户（`tenantId`）** | 直接复用 Camunda / Flowable 原生的 `TENANT_ID_` 列实现流程定义、实例与任务的物理数据隔离；开放接入授权码支持绑定 `tenantId`，默认严格隔离不回落公共流程定义（`flowkit.open.tenant-fallback-public=false`）。 |
| **正交数据权限** | 将“能看到哪些菜单/按钮”（RBAC 功能权限）与“能查看/操作哪部分数据”（数据范围：`ALL` 全部 / `DEPT` 本部门及子部门 / `SELF` 仅本人）拆成两个互相独立的正交维度叠加校验。 |
| **HMAC-SHA256 与 `Idempotency-Key`** | **HMAC-SHA256** 用于引擎与管理端之间的内部回调及 `/api/open/admin/**` 管理接口鉴权（对时间戳 + 原始请求体签名，防篡改与重放）；**`Idempotency-Key`** 是开放接口发起流程时的可选幂等请求头，防止网络超时重试造成重复发起流程实例。 |

---

## 3. 技术栈与版本

所有 Java 依赖版本统一收口在 [`gradle/libs.versions.toml`](./gradle/libs.versions.toml)：

| 类别 | 组件 | 版本 | 说明 |
|---|---|---|---|
| 构建 | JDK / Gradle | 17 / 8.10.2 | Gradle Groovy DSL + Version Catalog + foojay toolchain |
| 后端底座 | Spring Boot | 3.2.12 | Spring MVC / Security / JDBC / Validation |
| 流程引擎 | Camunda BPM | 7.24.0 CE | **社区版已 EOL**，选型与替代路线见 [ADR-0002](./docs/adr/0002-adopt-camunda-7-24-despite-ce-eol.md) |
| 流程引擎 | Flowable | 7.1.0 | 聚合 Process / CMMN / DMN / IDM / EventRegistry（不含 FormEngine） |
| 数据层 | MySQL / MyBatis-Plus / JdbcTemplate | 8.x / 3.5.7 | 驱动 `mysql-connector-j 8.4.0`；`*-open` 轻量走 `JdbcTemplate`，`admin` / `example` 用 MyBatis-Plus |
| 脚本与文档 | Groovy / SpringDoc OpenAPI | 4.0.22 / 2.6.0 | 脚本任务统一 Groovy（JSR-223）；Swagger UI 路径 `/swagger-ui.html` |
| 前端管理台 | Vue / Vite / Element Plus / bpmn-js | 3.4 / 5.4 / 2.8 / 17.11 | TypeScript + Pinia + Vue Router 4 |

---

## 4. 快速开始

### 环境准备

- **JDK 17**、**MySQL 8.x**（字符集 `utf8mb4`）
- **Node.js ≥ 18** 与 **pnpm**（仅开发或重新打包前端管理台时需要）

### 第一步：初始化数据库

执行 [`sql/`](./sql/README.md) 下的建库与管理库幂等脚本（公共人事 OA 默认 H2，无需先建库）：

```bash
mysql -uroot -p < sql/00_create_schemas.sql
mysql -uroot -p < sql/03_biz_admin.sql
```

- 引擎 `ACT_*` 表由各引擎首次启动时通过 `schema-update` 自动创建；
- 各引擎的 7 张 `open_*` 表由 `*-open` 模块在 `flowkit.open.database.schema-update=true`（默认）时模仿 Camunda `schema-update` 机制自动探测方言并加载 `classpath:sql/open-schema-{type}.sql`（支持 `mysql` / `postgres` / `oracle` / `sqlserver` / `h2`）幂等建表；若生产设为 `false`，可直接复制对应 `*-open/src/main/resources/sql/open-schema-{type}.sql` 手动执行；
- `flowkit_example` 业务表由 `axuu-flowkit-example` 启动时自动创建。
- `axuu-flowkit-oa-mock` 默认使用文件型 H2；切换 MySQL 时另执行 `sql/01_oa_mock.sql`。

### 第二步：配置数据源与密钥环境变量

各可运行模块的 `application.yml` 默认连接 `localhost:3306`，并支持通过环境变量或仓库根目录下的本地覆盖文件 `application-local.yml`（已加入 `.gitignore`，不会提交也不会打进 jar）注入配置（**切勿把真实密码与密钥提交到代码仓库**）：

| 环境变量 / 配置键 | 适用模块 | 说明 |
|---|---|---|
| `MYSQL_HOST` / `MYSQL_PORT` | 全部应用 | MySQL 主机与端口，默认 `localhost` / `3306` |
| `MYSQL_USER` / `MYSQL_PASSWORD` | 全部应用 | MySQL 账号与密码（`flowkit_camunda` / `flowkit_flowable` / `flowkit_admin` / `flowkit_example`） |
| `OA_DB_URL` / `OA_DB_DRIVER` / `OA_DB_USERNAME` / `OA_DB_PASSWORD` | `axuu-flowkit-oa-mock` | 可选切换 MySQL；默认 H2 文件库无需配置 |
| `OA_AUTH_SECRET` | `axuu-flowkit-oa-mock` | 可选 HMAC-SHA256 共享密钥；非空后 `/api/oa/**`（health 除外）强制验签 |
| `FLOWKIT_OA_BASE_URL` / `FLOWKIT_OA_AUTH_SECRET` | `camunda-boot` / `flowable-boot` | `PUBLIC_OA` 组织目录基址与可选 HMAC 密钥（对应 `flowkit.open.org-directory.*`；默认基址 `http://localhost:10085`） |
| `FLOWKIT_OA_CACHE_TTL` / `FLOWKIT_OA_CONNECT_TIMEOUT_MS` / `FLOWKIT_OA_READ_TIMEOUT_MS` | `camunda-boot` / `flowable-boot` | 外部公共 OA 组织目录的短 TTL 缓存与连接/读取超时；不可达且缓存过期时 fail-closed |
| `HOOK_SECRET` | `camunda-boot` / `flowable-boot` / `admin` | 引擎桥接回调与 `/api/open/admin/**` 的 HMAC-SHA256 共享密钥，三进程必须保持一致 |
| `JWT_SECRET` | `admin` | 管理端 JWT 签名密钥（生产必须覆盖为随机强密钥） |
| `RSA_PRIVATE_KEY` | `admin` | 可选，登录口令解密用 PKCS#8 RSA 私钥（留空则每次启动自动生成 2048 位密钥；多实例部署建议固定） |
| `FF_ADMIN_URL` | `camunda-boot` / `flowable-boot` | 引擎回调管理端基址，默认 `http://localhost:10083` |
| `FLOWKIT_TOUR_INIT_ENABLED` | `camunda-boot` / `flowable-boot` | 是否在启动时自动部署 `tour` 巡展定义与演示用户/组，默认 `true`（生产环境推荐设为 `false`） |
| `FLOWKIT_OPEN_ACCESS_PROCESS_KEY` | `camunda-boot` / `flowable-boot` | 外部接入申请使用的审批流程定义 key（对应 `flowkit.open.access-process-key`，替代原 `open_flow_binding` 表） |
| `FLOWKIT_OPEN_DATABASE_SCHEMA_UPDATE` | `camunda-boot` / `flowable-boot` | 7 张 `open_*` 表建表策略（对应 `flowkit.open.database.schema-update`：`true` / `false` / `create` / `create-drop` / `drop-create`），默认 `true`；设为 `false` 时请手工执行各 `*-open/src/main/resources/sql/open-schema-{type}.sql` |
| `FLOWKIT_OPEN_DATABASE_TYPE` | `camunda-boot` / `flowable-boot` | 可选，显式指定 `open_*` 数据库方言（对应 `flowkit.open.database.type`：`mysql` / `postgres` / `oracle` / `sqlserver` / `h2`），留空自动跟随引擎探测 |
| `FLOWKIT_OPEN_DATABASE_TABLE_PREFIX` / `..._SCHEMA_NAME` / `..._JDBC_BATCH_PROCESSING` | `camunda-boot` / `flowable-boot` | 可选，分别对应 `flowkit.open.database.{table-prefix\|schema-name\|jdbc-batch-processing}`，详见 [camunda-open/README.md](./axuu-flowkit-camunda/camunda-open/README.md) 与 [flowable-open/README.md](./axuu-flowkit-flowable/flowable-open/README.md) |
| `FLOWKIT_OPEN_AUTH_CODE` | `example` | 业务案例直调 `/api/open/**` 的授权码（也可在请求头 `X-FK-App` 传入） |
| `FLOWKIT_ADAPTER_SECRET` | `example` | CUSTOM 表单适配器可选 HMAC 验签密钥（需与 `bpm_form_adapter.hmac_secret` 一致） |

### 第三步：构建与启动

可按需只启动其中任意一套引擎（Camunda **或** Flowable）+ `admin`，或全部启动进行双引擎对照：

```bash
# 全量构建可执行 jar（含技术巡展）
./gradlew bootJar           # Windows 使用 .\gradlew.bat bootJar

# 生产精简构建（移除 camunda-tour / flowable-tour 巡展模块依赖）
./gradlew bootJar -PincludeTour=false

# 1. 启动引擎（任选其一，或同时启动）
java -jar axuu-flowkit-camunda/camunda-boot/build/libs/camunda-boot-1.0.0.jar
java -jar axuu-flowkit-flowable/flowable-boot/build/libs/flowable-boot-1.0.0.jar

# 2. 启动管理平台（可选：先按 axuu-flowkit-admin-ui/README.md 打包前端并拷入 static/）
java -jar axuu-flowkit-admin/build/libs/axuu-flowkit-admin-1.0.0.jar

# 3. 启动业务案例仓（可选）
java -jar axuu-flowkit-example/build/libs/axuu-flowkit-example-1.0.0.jar
```

前端独立开发模式（详见 [`axuu-flowkit-admin-ui/README.md`](./axuu-flowkit-admin-ui/README.md)）：

```bash
cd axuu-flowkit-admin-ui
pnpm install
pnpm dev                    # http://localhost:5173（代理 /api -> http://localhost:10083）
```

> **IDE 提示**：在 IntelliJ IDEA 中分别运行 `FlowKitCamundaApplication`（10081）、`FlowKitFlowableApplication`（10082）、`FlowKitAdminApplication`（10083）、`FlowKitExampleApplication`（10084）。根 [`build.gradle`](./build.gradle) 已为所有模块配置 `-parameters` 编译选项，修改根构建后请先执行 **Reload Gradle Project**。

### 第四步：访问入口与体验剧本

| 服务 | 地址 | API 文档 / 默认账号 |
|---|---|---|
| Camunda 引擎 | `http://localhost:10081` | `/swagger-ui.html` · 官方 REST `/engine-rest` |
| Flowable 引擎 | `http://localhost:10082` | `/swagger-ui.html` · 官方 REST `/process-api` 等 |
| 管理平台（后端 / 一体化 UI） | `http://localhost:10083` | `/swagger-ui.html` · 超管 `admin / admin123`，演示用户 `zhang / li / wang / keeper`（密码 `flowkit`，首次登录请改密） |
| 管理台前端（开发模式） | `http://localhost:5173` | 代理 `/api` → `10083` |
| 业务案例仓 | `http://localhost:10084` | `/ff-adapter/**`、`/api/biz/**` |

**快速体验两条核心链路**：

1. **开放接入全链路**：登录管理台 →「流程设计 → 流程模型」发布审批流 →「系统管理 → 开放接入」绑定审批流 → 业务系统免登录调用目标引擎 `POST /api/open/access-applications` → 在工作台审批通过（写入 `approved=true`）获取授权码 → 使用授权码或 `FlowkitOpenClient` 发起业务流程、办理/退回并接收办结回调 `event=process.completed`。
2. **CUSTOM 远程表单适配器**：在「流程设计 → 流程模型」导入 `axuu-flowkit-example` 下模板，表单类型选 `CUSTOM` 并绑定已内置的 `leave` / `initiation` / `grain` 适配器 → 在工作台直接拉取 `10084` 业务表单完成发起与审批。

---

## 5. 开放接入与 Java SDK

双引擎各自对外暴露完全对称的 `/api/open/**` 接口（直连目标引擎 `10081` 或 `10082`，无需经过 `admin`）。除免登录申请与状态查询外，其余运行接口通过请求头鉴权：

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
        .baseUrl("http://localhost:10082") // Flowable (:10082) 或 Camunda (:10081)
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

## 6. 技术巡展、引擎桥接与官方 REST

### 双引擎技术巡展矩阵（`/api/tour/**`）

`*-tour` 聚焦企业开发最核心的高频原生能力与双引擎独门特性对照（[ADR-0003](./docs/adr/0003-common-tech-dual-write-exclusive-tech-single-write.md)），而非 100% 穷举冷门元素或外围重型组件。启动时由 `DeploymentInitializer` 程序化部署（生产环境可设 `flowkit.tour.init-enabled=false` 关闭，不影响任何正式业务流程）：

| 能力领域 | Camunda（`:10081`） | Flowable（`:10082`） | 说明 |
|---|---|---|---|
| 网关与事件 | `t01`–`t06`（排他/并行/包容/事件网关、定时、信号、错误、补偿、升级） | `f01`–`f06`（同构对照，补偿采用 `isForCompensation + association`） | 信号在 Flowable 额外演示外部广播 `/signal` |
| 多实例与子流程 | `t07` 多实例、`t08` 嵌入/事件子流程与调用活动、`t09` 异步延续 | `f07`、`f08`、`f09` | 共性双写 |
| 脚本与 DMN 决策 | `t10` Groovy 脚本 + `amountTier`（FEEL 区间语法） | `f10` Groovy 脚本 + `fAmountTier`（UEL 单目比较 + `FIRST`） | 方言差异实证见 [ADR-0010](./docs/adr/0010-engine-dialect-and-schema.md) |
| 用户任务与表单 | `t11` 候选人/组、认领、委派、嵌入表单 | `f11` 同构 + `f22` 动态 `.form` 资源样例 | Flowable 7.1 starter 不含 FormEngine |
| 监听器与全局事件 | `t12` 执行/任务监听 + `ProcessEnginePlugin` 自定义 `HistoryEventHandler` | `f12` 执行/任务监听 + `FlowableEventListener` | Camunda 7.24 已移除旧 `delegate.event` 包 |
| 历史与清理 | `t14`（`history-level: full`，含 `details` 与原生 SQL） | `f14`（`history-level: audit`）+ `POST /api/tour/process/history-clean` | 历史清理为 Flowable 独有 |
| 作业、迁移与多租户 | `t15` 作业重试、`t16` v1→v2 迁移、`tenant-demo` 按需带租户部署 | `f15` timer/async/deadletter 三视图、`f16` 迁移、`tenant-demo` | — |
| CMMN 案例管理 | `c-tour-mini.cmmn` + `CaseService` | `f19-mini.cmmn.xml` + `CmmnEngine`（含 `manualActivationRule`） | API 风格对照 |
| 引擎独有能力 | `t17` External Task（内嵌 Worker）、Authorization、`Conditional` 条件边界、`Modification` 运行时跳转 | `f20` 运行时任意跳转（`changeActivityState`）、内置历史清理 | 退回能力在管理端与开放接口层统一抹平差异 |
| **全景综合场景（`/api/tour/showcase/**`）** | `t20-full-showcase.bpmn`（重大采购与应急熔断审批） | `f20-full-showcase.bpmn`（同构对照） | 一条流程串联脚本、DMN、多实例、候选组、非中断定时、终止事件、消息/条件边界、信号事件子流程、`ReceiveTask` 与错误+补偿 |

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
| Camunda 7 | `http://localhost:10081/engine-rest` | 默认不引入 `camunda-bpm-spring-boot-starter-webapp`；如需 Cockpit/Tasklist 可自行引入该依赖并重启（配置已预留 `/camunda` 与 `index-redirect-enabled: false`） |
| Flowable 7 | `http://localhost:10082/{process-api\|cmmn-api\|dmn-api\|idm-api}` | Flowable 7 开源版不再内置官方 Webapp，可结合本仓库管理台或 [Camunda Modeler](https://camunda.com/download/modeler/) 使用 |

### HTTP 联调脚本（`http/`）

仓库 [`http/`](./http) 目录提供 6 份 IntelliJ HTTP Client / VS Code REST Client 集合：

| 文件 | 用途 |
|---|---|
| `http/camunda.http` / `http/flowable.http` | 双引擎 `/api/tour/**` 巡展联调 |
| `http/camunda-official-rest.http` / `http/flowable-official-rest.http` | 双引擎官方 REST 演示（以 `t11` / `f11`、`DMN`、`CMMN` 为主，不产生业务脏数据） |
| `http/camunda-original.http` / `http/flowable-original.http` | 早期完整流程脚本归档（请保留 `{{}}` 变量占位） |

---

## 7. 安全与生产部署须知

1. **引擎 REST 仅限内网可达**：`10081` / `10082` 的官方 REST 与 `/api/tour/**` 不设内置鉴权（[ADR-0016](./docs/adr/0016-engine-rest-unauthenticated-on-lan.md)），生产环境必须置于内网或经网关统一收口；对外管理入口统一走 `admin`（`/api/admin/**`，JWT + RBAC），外部业务系统统一走开放接入（`/api/open/**`，授权码鉴权）。
2. **关闭演示巡展装配**：正式环境建议设置 `FLOWKIT_TOUR_INIT_ENABLED=false`（及 Camunda 侧 `flowkit.external-worker.enabled=false`），避免引擎启动时写入 `tour/*` 示例流程定义与演示账号。
3. **强制覆盖敏感配置**：上线前务必通过环境变量覆盖 `MYSQL_PASSWORD`、`HOOK_SECRET`、`JWT_SECRET`；管理端多实例部署时通过 `flowkit.security.rsa-private-key` 注入固定 PKCS#8 RSA 私钥，并修改默认种子账号密码。
4. **数据源隔离级别**：Camunda 要求事务隔离级别为 `TRANSACTION_READ_COMMITTED`（MySQL 默认 `REPEATABLE_READ` 会触发 `ENGINE-12019`），两套引擎 `application.yml` 已统一配置。
5. **Camunda 根路径与 EOL 提示**：保持 `camunda.bpm.webapp.index-redirect-enabled: false` 以免 `/` 被重定向拦截；Camunda 7 CE 已 EOL，长期生产演进请评估 [ADR-0002](./docs/adr/0002-adopt-camunda-7-24-despite-ce-eol.md) 中提到的替代方案（如 CIB seven）或直接采用本仓库的 Flowable 7 引擎。

---

## 8. 文档导航

- 领域术语表：[GLOSSARY.md](./GLOSSARY.md)
- 架构决策记录（ADR-0001 ~ ADR-0019）：[docs/adr/](./docs/adr)（含引擎 API 版本漂移实证 [ADR-0008](./docs/adr/0008-engine-api-drift.md)、配置打包规范 [ADR-0009](./docs/adr/0009-config-packaging.md) 与 BPMN/DMN/CMMN 方言差异 [ADR-0010](./docs/adr/0010-engine-dialect-and-schema.md)）
- 数据库初始化：[sql/README.md](./sql/README.md)
- Camunda 引擎子模块：[camunda-common](./axuu-flowkit-camunda/camunda-common/README.md) · [camunda-open](./axuu-flowkit-camunda/camunda-open/README.md) · [camunda-bridge](./axuu-flowkit-camunda/camunda-bridge/README.md) · [camunda-tour](./axuu-flowkit-camunda/camunda-tour/README.md) · [camunda-boot](./axuu-flowkit-camunda/camunda-boot/README.md)
- Flowable 引擎子模块：[flowable-common](./axuu-flowkit-flowable/flowable-common/README.md) · [flowable-open](./axuu-flowkit-flowable/flowable-open/README.md) · [flowable-bridge](./axuu-flowkit-flowable/flowable-bridge/README.md) · [flowable-tour](./axuu-flowkit-flowable/flowable-tour/README.md) · [flowable-boot](./axuu-flowkit-flowable/flowable-boot/README.md)
- 管理平台后端：[axuu-flowkit-admin/README.md](./axuu-flowkit-admin/README.md)
- 管理台前端：[axuu-flowkit-admin-ui/README.md](./axuu-flowkit-admin-ui/README.md)
- 开放接口 Java SDK：[axuu-flowkit-open-client/README.md](./axuu-flowkit-open-client/README.md)
- 独立业务案例仓：[axuu-flowkit-example/README.md](axuu-flowkit-example/README.md)
- 公共人事 OA 模拟：[axuu-flowkit-oa-mock/README.md](axuu-flowkit-oa-mock/README.md)

---

## 9. 开源协议

本项目采用 [Apache License 2.0](./LICENSE) 开源协议。
