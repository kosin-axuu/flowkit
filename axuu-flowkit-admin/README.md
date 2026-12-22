# axuu-flowkit-admin

FlowKit 统一运行时流程管理平台后端（默认端口 **`:10083`**，数据库 `flowkit_admin`），遵循 [ADR-0011](../docs/adr/0011-axuu-flowkit-admin-as-standalone-third-app.md) 与 [ADR-0005](../docs/adr/0005-two-isolated-engine-apps-in-one-agg-repo.md)：**零 Camunda / Flowable JAR 依赖**，仅通过 HTTP（官方引擎 REST + HMAC `/api/open/admin/**`）编排单引擎或双引擎，同时接收引擎桥接回调（`/api/admin/hooks/**`）。

---

## 1. 职责边界

- **只负责运行时流程治理与编排**：流程模型草稿与校验部署、版本管理、动态表单与远程适配器、任务工作台、实例运维、流程 BI、组织主数据（唯一权威源，[ADR-0012](../docs/adr/0012-org-master-data-as-authority.md)）、RBAC 与正交数据权限、开放接入代理与租户注册；
- **零引擎侵入与零业务域硬编码**：管理端宕机不影响引擎内已运行流程的推进；请假、立项、粮食等具体业务单据全部位于外部业务系统（示例见 `axuu-flowkit-example`），平台仅认 `CUSTOM` 远程表单适配器 HTTP 契约（[ADR-0018](../docs/adr/0018-custom-form-remote-adapters.md)）。

---

## 2. 包结构与类职责说明

源码位于 `cn.axuu.flowkit.admin`，按业务域与基础设施分为以下子包：

### 启动与基础层（根包 / `common` / `config` / `controller`）

| 包 / 类名 | 职责与作用 |
|---|---|
| `FlowKitAdminApplication` | Spring Boot 启动主类（`@SpringBootApplication` + `@MapperScan`），仅扫描管理端自身包。 |
| `common/ApiResponse` | 统一 REST 返回包装 `{ ok, data, error }`（与引擎应用同构但零依赖）。 |
| `common/BizException` | 业务校验与可控拒绝运行时异常，统一映射 HTTP 400。 |
| `common/Constants` | 管理端常量集中定义（引擎标识、状态码、角色通配符等）。 |
| `common/GlobalExceptionHandler` | 全局异常处理：透传 Spring Security `AccessDeniedException`（HTTP 403），映射 `BizException`（400）与兜底异常（500）。 |
| `config/AdminProperties` | 绑定 `flowkit.*` 配置（引擎 REST 基址、HMAC 密钥、JWT、RSA 加密、SSO、邮件开关等）。 |
| `config/MybatisPlusConfig` | MyBatis-Plus 分页插件与数据源配置。 |
| `config/SecurityConfig` | 无状态 JWT 安全过滤链：放行登录、公钥获取、`/api/admin/ping`、`/api/admin/hooks/**`（走 HMAC 验签）、`/error` 与 OpenAPI 文档，其余端点强制 Bearer JWT + `@PreAuthorize` 校验。 |
| `config/OperLogInterceptor` | 操作审计拦截器：对 `/api/admin/**` 的写操作（`POST` / `PUT` / `DELETE` / `PATCH`）自动落库 `sys_oper_log`（跳过登录与日志查询避免递归噪音）。 |
| `config/SpaWebConfig` | 一体化前端托管配置：`axuu-flowkit-admin-ui` 构建产物拷入 `resources/static/` 后，为非 `/api` 的前端 History 路由兜底返回 `index.html`，静态资源配置缓存策略。 |
| `controller/AdminPingController` | 探活与装配自检接口（`GET /api/admin/ping`），返回当前应用名与双引擎基址。 |
| `controller/HookController` | 引擎反向桥接回调入口（`POST /api/admin/hooks/{resolve-assignee\|timeout}`），前置校验 HMAC-SHA256 签名与时间戳，不走 JWT。 |

### 安全认证与权限（`security`）

| 类名 | 职责与作用 |
|---|---|
| `AuthService` | 登录认证（支持 RSA-OAEP 解密）、密码校验（`DelegatingPasswordEncoder` 兼容 `{bcrypt}` 与 `{noop}`）、改密、签发 JWT 及聚合当前登录用户菜单树与按钮权限。 |
| `JwtService` | 轻量零依赖 HS256 JWT 工具（JDK `Mac` + Jackson），Payload 仅存 `uid`/`un`/`exp`，每次请求实时加载最新权限保证改权即刻生效。 |
| `JwtAuthFilter` | 请求前置过滤器，解析 `Authorization: Bearer <token>` 并装配 `LoginPrincipal` 到 `SecurityContext`。 |
| `LoginPrincipal` | 登录主体快照，持有用户基础信息、部门 ID、权限集合 `perms` 与数据范围。 |
| `PermissionChecker` | SpEL Bean `@perm`，支撑 `@PreAuthorize("@perm.has('...')")` 校验并支持超管 `*:*:*` 通配。 |
| `DataScopeService` | 正交数据范围计算服务（`ALL` > `DEPT`（含子部门递归）> `SELF`，多角色取最宽范围），控制实例/任务可见边界。 |
| `PasswordCrypto` | 登录与改密 RSA-OAEP(SHA-256) 加解密组件：支持环境变量注入固定 PKCS#8 私钥，留空则启动自动生成 2048 位密钥对并暴露公钥接口。 |
| `NoopPasswordMigrator` | 启动自动将库内 `{noop}` 种子口令幂等迁移为 `{bcrypt}`（可通过 `flowkit.security.migrate-noop=false` 关闭）。 |
| `SsoTicketVerifier` | 可插拔 SSO 外部票据验签扩展点（SPI）：实现方注册 `@Component` 即可对接 OIDC / Keycloak / 企业单点登录。 |

### 能力注册表与通知通道（`capability` / `notify`）

| 包 / 类名 | 职责与作用 |
|---|---|
| `capability/Capability` | 单项能力元数据模型（分组 `assign`/`cc`/`fieldperm`/`formtype`/`engine`/`notify`/`hook` 与生效时机 `DEPLOY`/`RUNTIME`/`UI`）。 |
| `capability/CapabilityContributor` | 能力注册表 SPI 接口，新增派单策略或通知通道只需注册一个 `@Component` 实现类即可自动暴露给设计器。 |
| `capability/BuiltinContributors` | 内置能力清单贡献者（声明平台已支持的候选策略、抄送策略、字段权限、表单类型与引擎桥接能力）。 |
| `capability/CapabilityService` | 聚合全部贡献者并提供带 30 秒缓存的双引擎在线探活状态。 |
| `capability/CapabilitiesController` | `GET /api/admin/capabilities`，供前端设计器与驾驶舱动态消费能力注册表。 |
| `notify/NotifyChannel` | 通知通道扩展点抽象（`SITE` 站内信已内置，可扩展邮件 / 钉钉 / 企微等）。 |
| `notify/MailNotifyChannel` | 邮件通知通道占位实现与配置开关（`flowkit.mail.enabled`）。 |

### 引擎身份同步与开放接入代理（`engine` / `open`）

| 包 / 类名 | 职责与作用 |
|---|---|
| `engine/EngineIdentityClient` | 引擎身份 REST 同步抽象接口（用户、组与成员关系单向推送）。 |
| `engine/CamundaIdentityClient` | Camunda 7 `/engine-rest/user`、`/group` 身份 REST 客户端。 |
| `engine/FlowableIdentityClient` | Flowable 7 `/process-api/identity/users`、`/groups` 身份 REST 客户端。 |
| `engine/OrgSyncService` | 组织主数据 → 双引擎身份投影装配器：将角色码与 `dept-<id>` 转为引擎候选组并计算成员差异。 |
| `engine/Payloads` | 身份同步补偿任务 JSON 载荷定义。 |
| `engine/SyncTaskService` | 异步补偿队列与 5 秒定时重试调度器：引擎短时不可用时将同步任务暂存 `admin_sync_task`，恢复后自动补齐。 |
| `engine/SyncController` | 同步运维端点（查看补偿队列、手动重试、全量重放、双引擎身份回读校验）。 |
| `open/AdminOpenController` | 开放接入管理代理端点（`/api/admin/open/**`）：将管理台前端的审批流绑定、申请/授权码管理、调用审计、实例回调重发请求加 HMAC-SHA256 签名转发至对应引擎的 `/api/open/admin/**`。 |

### 组织架构与系统管理（`system/*`）

| 子包 | 类名与职责 |
|---|---|
| `system/controller` | `AuthController`（登录/公钥/当前用户信息/改密）、`UserController`（用户 CRUD 与启停）、`DeptController`（部门树 CRUD）、`RoleController`（角色与菜单/数据范围授权）、`CrudControllers`（岗位/菜单/租户三个薄 CRUD 控制器）、`NoticeController`（站内信消息中心）、`OperLogController`（操作日志分页）、`CleanupController`（超管手动触发历史表清理）。 |
| `system/service` | `SysUserService`（用户维护并触发双引擎身份同步）、`SysDeptService`（部门树维护并同步 `dept-<id>` 组）、`SysRoleService`（角色维护、菜单授权并同步角色组）、`PlainCrudService`（岗位/菜单/租户纯本地 CRUD，不同步引擎）、`OperLogService`（操作日志写入与查询）。 |
| `system/dto` | `Reqs`（系统管理模块全部请求体 record 集合）。 |
| `system/entity` | `SysUser`、`SysDept`、`SysPost`、`SysRole`、`SysMenu`、`SysTenant`、`SysUserRole`、`SysUserPost`、`SysRoleMenu`、`SysOperLog`、`SysNotifyMessage`、`SysNotifyTemplate`、`AdminSyncTask`（对应 `flowkit_admin` 组织与系统表）。 |
| `system/mapper` | 对应上述 13 张实体的 MyBatis-Plus `BaseMapper` 接口。 |

### 流程设计、工作台、实例运维与 BI（`model/*`）

| 子包 | 类名与职责 |
|---|---|
| `model/controller` | `ModelController`（模型草稿 CRUD、校验、部署、版本激活/挂起/删除、BPMN 导入/导出）、`AssetControllers`（流程分类 / 动态表单 / 定义快照 / 流程模板 CRUD）、`FormAdapterController`（CUSTOM 远程表单适配器登记）、`TaskController`（双引擎聚合待办/已办、认领、办理、加减签、转办、委派、催办）、`InstanceController`（发起流程、我发起的、流转轨迹、变量读写、退回/撤回/撤销、版本迁移、A4 HTML/PDF 审批单导出）、`CCController`（我的抄送与已读标记）、`DashboardController`（驾驶舱汇总卡片与 7 日趋势）、`BiController`（流程 BI 统计分析）。 |
| `model/service`（引擎网关） | `EngineGateway`（双引擎统一门面抽象）、`EngineCamundaClient`（Camunda 7.24 REST 客户端；带 `tenantId` 部署自动走 HMAC `POST /api/open/admin/deploy` 绕过 multipart 限制）、`EngineFlowableClient`（Flowable 7.1 REST 客户端）。 |
| `model/service`（建模校验部署） | `ModelService`（建模→校验→布局补全→策略翻译→部署→写快照→挂起旧版闭环）、`BpmnValidator`（基于内置 Camunda/Flowable 官方 XSD + 方言互斥 + 结构规则的严格校验）、`BpmnLayoutService`（服务端自动补全缺失 BPMN DI 图形坐标层）、`StrategyTranslator`（[ADR-0017](../docs/adr/0017-candidate-strategy-layered-computation.md) 候选人策略分层翻译：静态部署期展开、动态挂载 `${fkAssignListener}`）、`ModelTransferService`（单文件 / ZIP BPMN 导入导出与命名空间识别）。 |
| `model/service`（表单与工作台） | `AssetService`（分类/表单/定义快照/模板 CRUD）、`FormAdapterService`（适配器配置维护）、`BizFormAdapterClient`（HMAC 签名 HTTP 调用外部业务表单适配器）、`CustomFormService`（CUSTOM 表单与引擎实例发起/办理联合编排）、`FieldPermService`（动态表单节点级字段权限 `EDIT/READ/HIDDEN/REQUIRED` 服务端强制校验与裁剪）、`TaskService`（双引擎任务聚合、候选人/组拆查合并与办理）、`InstanceService`（带归因发起、反向 BFS 可退回节点计算、退回/撤回/撤销、迁移）、`SignService`（前/后加签与减签子任务状态机，[ADR-0014](../docs/adr/0014-sign-and-return-via-subtask-tree-and-state-change.md)）、`CcService`（节点办结按策略展开抄送人并落库）。 |
| `model/service`（回调/通知/运维/BI） | `HookService`（处理引擎 `${fkAssignListener}` 动态派单解析与 `${fkTimeoutNotifyDelegate}` 超时通知回调并落库 `bpm_hook_log`）、`FormUserDispatchJob`（`FORM_USER` 表单选人延后派单轮询执行器）、`NotifyService`（站内信模板渲染与发送）、`PrintService`（A4 审批单 HTML 渲染与 PDF 导出）、`DashboardService`（首页驾驶舱指标聚合）、`BiService`（带 30 秒缓存的双引擎历史耗时/滞留/退回率分析）、`HistoryCleanupJob`（每日 03:30 定时裁剪 4 张只增运维日志表）。 |
| `model/entity` & `model/mapper` | `BpmCategory`、`BpmModel`、`BpmDefinitionInfo`、`BpmForm`、`BpmFormAdapter`、`BpmTemplate`、`BpmInstanceStartLog`、`BpmSignTask`、`BpmCCRecord`、`BpmHookLog`、`BpmDeferredAssign` 及其 11 个 MyBatis-Plus `BaseMapper`。 |

### 内置资源（`src/main/resources/`）

- `application.yml`：管理端主配置（通过 `spring.config.import` 自动按需加载根目录 `application-local.yml`）。
- `schema/camunda/*.xsd` 与 `schema/flowable/*.xsd`：内嵌官方 BPMN 2.0 与扩展命名空间 XSD，供 `BpmnValidator` 离线严格校验。

---

## 3. 核心配置说明（`src/main/resources/application.yml`）

| 配置项 | 环境变量 | 默认值 | 说明 |
|---|---|---|---|
| `server.port` | — | `10083` | 服务端口 |
| `spring.datasource.*` | `MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_USER` / `MYSQL_PASSWORD` | `localhost:3306/flowkit_admin` | 管理端数据库（表由 `sql/03_biz_admin.sql` 初始化） |
| `flowkit.engines.camunda-base-url` | — | `http://localhost:10081/engine-rest` | Camunda 官方 REST 基址 |
| `flowkit.engines.flowable-base-url` | — | `http://localhost:10082/process-api` | Flowable 官方 REST 基址 |
| `flowkit.hook-secret` | `HOOK_SECRET` | 占位值（生产必改） | 引擎桥接回调与 `/api/open/admin/**` 代理共享 HMAC-SHA256 密钥 |
| `flowkit.jwt.secret` / `expire-minutes` | `JWT_SECRET` | 占位值 / `720` | JWT 签名密钥（生产必改）与过期分钟数 |
| `flowkit.security.login-encryption` | — | `rsa-oaep` | 口令传输加密模式（`rsa-oaep` 默认强制；`plain` 仅开发调试） |
| `flowkit.security.rsa-private-key` | `RSA_PRIVATE_KEY` | 空（自动生成） | 可选 PKCS#8 PEM 私钥（多实例部署建议固定注入） |
| `flowkit.sso.*` / `flowkit.mail.*` | — | `enabled=false` | 可插拔 SSO 与邮件通知开关 |
