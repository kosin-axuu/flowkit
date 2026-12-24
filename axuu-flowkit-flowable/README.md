# axuu-flowkit-flowable

基于 **Flowable 7.1.0 + Spring Boot 3.2.12 + JDK 17** 的独立工作流引擎服务（默认端口 `:10082`，独立库 `flowkit_flowable`）。  
与 `axuu-flowkit-camunda` 完全隔离、互不依赖；对外提供与 Camunda 端完全对称的 `/api/open/**` 开放接口（可被 `axuu-flowkit-open-client` SDK 无感切换），也可搭配 `axuu-flowkit-admin` 进行可视化建模与统一运维。

---

## 1. 子模块导航

| 子模块 | 职责定位 | 详细文档 |
|---|---|---|
| `flowable-boot` | 可执行启动入口（`:10082`）、`application.yml` 配置与 Flowable REST 装配 | [flowable-boot/README.md](./flowable-boot/README.md) |
| `flowable-open` | 单引擎开放接入层（`/api/open/**` + HMAC `/api/open/admin/**`）、7 张 `axuu_fk_open_*` 建表与节点回调/门禁配置器 | [flowable-open/README.md](./flowable-open/README.md) |
| `flowable-bridge` | 管理端桥接钩子（派单回调、超时提醒 HMAC-SHA256 推送至 `axuu-flowkit-admin`） | [flowable-bridge/README.md](./flowable-bridge/README.md) |
| `flowable-common` | 模块内公共响应信封（`ApiResponse`）与业务异常（`BizException`） | [flowable-common/README.md](./flowable-common/README.md) |
| `flowable-tour` | Flowable 7.1.0 原生技术巡展（14 项核心引擎特性示例与 10 点全景说明；生产定制打包可直接移除） | [flowable-tour/README.md](./flowable-tour/README.md) |

---

## 2. 数据库与建表开关

- **引擎原生表（`ACT_*` / `FLW_*`）**：由 `flowable.database-schema-update: true` 启动自动创建。
- **开放接入扩展表（默认前缀 `axuu_fk_`，物理表名 `axuu_fk_open_*`）**：
  - 由 `flowkit.open.database.schema-update` 控制（支持 `true` / `false` / `create` / `create-drop` / `drop-create`）；
  - 前缀由 `flowkit.open.database.table-prefix` 控制（默认 `axuu_fk_`）；
  - 生产环境若设为 `false`，手工建表脚本位于 [`flowable-open/src/main/resources/sql/`](./flowable-open/src/main/resources/sql/)（提供 `mysql` / `postgres` / `oracle` / `sqlserver` / `h2` 五种方言，均已包含完整表注释与字段注释）。

---

## 3. Flowable 7.1.0 原生 `ACT_*` / `FLW_*` 表说明

Flowable 7.1.0 沿用 Activiti 体系的 `ACT_*` 前缀，并新增了通用/事件/版本表 `FLW_*`：

### 3.1 `ACT_RE_*`（Repository 流程仓库定义表）

| 表名 | 表用途说明 |
|---|---|
| `ACT_RE_DEPLOYMENT` | 流程部署记录表（记录部署名称、分类、引擎版本、部署时间与租户 `TENANT_ID_`） |
| `ACT_RE_PROCDEF` | 流程定义表（每个 BPMN `process id` 的每个版本占一行，含 `KEY_`、`VERSION_`、`SUSPENSION_STATE_`） |
| `ACT_RE_MODEL` | Flowable 原生模型草稿表（FlowKit 管理台使用独立的 `bpm_model`，不依赖此表） |
| `ACT_PROCDEF_INFO` | 流程定义动态扩展属性表（动态修改表达式/属性用） |

### 3.2 `ACT_RU_*`（Runtime 运行时表，实例办结后自动清理）

| 表名 | 表用途说明 |
|---|---|
| `ACT_RU_EXECUTION` | 运行中的流程实例与分支执行树（根执行 `ID_ = PROC_INST_ID_`；并行分支/子流程生成子执行） |
| `ACT_RU_ACTINST` | **运行期活动节点记录表**（Flowable 6.5+ 新增，提升在途轨迹查询性能，办结后清理） |
| `ACT_RU_TASK` | **当前在办人工任务表**（待办列表核心来源，任务办结后删除） |
| `ACT_RU_IDENTITYLINK` | **运行期任务参与人/候选关系表**（存储多人候选 `USER_ID_` 与候选组 `GROUP_ID_`） |
| `ACT_RU_VARIABLE` | 运行期流程变量与任务局部变量表 |
| `ACT_RU_JOB` | 异步可执行作业表（异步服务任务、延续节点） |
| `ACT_RU_TIMER_JOB` | **定时作业表**（定时启动、定时边界/中间事件；Flowable 将普通/定时/挂起/死信作业拆分为 4 张独立表） |
| `ACT_RU_SUSPENDED_JOB` | 已挂起流程关联的暂停作业表 |
| `ACT_RU_DEADLETTER_JOB` | 重试次数耗尽的死信作业表（对应 Camunda 的 `ACT_RU_INCIDENT` 排查机制） |
| `ACT_RU_HISTORY_JOB` | 异步历史归档作业表（启用 Async History 时使用） |
| `ACT_RU_EXTERNAL_JOB` | 外部 Worker 作业表（External Worker Task） |
| `ACT_RU_EVENT_SUBSCR` | 事件订阅表（消息、信号、定时/条件事件） |
| `ACT_RU_ENTITYLINK` | 跨实例/跨案例父子实体关联表 |

### 3.3 `ACT_HI_*`（History 历史审计表，默认 `history-level: audit`）

| 表名 | 表用途说明 |
|---|---|
| `ACT_HI_PROCINST` | **历史流程实例表**（含运行中、已完结、已撤销实例；通过 `END_TIME_` 与 `DELETE_REASON_` 区分状态） |
| `ACT_HI_ACTINST` | **历史活动节点实例表**（记录流程走过的每个节点及耗时，用于流程图高亮追踪） |
| `ACT_HI_TASKINST` | **历史人工任务表**（已办任务列表核心来源，记录 `ASSIGNEE_`、`START_TIME_`、`END_TIME_`、`DURATION_`） |
| `ACT_HI_VARINST` | 历史流程变量表（实例办结后仍可读取最终变量值） |
| `ACT_HI_DETAIL` | 变量每次修改历史明细（仅 `history-level=full` 写入） |
| `ACT_HI_COMMENT` | 审批意见、退回说明、撤销备注表 |
| `ACT_HI_ATTACHMENT` | 任务/实例附件元数据表 |
| `ACT_HI_IDENTITYLINK` | 历史任务候选人/候选组快照 |
| `ACT_HI_TSK_LOG` | 任务状态变更日志表（创建、认领、改派、完成） |
| `ACT_HI_ENTITYLINK` | 历史跨实例实体关联表 |

### 3.4 `ACT_GE_*`、`ACT_ID_*`、`ACT_EVT_LOG` 与 `FLW_*`

| 表名 | 表用途说明 |
|---|---|
| `ACT_GE_BYTEARRAY` | 二进制大对象表（存储部署的 BPMN XML、流程图、序列化对象变量） |
| `ACT_GE_PROPERTY` | 引擎全局属性与版本号表 |
| `ACT_EVT_LOG` | 引擎事件日志表（默认关闭，开启事件日志后写入） |
| `ACT_ID_USER` / `ACT_ID_GROUP` / `ACT_ID_MEMBERSHIP` / `ACT_ID_PRIV` / `ACT_ID_PRIV_MAPPING` / `ACT_ID_TOKEN` / `ACT_ID_PROPERTY` | Flowable IDM 身份管理表（FlowKit 将处理人视为外部不透明字符串，不强依赖写入 `ACT_ID_*`） |
| `FLW_RU_BATCH` / `FLW_RU_BATCH_PART` | Flowable 批处理主表与分片明细表（实例迁移、批量删除等） |
| `FLW_EV_DATABASECHANGELOG` / `FLW_EV_DATABASECHANGELOGLOCK` | Flowable Event Registry（事件注册中心）Liquibase 变更日志表 |
| `FLW_EVENT_DEPLOYMENT` / `FLW_EVENT_DEFINITION` / `FLW_EVENT_RESOURCE` / `FLW_CHANNEL_DEFINITION` | Flowable Event Registry 事件与通道定义表（Kafka/RabbitMQ/JMS 集成时使用） |

### 3.5 Flowable 核心高频表关键字段速查

#### `ACT_RU_TASK`（当前在办任务）

| 字段 | 含义 |
|---|---|
| `ID_` | 任务主键 ID（UUID） |
| `PROC_INST_ID_` | 所属流程实例 ID |
| `PROC_DEF_ID_` | 所属流程定义 ID |
| `EXECUTION_ID_` | 关联执行分支 ID |
| `NAME_` | 节点名称（如「部门初审」） |
| `TASK_DEF_KEY_` | BPMN 节点定义 Key（如 `dept_review`） |
| `ASSIGNEE_` | 当前指派办理人账号（如 `zhangsan`；为空表示待认领） |
| `OWNER_` | 任务原持有人（委派场景保留原办理人） |
| `DELEGATION_` | 委派状态（`PENDING` / `RESOLVED`） |
| `CREATE_TIME_` | 任务到达/创建时间（即上一节点办结时间；REST 字段为 `createTime`） |
| `CLAIM_TIME_` | 任务被认领时间 |
| `DUE_DATE_` | 任务到期时间 |
| `SUSPENSION_STATE_` | 挂起状态（`1` 激活 / `2` 挂起） |
| `TENANT_ID_` | 引擎原生租户编码 |

#### `ACT_RU_IDENTITYLINK`（任务候选人/候选组）

| 字段 | 含义 |
|---|---|
| `ID_` | 主键 ID |
| `TYPE_` | 关联类型（`candidate` 候选 / `assignee` 办理人 / `owner` 持有人 / `participant` 参与人） |
| `USER_ID_` | 候选人账号（多人候选时每人一行；REST 字段为 `user`） |
| `GROUP_ID_` | 候选组编码（REST 字段为 `group`） |
| `TASK_ID_` | 关联任务 ID（`ACT_RU_TASK.ID_`） |

#### `ACT_HI_PROCINST`（历史流程实例）

| 字段 | 含义 |
|---|---|
| `PROC_INST_ID_` | 流程实例 ID |
| `BUSINESS_KEY_` | 外部业务单据号 |
| `PROC_DEF_ID_` | 流程定义 ID |
| `START_USER_ID_` | 发起人账号 |
| `START_TIME_` / `END_TIME_` / `DURATION_` | 开始时间、结束时间（为空表示运行中）、耗时（毫秒） |
| `DELETE_REASON_` | 撤销/终止原因（非空表示该实例被手动撤销/终止，对应 FlowKit 状态 `CANCELLED`） |
| `TENANT_ID_` | 引擎原生租户编码 |

---

## 4. 开放接入扩展表 `axuu_fk_open_*`（7 张表完整注释）

> 下表逻辑名以 `open_*` 表示；在默认配置 `flowkit.open.database.table-prefix=axuu_fk_` 下，实际物理表名为 **`axuu_fk_open_*`**（与 Camunda 端表结构完全对称）。完整多方言建表脚本（含同款表注释与字段注释）见 [`flowable-open/src/main/resources/sql/`](./flowable-open/src/main/resources/sql/)。

### 4.1 `axuu_fk_open_access_apply` — 外部系统开放接入申请记录表

| 字段名 | 类型（MySQL） | 必填 | 字段说明 |
|---|---|---|---|
| `id` | `BIGINT` | 是 | 主键 ID（自增） |
| `apply_no` | `VARCHAR(32)` | 是 | 接入申请单号（唯一索引，如 `AP-20261224-XXXX`） |
| `system_code` | `VARCHAR(64)` | 是 | 接入业务系统唯一编码（如 `erp` / `oa` / `crm`） |
| `system_name` | `VARCHAR(128)` | 是 | 接入业务系统名称 |
| `clients` | `VARCHAR(64)` | 是 | 申请允许的调用端列表，逗号分隔（`web` / `app` / `server`） |
| `actions` | `VARCHAR(512)` | 是 | 申请的动作权限 Scope 列表，逗号分隔（如 `instance:start,task:complete`） |
| `reason` | `VARCHAR(500)` | 是 | 接入申请说明 |
| `owner` | `VARCHAR(64)` | 是 | 接入系统负责人账号 |
| `callback_url` | `VARCHAR(512)` | 否 | 审批结果及默认业务流程回调地址（`http`/`https`） |
| `env` | `VARCHAR(16)` | 是 | 目标接入环境（`dev` / `test` / `prod`） |
| `tenant_id` | `VARCHAR(32)` | 否 | 可选绑定的引擎原生租户编码（留空表示使用公共流程） |
| `status` | `VARCHAR(16)` | 是 | 申请单状态：`PENDING`=审批中 / `APPROVED`=已通过 / `REJECTED`=已驳回 |
| `process_instance_id` | `VARCHAR(64)` | 否 | 关联的引擎审批流程实例 ID |
| `definition_id` | `VARCHAR(64)` | 否 | 发起审批时使用的流程定义 ID |
| `grant_id` | `BIGINT` | 否 | 审批通过后生成的授权记录 ID（关联 `open_app_grant.id`） |
| `callback_status` | `VARCHAR(16)` | 否 | 审批结果回调投递状态：`NONE` / `OK` / `FAIL` |
| `callback_error` | `VARCHAR(255)` | 否 | 最近一次回调失败的错误信息 |
| `callback_retries` | `INT` | 是 | 审批结果回调已重试次数 |
| `decided_at` | `DATETIME` | 否 | 审批通过或驳回的决策时间 |
| `created_at` | `DATETIME` | 否 | 申请创建时间 |

### 4.2 `axuu_fk_open_app_grant` — 外部应用开放接口授权码表

| 字段名 | 类型（MySQL） | 必填 | 字段说明 |
|---|---|---|---|
| `id` | `BIGINT` | 是 | 主键 ID（自增） |
| `apply_id` | `BIGINT` | 是 | 来源接入申请 ID（关联 `open_access_apply.id`） |
| `system_code` | `VARCHAR(64)` | 是 | 已授权业务系统编码 |
| `env` | `VARCHAR(16)` | 是 | 授权生效环境（`dev` / `test` / `prod`） |
| `tenant_id` | `VARCHAR(32)` | 否 | 绑定的引擎原生租户编码（留空表示公共流程） |
| `clients` | `VARCHAR(64)` | 是 | 允许的调用端列表，逗号分隔 |
| `actions` | `VARCHAR(512)` | 是 | 已授予的接口动作 Scope 列表，逗号分隔 |
| `callback_url` | `VARCHAR(512)` | 否 | 该应用的默认办结/节点/通知回调地址 |
| `code_prefix` | `VARCHAR(16)` | 是 | 授权码前缀（唯一索引，如 `fk_a1b2c3d4`，用于快速定位与脱敏展示） |
| `code_hash` | `CHAR(64)` | 是 | 完整授权码的 SHA-256 十六进制哈希（运行时鉴权比对用） |
| `plain_code` | `VARCHAR(80)` | 否 | 临时明文授权码（供首次回调交付或管理员复制一次，交付后清空为 `NULL`） |
| `status` | `TINYINT` | 是 | 授权状态：`1`=有效 / `0`=已吊销 |
| `expires_at` | `DATETIME` | 是 | 授权过期时间 |
| `created_at` | `DATETIME` | 否 | 授权签发时间 |

### 4.3 `axuu_fk_open_api_audit` — 开放接口调用审计日志表

| 字段名 | 类型（MySQL） | 必填 | 字段说明 |
|---|---|---|---|
| `id` | `BIGINT` | 是 | 主键 ID（自增） |
| `system_code` | `VARCHAR(64)` | 否 | 调用方业务系统编码 |
| `client` | `VARCHAR(16)` | 否 | 调用端标识（请求头 `X-FK-Client`） |
| `operator` | `VARCHAR(64)` | 否 | 业务操作人账号（请求头 `X-FK-Operator`） |
| `action` | `VARCHAR(64)` | 否 | 调用动作标识（对应 `OpenScopes`） |
| `business_key` | `VARCHAR(128)` | 否 | 关联的业务单据号 |
| `ok` | `TINYINT` | 是 | 本次调用是否成功：`1`=成功 / `0`=失败 |
| `error_msg` | `VARCHAR(255)` | 否 | 失败时的错误摘要 |
| `created_at` | `DATETIME` | 否 | 调用发生时间 |

### 4.4 `axuu_fk_open_idempotency` — 开放接口发起流程幂等控制表

| 字段名 | 类型（MySQL） | 必填 | 字段说明 |
|---|---|---|---|
| `id` | `BIGINT` | 是 | 主键 ID（自增） |
| `grant_id` | `BIGINT` | 是 | 调用方授权 ID（关联 `open_app_grant.id`） |
| `idem_key` | `VARCHAR(64)` | 是 | 幂等键（请求头 `Idempotency-Key`，同一授权下唯一） |
| `response_json` | `TEXT` | 否 | 首次发起成功的响应 JSON 快照（重复请求直接原样返回） |
| `created_at` | `DATETIME` | 否 | 幂等记录创建时间 |

### 4.5 `axuu_fk_open_biz_instance` — 开放接入业务流程实例索引与办结回调状态表

| 字段名 | 类型（MySQL） | 必填 | 字段说明 |
|---|---|---|---|
| `id` | `BIGINT` | 是 | 主键 ID（自增） |
| `grant_id` | `BIGINT` | 是 | 发起该实例的应用授权 ID |
| `system_code` | `VARCHAR(64)` | 是 | 归属业务系统编码 |
| `env` | `VARCHAR(16)` | 是 | 归属环境（`dev` / `test` / `prod`） |
| `tenant_id` | `VARCHAR(32)` | 否 | 所属引擎租户编码 |
| `process_instance_id` | `VARCHAR(64)` | 是 | 引擎流程实例 ID（全局唯一） |
| `process_key` | `VARCHAR(64)` | 是 | 流程定义 Key |
| `process_name` | `VARCHAR(128)` | 否 | 流程定义名称 |
| `business_key` | `VARCHAR(128)` | 是 | 外部业务单据号 |
| `start_user` | `VARCHAR(64)` | 是 | 流程发起人账号（`X-FK-Operator`） |
| `callback_url` | `VARCHAR(512)` | 否 | 本实例专属回调地址（未传时继承 `open_app_grant.callback_url`） |
| `status` | `VARCHAR(16)` | 是 | 实例状态：`RUNNING`=运行中 / `COMPLETED`=已办结 / `CANCELLED`=已撤销 |
| `approved` | `TINYINT` | 否 | 最终审批结论：`1`=通过 / `0`=驳回 / `NULL`=无布尔审批结论 |
| `callback_status` | `VARCHAR(16)` | 否 | 办结回调投递状态：`NONE` / `OK` / `FAIL` |
| `callback_error` | `VARCHAR(255)` | 否 | 办结回调最近一次失败原因 |
| `callback_retries` | `INT` | 是 | 办结回调已重试次数（上限 5 次） |
| `finished_at` | `DATETIME` | 否 | 流程实例办结时间 |
| `created_at` | `DATETIME` | 否 | 流程实例发起时间 |

### 4.6 `axuu_fk_open_sign_task` — 开放接口任务前后加签记录表

| 字段名 | 类型（MySQL） | 必填 | 字段说明 |
|---|---|---|---|
| `id` | `BIGINT` | 是 | 主键 ID（自增） |
| `process_instance_id` | `VARCHAR(64)` | 是 | 所属流程实例 ID |
| `parent_task_id` | `VARCHAR(64)` | 是 | 被加签的父任务 ID |
| `parent_name` | `VARCHAR(255)` | 否 | 父任务节点名称 |
| `sub_task_id` | `VARCHAR(64)` | 是 | 生成的加签子任务 ID（唯一） |
| `sign_type` | `VARCHAR(16)` | 是 | 加签类型：`before`=前加签（子任务先办） / `after`=后加签（父任务后办） |
| `original_assignee` | `VARCHAR(64)` | 否 | 父任务原办理人账号 |
| `assignee` | `VARCHAR(64)` | 否 | 被加签人账号 |
| `status` | `VARCHAR(16)` | 是 | 加签子任务状态：`WAIT`=待办理 / `DONE`=已办结 / `REMOVED`=已减签 |
| `reason` | `VARCHAR(500)` | 否 | 加签说明/原因 |
| `creator` | `VARCHAR(64)` | 否 | 发起加签的操作人账号 |
| `created_at` | `DATETIME` | 否 | 加签创建时间 |

### 4.7 `axuu_fk_open_cc_record` — 开放接口流程抄送记录表

| 字段名 | 类型（MySQL） | 必填 | 字段说明 |
|---|---|---|---|
| `id` | `BIGINT` | 是 | 主键 ID（自增） |
| `system_code` | `VARCHAR(64)` | 是 | 归属业务系统编码 |
| `env` | `VARCHAR(16)` | 是 | 归属环境（`dev` / `test` / `prod`） |
| `process_instance_id` | `VARCHAR(64)` | 是 | 关联流程实例 ID |
| `business_key` | `VARCHAR(128)` | 否 | 关联业务单据号 |
| `process_name` | `VARCHAR(128)` | 否 | 关联流程名称 |
| `user_name` | `VARCHAR(64)` | 是 | 被抄送人账号 |
| `from_user` | `VARCHAR(64)` | 是 | 发起抄送的操作人账号 |
| `reason` | `VARCHAR(500)` | 否 | 抄送附言/说明 |
| `read_flag` | `TINYINT` | 是 | 已读状态：`0`=未读 / `1`=已读 |
| `created_at` | `DATETIME` | 否 | 抄送时间 |
