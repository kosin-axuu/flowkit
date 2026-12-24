-- ============================================================================
-- FlowKit 开放接入（flowable-open）7 张轻量扩展表建表脚本
-- 适用数据库：Microsoft SQL Server 2012+
--
-- 说明：
--   1. 默认 flowkit.open.database.schema-update=true 时，OpenSchemaInitializer 会按
--      table-prefix（默认 axuu_fk_）与 schema-name 自动重写表名并幂等执行本脚本；
--   2. 若生产环境设为 flowkit.open.database.schema-update=false，请复制本文件并按需
--      为表名加上前缀（如 axuu_fk_open_access_apply）后在引擎库手动执行。
-- ============================================================================

-- 1. 外部系统开放接入申请记录表（默认物理表名：axuu_fk_open_access_apply）
IF OBJECT_ID(N'open_access_apply', N'U') IS NULL
CREATE TABLE open_access_apply (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,               -- 主键 ID
  apply_no NVARCHAR(32) NOT NULL,                    -- 接入申请单号（唯一）
  system_code NVARCHAR(64) NOT NULL,                 -- 接入业务系统唯一编码
  system_name NVARCHAR(128) NOT NULL,                -- 接入业务系统名称
  clients NVARCHAR(64) NOT NULL,                     -- 允许的调用端列表，逗号分隔（web / app / server）
  actions NVARCHAR(512) NOT NULL,                    -- 申请的动作权限 Scope 列表，逗号分隔
  reason NVARCHAR(500) NOT NULL,                     -- 接入申请说明
  owner NVARCHAR(64) NOT NULL,                       -- 接入系统负责人账号
  callback_url NVARCHAR(512) NULL,                   -- 审批结果及默认业务流程回调地址（http/https）
  env NVARCHAR(16) NOT NULL,                         -- 目标接入环境（dev / test / prod）
  tenant_id NVARCHAR(32) NULL,                       -- 可选绑定的引擎原生租户编码（留空表示公共流程）
  status NVARCHAR(16) NOT NULL DEFAULT N'PENDING',   -- 申请单状态：PENDING=审批中 / APPROVED=已通过 / REJECTED=已驳回
  process_instance_id NVARCHAR(64) NULL,             -- 关联的引擎审批流程实例 ID
  definition_id NVARCHAR(64) NULL,                   -- 发起审批时使用的流程定义 ID
  grant_id BIGINT NULL,                              -- 审批通过后生成的授权记录 ID
  callback_status NVARCHAR(16) NULL,                 -- 审批结果回调投递状态：NONE / OK / FAIL
  callback_error NVARCHAR(255) NULL,                 -- 最近一次回调失败错误信息
  callback_retries INT NOT NULL DEFAULT 0,           -- 审批结果回调已重试次数
  decided_at DATETIME2 NULL,                         -- 审批决策时间
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP,    -- 申请创建时间
  CONSTRAINT uk_open_apply_no UNIQUE (apply_no)
);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_apply_status' AND object_id = OBJECT_ID(N'open_access_apply'))
CREATE INDEX idx_open_apply_status ON open_access_apply (status, id);

-- 2. 外部应用开放接口授权码表（默认物理表名：axuu_fk_open_app_grant）
IF OBJECT_ID(N'open_app_grant', N'U') IS NULL
CREATE TABLE open_app_grant (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,               -- 主键 ID
  apply_id BIGINT NOT NULL,                          -- 来源接入申请 ID
  system_code NVARCHAR(64) NOT NULL,                 -- 已授权业务系统编码
  env NVARCHAR(16) NOT NULL,                         -- 授权生效环境（dev / test / prod）
  tenant_id NVARCHAR(32) NULL,                       -- 绑定的引擎原生租户编码（留空表示公共流程）
  clients NVARCHAR(64) NOT NULL,                     -- 允许的调用端列表，逗号分隔
  actions NVARCHAR(512) NOT NULL,                    -- 已授予的接口动作 Scope 列表，逗号分隔
  callback_url NVARCHAR(512) NULL,                   -- 默认办结/节点/通知回调地址
  code_prefix NVARCHAR(16) NOT NULL,                 -- 授权码前缀（唯一索引，用于快速定位与脱敏展示）
  code_hash CHAR(64) NOT NULL,                       -- 完整授权码 SHA-256 十六进制哈希
  plain_code NVARCHAR(80) NULL,                      -- 临时明文授权码（交付后清空为 NULL）
  status SMALLINT NOT NULL DEFAULT 1,                -- 授权状态：1=有效 / 0=已吊销
  expires_at DATETIME2 NOT NULL,                     -- 授权过期时间
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP,    -- 授权签发时间
  CONSTRAINT uk_open_grant_prefix UNIQUE (code_prefix)
);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_grant_apply' AND object_id = OBJECT_ID(N'open_app_grant'))
CREATE INDEX idx_open_grant_apply ON open_app_grant (apply_id);

-- 3. 开放接口调用审计日志表（默认物理表名：axuu_fk_open_api_audit）
IF OBJECT_ID(N'open_api_audit', N'U') IS NULL
CREATE TABLE open_api_audit (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,               -- 主键 ID
  system_code NVARCHAR(64) NULL,                     -- 调用方业务系统编码
  client NVARCHAR(16) NULL,                          -- 调用端标识（X-FK-Client）
  operator NVARCHAR(64) NULL,                        -- 业务操作人账号（X-FK-Operator）
  action NVARCHAR(64) NULL,                          -- 调用动作标识（对应 OpenScopes）
  business_key NVARCHAR(128) NULL,                   -- 关联业务单据号
  ok SMALLINT NOT NULL DEFAULT 1,                    -- 调用是否成功：1=成功 / 0=失败
  error_msg NVARCHAR(255) NULL,                      -- 失败时的错误摘要
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP     -- 调用发生时间
);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_audit_created' AND object_id = OBJECT_ID(N'open_api_audit'))
CREATE INDEX idx_open_audit_created ON open_api_audit (created_at);

-- 4. 开放接口发起流程幂等控制表（默认物理表名：axuu_fk_open_idempotency）
IF OBJECT_ID(N'open_idempotency', N'U') IS NULL
CREATE TABLE open_idempotency (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,               -- 主键 ID
  grant_id BIGINT NOT NULL,                          -- 调用方授权 ID
  idem_key NVARCHAR(64) NOT NULL,                    -- 幂等键（Idempotency-Key，同一授权下唯一）
  response_json NVARCHAR(MAX) NULL,                  -- 首次发起成功的响应 JSON 快照
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP,    -- 幂等记录创建时间
  CONSTRAINT uk_open_idem_grant_key UNIQUE (grant_id, idem_key)
);

-- 5. 开放接入业务流程实例索引与办结回调状态表（默认物理表名：axuu_fk_open_biz_instance）
IF OBJECT_ID(N'open_biz_instance', N'U') IS NULL
CREATE TABLE open_biz_instance (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,               -- 主键 ID
  grant_id BIGINT NOT NULL,                          -- 发起该实例的应用授权 ID
  system_code NVARCHAR(64) NOT NULL,                 -- 归属业务系统编码
  env NVARCHAR(16) NOT NULL,                         -- 归属环境（dev / test / prod）
  tenant_id NVARCHAR(32) NULL,                       -- 所属引擎租户编码
  process_instance_id NVARCHAR(64) NOT NULL,         -- 引擎流程实例 ID（全局唯一）
  process_key NVARCHAR(64) NOT NULL,                 -- 流程定义 Key
  process_name NVARCHAR(128) NULL,                   -- 流程定义名称
  business_key NVARCHAR(128) NOT NULL,               -- 外部业务单据号
  start_user NVARCHAR(64) NOT NULL,                  -- 流程发起人账号
  callback_url NVARCHAR(512) NULL,                   -- 本实例专属回调地址
  status NVARCHAR(16) NOT NULL DEFAULT N'RUNNING',   -- 实例状态：RUNNING=运行中 / COMPLETED=已办结 / CANCELLED=已撤销
  approved SMALLINT NULL,                            -- 最终审批结论：1=通过 / 0=驳回 / NULL=无结论
  callback_status NVARCHAR(16) NULL,                 -- 办结回调投递状态：NONE / OK / FAIL
  callback_error NVARCHAR(255) NULL,                 -- 办结回调最近一次失败原因
  callback_retries INT NOT NULL DEFAULT 0,           -- 办结回调已重试次数
  finished_at DATETIME2 NULL,                        -- 流程实例办结时间
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP,    -- 流程实例发起时间
  CONSTRAINT uk_open_biz_pid UNIQUE (process_instance_id)
);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_biz_sys_bk' AND object_id = OBJECT_ID(N'open_biz_instance'))
CREATE INDEX idx_open_biz_sys_bk ON open_biz_instance (system_code, env, business_key);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_biz_status' AND object_id = OBJECT_ID(N'open_biz_instance'))
CREATE INDEX idx_open_biz_status ON open_biz_instance (status, id);

-- 6. 开放接口任务前后加签记录表（默认物理表名：axuu_fk_open_sign_task）
IF OBJECT_ID(N'open_sign_task', N'U') IS NULL
CREATE TABLE open_sign_task (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,               -- 主键 ID
  process_instance_id NVARCHAR(64) NOT NULL,         -- 所属流程实例 ID
  parent_task_id NVARCHAR(64) NOT NULL,              -- 被加签的父任务 ID
  parent_name NVARCHAR(255) NULL,                    -- 父任务节点名称
  sub_task_id NVARCHAR(64) NOT NULL,                 -- 生成的加签子任务 ID（唯一）
  sign_type NVARCHAR(16) NOT NULL,                   -- 加签类型：before=前加签 / after=后加签
  original_assignee NVARCHAR(64) NULL,               -- 父任务原办理人账号
  assignee NVARCHAR(64) NULL,                        -- 被加签人账号
  status NVARCHAR(16) NOT NULL DEFAULT N'WAIT',      -- 加签子任务状态：WAIT=待办 / DONE=已办结 / REMOVED=已减签
  reason NVARCHAR(500) NULL,                         -- 加签说明/原因
  creator NVARCHAR(64) NULL,                         -- 发起加签的操作人账号
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP,    -- 加签创建时间
  CONSTRAINT uk_open_sign_sub UNIQUE (sub_task_id)
);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_sign_parent' AND object_id = OBJECT_ID(N'open_sign_task'))
CREATE INDEX idx_open_sign_parent ON open_sign_task (parent_task_id, status);

-- 7. 开放接口流程抄送记录表（默认物理表名：axuu_fk_open_cc_record）
IF OBJECT_ID(N'open_cc_record', N'U') IS NULL
CREATE TABLE open_cc_record (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,               -- 主键 ID
  system_code NVARCHAR(64) NOT NULL,                 -- 归属业务系统编码
  env NVARCHAR(16) NOT NULL,                         -- 归属环境（dev / test / prod）
  process_instance_id NVARCHAR(64) NOT NULL,         -- 关联流程实例 ID
  business_key NVARCHAR(128) NULL,                   -- 关联业务单据号
  process_name NVARCHAR(128) NULL,                   -- 关联流程名称
  user_name NVARCHAR(64) NOT NULL,                   -- 被抄送人账号
  from_user NVARCHAR(64) NOT NULL,                   -- 发起抄送的操作人账号
  reason NVARCHAR(500) NULL,                         -- 抄送附言/说明
  read_flag SMALLINT NOT NULL DEFAULT 0,             -- 已读状态：0=未读 / 1=已读
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP     -- 抄送时间
);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_cc_user' AND object_id = OBJECT_ID(N'open_cc_record'))
CREATE INDEX idx_open_cc_user ON open_cc_record (user_name, id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_cc_pid' AND object_id = OBJECT_ID(N'open_cc_record'))
CREATE INDEX idx_open_cc_pid ON open_cc_record (process_instance_id);
