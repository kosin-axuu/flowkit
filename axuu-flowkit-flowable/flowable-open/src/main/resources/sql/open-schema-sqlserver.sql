-- ============================================================================
-- FlowKit 开放接入（flowable-open）7 张轻量扩展表建表脚本
-- 适用数据库：Microsoft SQL Server 2012+
--
-- 说明：
--   1. 默认 flowkit.open.database.schema-update=true 时，OpenSchemaInitializer 会自动
--      加载并幂等执行本脚本；
--   2. 若生产环境设为 flowkit.open.database.schema-update=false，请直接复制本文件
--      在当前引擎库中手动执行。
-- ============================================================================

-- 1. 外部系统接入申请表
IF OBJECT_ID(N'open_access_apply', N'U') IS NULL
CREATE TABLE open_access_apply (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,
  apply_no NVARCHAR(32) NOT NULL,
  system_code NVARCHAR(64) NOT NULL,
  system_name NVARCHAR(128) NOT NULL,
  clients NVARCHAR(64) NOT NULL,
  actions NVARCHAR(512) NOT NULL,
  reason NVARCHAR(500) NOT NULL,
  owner NVARCHAR(64) NOT NULL,
  callback_url NVARCHAR(512) NULL,
  env NVARCHAR(16) NOT NULL,
  tenant_id NVARCHAR(32) NULL,
  status NVARCHAR(16) NOT NULL DEFAULT N'PENDING',
  process_instance_id NVARCHAR(64) NULL,
  definition_id NVARCHAR(64) NULL,
  grant_id BIGINT NULL,
  callback_status NVARCHAR(16) NULL,
  callback_error NVARCHAR(255) NULL,
  callback_retries INT NOT NULL DEFAULT 0,
  decided_at DATETIME2 NULL,
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_apply_no UNIQUE (apply_no)
);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_apply_status' AND object_id = OBJECT_ID(N'open_access_apply'))
CREATE INDEX idx_open_apply_status ON open_access_apply (status, id);

-- 2. 外部应用授权码表（仅存 SHA-256 哈希；明文交付后清除）
IF OBJECT_ID(N'open_app_grant', N'U') IS NULL
CREATE TABLE open_app_grant (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,
  apply_id BIGINT NOT NULL,
  system_code NVARCHAR(64) NOT NULL,
  env NVARCHAR(16) NOT NULL,
  tenant_id NVARCHAR(32) NULL,
  clients NVARCHAR(64) NOT NULL,
  actions NVARCHAR(512) NOT NULL,
  callback_url NVARCHAR(512) NULL,
  code_prefix NVARCHAR(16) NOT NULL,
  code_hash CHAR(64) NOT NULL,
  plain_code NVARCHAR(80) NULL,
  status SMALLINT NOT NULL DEFAULT 1,
  expires_at DATETIME2 NOT NULL,
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_grant_prefix UNIQUE (code_prefix)
);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_grant_apply' AND object_id = OBJECT_ID(N'open_app_grant'))
CREATE INDEX idx_open_grant_apply ON open_app_grant (apply_id);

-- 3. 开放接口调用审计日志表
IF OBJECT_ID(N'open_api_audit', N'U') IS NULL
CREATE TABLE open_api_audit (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,
  system_code NVARCHAR(64) NULL,
  client NVARCHAR(16) NULL,
  operator NVARCHAR(64) NULL,
  action NVARCHAR(64) NULL,
  business_key NVARCHAR(128) NULL,
  ok SMALLINT NOT NULL DEFAULT 1,
  error_msg NVARCHAR(255) NULL,
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP
);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_audit_created' AND object_id = OBJECT_ID(N'open_api_audit'))
CREATE INDEX idx_open_audit_created ON open_api_audit (created_at);

-- 4. 发起流程幂等记录表
IF OBJECT_ID(N'open_idempotency', N'U') IS NULL
CREATE TABLE open_idempotency (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,
  grant_id BIGINT NOT NULL,
  idem_key NVARCHAR(64) NOT NULL,
  response_json NVARCHAR(MAX) NULL,
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_idem_grant_key UNIQUE (grant_id, idem_key)
);

-- 5. 开放接入业务流程实例索引与办结回调表
IF OBJECT_ID(N'open_biz_instance', N'U') IS NULL
CREATE TABLE open_biz_instance (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,
  grant_id BIGINT NOT NULL,
  system_code NVARCHAR(64) NOT NULL,
  env NVARCHAR(16) NOT NULL,
  tenant_id NVARCHAR(32) NULL,
  process_instance_id NVARCHAR(64) NOT NULL,
  process_key NVARCHAR(64) NOT NULL,
  process_name NVARCHAR(128) NULL,
  business_key NVARCHAR(128) NOT NULL,
  start_user NVARCHAR(64) NOT NULL,
  callback_url NVARCHAR(512) NULL,
  status NVARCHAR(16) NOT NULL DEFAULT N'RUNNING',
  approved SMALLINT NULL,
  callback_status NVARCHAR(16) NULL,
  callback_error NVARCHAR(255) NULL,
  callback_retries INT NOT NULL DEFAULT 0,
  finished_at DATETIME2 NULL,
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_biz_pid UNIQUE (process_instance_id)
);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_biz_sys_bk' AND object_id = OBJECT_ID(N'open_biz_instance'))
CREATE INDEX idx_open_biz_sys_bk ON open_biz_instance (system_code, env, business_key);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_biz_status' AND object_id = OBJECT_ID(N'open_biz_instance'))
CREATE INDEX idx_open_biz_status ON open_biz_instance (status, id);

-- 6. 任务加签子任务记录表
IF OBJECT_ID(N'open_sign_task', N'U') IS NULL
CREATE TABLE open_sign_task (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,
  process_instance_id NVARCHAR(64) NOT NULL,
  parent_task_id NVARCHAR(64) NOT NULL,
  parent_name NVARCHAR(255) NULL,
  sub_task_id NVARCHAR(64) NOT NULL,
  sign_type NVARCHAR(16) NOT NULL,
  original_assignee NVARCHAR(64) NULL,
  assignee NVARCHAR(64) NULL,
  status NVARCHAR(16) NOT NULL DEFAULT N'WAIT',
  reason NVARCHAR(500) NULL,
  creator NVARCHAR(64) NULL,
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_sign_sub UNIQUE (sub_task_id)
);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_sign_parent' AND object_id = OBJECT_ID(N'open_sign_task'))
CREATE INDEX idx_open_sign_parent ON open_sign_task (parent_task_id, status);

-- 7. 流程抄送记录表
IF OBJECT_ID(N'open_cc_record', N'U') IS NULL
CREATE TABLE open_cc_record (
  id BIGINT IDENTITY(1,1) PRIMARY KEY,
  system_code NVARCHAR(64) NOT NULL,
  env NVARCHAR(16) NOT NULL,
  process_instance_id NVARCHAR(64) NOT NULL,
  business_key NVARCHAR(128) NULL,
  process_name NVARCHAR(128) NULL,
  user_name NVARCHAR(64) NOT NULL,
  from_user NVARCHAR(64) NOT NULL,
  reason NVARCHAR(500) NULL,
  read_flag SMALLINT NOT NULL DEFAULT 0,
  created_at DATETIME2 DEFAULT CURRENT_TIMESTAMP
);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_cc_user' AND object_id = OBJECT_ID(N'open_cc_record'))
CREATE INDEX idx_open_cc_user ON open_cc_record (user_name, id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_open_cc_pid' AND object_id = OBJECT_ID(N'open_cc_record'))
CREATE INDEX idx_open_cc_pid ON open_cc_record (process_instance_id);
