# camunda-open

Camunda 7 单引擎开放接入模块：直接调用 Camunda 原生 Java API 对外提供标准化的 `/api/open/**` 业务运行接口与 HMAC-SHA256 保护的 `/api/open/admin/**` 管理接口，不依赖 `axuu-flowkit-admin` 即可独立运行。

---

## 1. 包结构与类职责说明

所有源码位于 `cn.axuu.flowkit.camunda.open`，按职责分为 **7 个子包**：

### `config` — 配置属性、Web 装配、OpenAPI 与异常映射

| 类名 | 职责与作用 |
|---|---|
| `OpenDatabaseProperties` | 绑定 `flowkit.open.database.*` 配置属性（`schema-update`、`type`、`table-prefix`、`schema-name`、`jdbc-batch-processing`），并对 `schema-update` 合法值做启动校验。 |
| `OpenWebConfig` | Spring MVC 配置类：将 `OpenApiInterceptor` 挂载到 `/api/open/**` 路径，并开启 `@EnableScheduling` 驱动定时巡检任务。 |
| `OpenSwaggerConfig` | SpringDoc OpenAPI 扩展（仅在类路径存在 `springdoc-openapi` 时生效）：自动为 `/api/open/**` 接口注入 `X-FK-App`、`X-FK-Client`、`X-FK-Operator` 或 HMAC 鉴权请求头文档。 |
| `OpenExceptionHandler` | 作用域限定在 `cn.axuu.flowkit.camunda.open` 的全局异常处理器：将 `BizException` 统一映射为 HTTP 400、其余异常映射为 HTTP 500，并同步写入审计上下文错误信息。 |

### `web` — HTTP 控制层（对外接口入口）

| 类名 | 职责与作用 |
|---|---|
| `OpenAccessController` | **免登录接入申请入口**（`/api/open/access-applications/**`）：供外部业务系统提交接入申请、查询申请审批状态（不含明文授权码）。 |
| `OpenRuntimeController` | **流程实例与任务运行入口**（`/api/open/instances/**`、`/api/open/tasks/**`）：提供幂等发起、查询实例/任务/轨迹/变量、变量写入、认领/取消认领、办理、可退回节点查询、退回、撤回、转办、委派/归还、前后加签/减签、催办、抄送等全套接口。 |
| `OpenAdminController` | **管理代理入口**（`/api/open/admin/**`，HMAC-SHA256 验签）：供 `axuu-flowkit-admin` 或单引擎运维脚本绑定接入审批流、审核交付/吊销授权码、检索审计日志与实例、重发回调、查询 Scope 清单，以及调用 Camunda 原生 Java API 完成带可选 `tenantId` 的 BPMN 部署。 |

### `security` — 鉴权拦截、请求上下文与权限常量

| 类名 | 职责与作用 |
|---|---|
| `OpenApiInterceptor` | `/api/open/**` 核心拦截器：对免登录路径放行；对 `/api/open/admin/**` 执行时间戳窗口与 HMAC-SHA256 验签；对运行接口校验 `X-FK-App` 授权码、调用端 `X-FK-Client`、动作 Scope 与 `X-FK-Operator`，建立 `OpenContext` 并在请求结束时落库 `open_api_audit` 调用审计。 |
| `OpenContext` | 基于 `ThreadLocal` 的单次调用上下文容器，承载 `grantId`、`systemCode`、`env`、`tenantId`、`callbackUrl`、`client`、`operator`、`action`、`businessKey` 与 `errorMsg`，请求结束后由拦截器清理。 |
| `OpenScopes` | 集中定义开放接口可申请的 13 项动作权限常量（`instance:*` / `task:*`）、调用端（`web` / `app` / `server`）与环境标识（`dev` / `test` / `prod`）。 |

### `dto` — 请求契约定义

| 类名 | 职责与作用 |
|---|---|
| `OpenRequests` | 以强类型 Java `record` 定义 `/api/open/**` 与 `/api/open/admin/**` 全部请求体（带完整 OpenAPI `@Schema` / `@ArraySchema` 注解与 `toMap()` 转换方法）。 |

### `service` — 业务编排与后台定时结算

| 类名 | 职责与作用 |
|---|---|
| `OpenAccessService` | 接入生命周期编排：保存接入审批流绑定、发起接入审批流程、校验授权码与权限范围、审批通过后签发 365 天授权码（库内仅存 SHA-256 哈希，明文回调成功或管理员确认交付后清除）、吊销授权、审批结果回调与重试。 |
| `OpenRuntimeService` | 运行时业务编排：校验租户与归属隔离、处理 `Idempotency-Key` 发起幂等、组合调用引擎与 `OpenStore` 完成任务认领/办理/退回/撤回/转办/委派/加减签/催办/抄送、以及业务流程办结状态落库与 `process.completed` 回调推送。 |
| `OpenSettleJob` | 定时巡检任务（默认每 8 秒）：轮询未结接入审批流与在途业务流，检测到办结后触发发码/终态落库及失败回调自动重试（最多 5 次）。 |

### `engine` — 引擎原生 API 适配与 BPMN 拓扑算法

| 类名 | 职责与作用 |
|---|---|
| `OpenEngineAdapter` | Camunda 原生 Java API 适配层：统一封装 `RepositoryService`、`RuntimeService`、`TaskService`、`HistoryService`、`IdentityService`，屏蔽版本查询、租户部署、流程发起、任务修改（`createProcessInstanceModification` 退回/撤回）、子任务加签、轨迹与变量查询等底层细节。 |
| `OpenBpmnHelper` | BPMN 2.0 XML 图算法工具：解析 `<userTask>` 与 `<sequenceFlow>`，提供正向可达性校验（防非法跳转）及反向 BFS 计算当前节点可退回的上游审批节点列表。 |

### `org` — 组织目录提供者（SELF_MANAGED / PUBLIC_OA 双路由）

| 类名 | 职责与作用 |
|---|---|
| `OrgDirectoryProvider` | 引擎运行期组织目录 SPI：用户/角色/部门/岗位有效性、处理人令牌与候选组校验、部门负责人解析、角色/部门组解析、数据范围与目录列表。 |
| `LocalDbOrgProvider` | `SELF_MANAGED` 适配器：只读现有 `open_org_*` 表，并把 `dept-<部门编码>` 加入候选组。 |
| `ExternalOaOrgProvider` | `PUBLIC_OA` 适配器：HTTP 调公司公共人事 OA `/api/oa/**`，短 TTL 缓存 + 可选 HMAC-SHA256；OA 不可达且缓存未命中/过期时立即抛出业务异常（fail-closed）。 |
| `OpenOrgRouter` | 按 `OpenContext.orgMode`（或流程变量 `_flowkit_org_mode`）路由到本地或外部提供者；`identity.mode=managed` 继续作为总校验开关。 |

### `store` — 引擎库绑定、多方言建表与持久化

| 类名 | 职责与作用 |
|---|---|
| `OpenDbSupport` | 引擎数据库支持层：优先绑定 Camunda 引擎实际使用的 `DataSource` 防止多数据源错库；自动探测数据库方言（`mysql` / `postgres` / `oracle` / `sqlserver` / `h2`）；统一封装跨库分页/限流 SQL、自增主键列、表名 `schemaName` + `tablePrefix` 限定及标准 JDBC `DatabaseMetaData` 表/列存在性检查。 |
| `OpenSchemaInitializer` | 12 张 `open_*` 表（7 张核心运行表 + 5 张引擎自治组织/权限表）的生命周期初始化器：按 `flowkit.open.database.schema-update` 的 5 种模式加载并按需重写 `classpath:sql/open-schema-{type}.sql` 执行建表/删表。 |
| `OpenStore` | 7 张开放接入核心表的纯 `JdbcTemplate` 持久化仓库（零 MyBatis-Plus 依赖）。 |
| `OpenOrgStore` | 5 张引擎自治组织/人员/角色/数据权限表（`open_org_*`）的纯 `JdbcTemplate` 持久化仓库。 |

---

## 2. 数据库配置与手工建表脚本

本模块通过 `flowkit.open.database.*` 提供与 `camunda.bpm.database.*` 对齐的 5 项配置：

| 配置项 | 环境变量 | 默认值 | 说明 |
|---|---|---|---|
| `flowkit.open.access-process-key` | `FLOWKIT_OPEN_ACCESS_PROCESS_KEY` | 空 | 接入申请使用的审批流程定义 key（替代原 `open_flow_binding` 表；亦支持管理端运行时动态覆盖） |
| `flowkit.open.database.schema-update` | `FLOWKIT_OPEN_DATABASE_SCHEMA_UPDATE` | `true` | 建表策略：`true`（缺表自动建）/ `false`（不执行 DDL）/ `create` / `create-drop`（关闭时删表）/ `drop-create`（先删后建） |
| `flowkit.open.database.type` | `FLOWKIT_OPEN_DATABASE_TYPE` | 空（自动探测） | 显式指定数据库方言：`mysql` / `postgres` / `oracle` / `sqlserver` / `h2` |
| `flowkit.open.database.table-prefix` | `FLOWKIT_OPEN_DATABASE_TABLE_PREFIX` | 空 | 可选表名前缀（如 `fk_` → `fk_open_access_apply`） |
| `flowkit.open.database.schema-name` | `FLOWKIT_OPEN_DATABASE_SCHEMA_NAME` | 空 | 可选独立数据库 Schema 名 |
| `flowkit.open.database.jdbc-batch-processing` | `FLOWKIT_OPEN_DATABASE_JDBC_BATCH_PROCESSING` | `true` | 是否开启批量抄送的 JDBC 批处理写入 |
| `flowkit.open.identity.mode` | `FLOWKIT_OPEN_IDENTITY_MODE` | `external` | 组织身份模式：`external`（默认，不强制，使用方自管组织不校验处理人）/ `managed`（启用引擎内置人员、组织、角色与数据权限） |
| `flowkit.open.identity.validate-on-start` | `FLOWKIT_OPEN_IDENTITY_VALIDATE_ON_START` | `true` | `managed` 模式下发起流程时是否预校验 `nodeAssignees` 与 BPMN 处理人变量 |
| `flowkit.open.identity.validate-on-task` | `FLOWKIT_OPEN_IDENTITY_VALIDATE_ON_TASK` | `true` | `managed` 模式下任务创建时是否二次校验（含每节点审批后动态指定的下一节点处理人及中途停用） |
| `flowkit.open.identity.invalid-assignee-policy` | `FLOWKIT_OPEN_IDENTITY_INVALID_POLICY` | `REJECT` | 任务到达时处理人无效/已停用的兜底策略：`REJECT`（阻断）/ `LEADER`（转部门负责人）/ `UNASSIGNED`（留空待转办） |
| `flowkit.open.identity.sync-native-identity` | `FLOWKIT_OPEN_IDENTITY_SYNC_NATIVE` | `true` | 是否将 `open_org_*` 自动单向投影至本引擎原生 `ACT_ID_*` 表 |
| `flowkit.open.org-directory.base-url` | `FLOWKIT_OA_BASE_URL` | `http://localhost:10085` | `PUBLIC_OA` 模式的公司公共人事 OA 基址；留空或不可达时 fail-closed |
| `flowkit.open.org-directory.auth-secret` | `FLOWKIT_OA_AUTH_SECRET` | 空 | 与 OA `/api/oa/**` 共享的 HMAC-SHA256 密钥 |
| `flowkit.open.org-directory.cache-ttl` | `FLOWKIT_OA_CACHE_TTL` | `30s` | 人员/角色/部门/岗位查询缓存 TTL，0 表示不缓存 |
| `flowkit.open.org-directory.connect-timeout-ms` | `FLOWKIT_OA_CONNECT_TIMEOUT_MS` | `2000` | 调 OA 的连接超时 |
| `flowkit.open.org-directory.read-timeout-ms` | `FLOWKIT_OA_READ_TIMEOUT_MS` | `3000` | 调 OA 的读取超时 |

> **事件通知回调（替代原 `open_notify_record` 表）**：撤回（`bpm_process_withdraw`）、退回（`bpm_task_return`）、催办（`bpm_task_urge`）、加签（`bpm_task_sign`）与抄送（`bpm_process_cc`）不再写入引擎表，而是在事务提交后异步 POST JSON 到业务实例的 `callbackUrl`（`event="process.notify"`，含 `notifyType`、`receivers`、`title`、`content` 等字段，内置 3 次退避重试）。

当生产环境将 `flowkit.open.database.schema-update` 设为 `false` 时，可直接复制本模块 `src/main/resources/sql/` 下对应方言的建表脚本手动执行：

- MySQL / MariaDB：`src/main/resources/sql/open-schema-mysql.sql`
- PostgreSQL / KingbaseES / OpenGauss：`src/main/resources/sql/open-schema-postgres.sql`
- Oracle 12c+ / 达梦 DM8：`src/main/resources/sql/open-schema-oracle.sql`
- Microsoft SQL Server：`src/main/resources/sql/open-schema-sqlserver.sql`
- H2 2.x：`src/main/resources/sql/open-schema-h2.sql`
