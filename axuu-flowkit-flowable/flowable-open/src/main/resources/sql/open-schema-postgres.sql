-- ============================================================================
-- FlowKit 开放接入（flowable-open）12 张轻量扩展表建表脚本（7 张核心表 + 5 张引擎自治组织表）
-- 适用数据库：PostgreSQL / KingbaseES / OpenGauss / CockroachDB
--
-- 说明：
--   1. 默认 flowkit.open.database.schema-update=true 时，OpenSchemaInitializer 会自动
--      加载并幂等执行本脚本；
--   2. 若生产环境设为 flowkit.open.database.schema-update=false，请直接复制本文件
--      在当前引擎库中手动执行。
-- ============================================================================

-- 1. 外部系统接入申请表
CREATE TABLE IF NOT EXISTS open_access_apply (
  id BIGSERIAL PRIMARY KEY,
  apply_no VARCHAR(32) NOT NULL,
  system_code VARCHAR(64) NOT NULL,
  system_name VARCHAR(128) NOT NULL,
  clients VARCHAR(64) NOT NULL,
  actions VARCHAR(512) NOT NULL,
  reason VARCHAR(500) NOT NULL,
  owner VARCHAR(64) NOT NULL,
  callback_url VARCHAR(512),
  env VARCHAR(16) NOT NULL,
  tenant_id VARCHAR(32),
  org_mode VARCHAR(32) NOT NULL DEFAULT 'PUBLIC_OA',
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  process_instance_id VARCHAR(64),
  definition_id VARCHAR(64),
  grant_id BIGINT,
  callback_status VARCHAR(16),
  callback_error VARCHAR(255),
  callback_retries INTEGER NOT NULL DEFAULT 0,
  decided_at TIMESTAMP,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_apply_no UNIQUE (apply_no)
);
CREATE INDEX IF NOT EXISTS idx_open_apply_status ON open_access_apply (status, id);

-- 2. 外部应用授权码表（仅存 SHA-256 哈希；明文交付后清除）
CREATE TABLE IF NOT EXISTS open_app_grant (
  id BIGSERIAL PRIMARY KEY,
  apply_id BIGINT NOT NULL,
  system_code VARCHAR(64) NOT NULL,
  env VARCHAR(16) NOT NULL,
  tenant_id VARCHAR(32),
  org_mode VARCHAR(32) NOT NULL DEFAULT 'PUBLIC_OA',
  clients VARCHAR(64) NOT NULL,
  actions VARCHAR(512) NOT NULL,
  callback_url VARCHAR(512),
  code_prefix VARCHAR(16) NOT NULL,
  code_hash CHAR(64) NOT NULL,
  plain_code VARCHAR(80),
  status SMALLINT NOT NULL DEFAULT 1,
  expires_at TIMESTAMP NOT NULL,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_grant_prefix UNIQUE (code_prefix)
);
CREATE INDEX IF NOT EXISTS idx_open_grant_apply ON open_app_grant (apply_id);

-- 3. 开放接口调用审计日志表
CREATE TABLE IF NOT EXISTS open_api_audit (
  id BIGSERIAL PRIMARY KEY,
  system_code VARCHAR(64),
  client VARCHAR(16),
  operator VARCHAR(64),
  action VARCHAR(64),
  business_key VARCHAR(128),
  ok SMALLINT NOT NULL DEFAULT 1,
  error_msg VARCHAR(255),
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_open_audit_created ON open_api_audit (created_at);

-- 4. 发起流程幂等记录表
CREATE TABLE IF NOT EXISTS open_idempotency (
  id BIGSERIAL PRIMARY KEY,
  grant_id BIGINT NOT NULL,
  idem_key VARCHAR(64) NOT NULL,
  response_json TEXT,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_idem_grant_key UNIQUE (grant_id, idem_key)
);

-- 5. 开放接入业务流程实例索引与办结回调表
CREATE TABLE IF NOT EXISTS open_biz_instance (
  id BIGSERIAL PRIMARY KEY,
  grant_id BIGINT NOT NULL,
  system_code VARCHAR(64) NOT NULL,
  env VARCHAR(16) NOT NULL,
  tenant_id VARCHAR(32),
  process_instance_id VARCHAR(64) NOT NULL,
  process_key VARCHAR(64) NOT NULL,
  process_name VARCHAR(128),
  business_key VARCHAR(128) NOT NULL,
  start_user VARCHAR(64) NOT NULL,
  start_dept_code VARCHAR(64),
  callback_url VARCHAR(512),
  status VARCHAR(16) NOT NULL DEFAULT 'RUNNING',
  approved SMALLINT,
  callback_status VARCHAR(16),
  callback_error VARCHAR(255),
  callback_retries INTEGER NOT NULL DEFAULT 0,
  finished_at TIMESTAMP,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_biz_pid UNIQUE (process_instance_id)
);
CREATE INDEX IF NOT EXISTS idx_open_biz_sys_bk ON open_biz_instance (system_code, env, business_key);
CREATE INDEX IF NOT EXISTS idx_open_biz_status ON open_biz_instance (status, id);

-- 6. 任务加签子任务记录表
CREATE TABLE IF NOT EXISTS open_sign_task (
  id BIGSERIAL PRIMARY KEY,
  process_instance_id VARCHAR(64) NOT NULL,
  parent_task_id VARCHAR(64) NOT NULL,
  parent_name VARCHAR(255),
  sub_task_id VARCHAR(64) NOT NULL,
  sign_type VARCHAR(16) NOT NULL,
  original_assignee VARCHAR(64),
  assignee VARCHAR(64),
  status VARCHAR(16) NOT NULL DEFAULT 'WAIT',
  reason VARCHAR(500),
  creator VARCHAR(64),
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_sign_sub UNIQUE (sub_task_id)
);
CREATE INDEX IF NOT EXISTS idx_open_sign_parent ON open_sign_task (parent_task_id, status);

-- 7. 流程抄送记录表
CREATE TABLE IF NOT EXISTS open_cc_record (
  id BIGSERIAL PRIMARY KEY,
  system_code VARCHAR(64) NOT NULL,
  env VARCHAR(16) NOT NULL,
  process_instance_id VARCHAR(64) NOT NULL,
  business_key VARCHAR(128),
  process_name VARCHAR(128),
  user_name VARCHAR(64) NOT NULL,
  from_user VARCHAR(64) NOT NULL,
  reason VARCHAR(500),
  read_flag SMALLINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_open_cc_user ON open_cc_record (user_name, id);
CREATE INDEX IF NOT EXISTS idx_open_cc_pid ON open_cc_record (process_instance_id);

-- 8. 引擎自治组织/部门树表
CREATE TABLE IF NOT EXISTS open_org_dept (
  id BIGSERIAL PRIMARY KEY,
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  dept_code VARCHAR(64) NOT NULL,
  parent_code VARCHAR(64) NOT NULL DEFAULT '',
  ancestors VARCHAR(512) NOT NULL DEFAULT '',
  name VARCHAR(128) NOT NULL,
  leader_user VARCHAR(64),
  sort INTEGER NOT NULL DEFAULT 0,
  status SMALLINT NOT NULL DEFAULT 1,
  ext_json TEXT,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_org_dept UNIQUE (tenant_id, dept_code)
);
CREATE INDEX IF NOT EXISTS idx_open_org_dept_parent ON open_org_dept (tenant_id, parent_code);

-- 9. 引擎自治人员表
CREATE TABLE IF NOT EXISTS open_org_user (
  id BIGSERIAL PRIMARY KEY,
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  username VARCHAR(64) NOT NULL,
  nickname VARCHAR(128) NOT NULL,
  dept_code VARCHAR(64) NOT NULL DEFAULT '',
  email VARCHAR(128),
  mobile VARCHAR(32),
  status SMALLINT NOT NULL DEFAULT 1,
  ext_json TEXT,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_org_user UNIQUE (tenant_id, username)
);
CREATE INDEX IF NOT EXISTS idx_open_org_user_dept ON open_org_user (tenant_id, dept_code);

-- 10. 引擎自治角色与数据权限表
CREATE TABLE IF NOT EXISTS open_org_role (
  id BIGSERIAL PRIMARY KEY,
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  role_code VARCHAR(64) NOT NULL,
  name VARCHAR(128) NOT NULL,
  data_scope VARCHAR(24) NOT NULL DEFAULT 'SELF',
  status SMALLINT NOT NULL DEFAULT 1,
  remark VARCHAR(255),
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_org_role UNIQUE (tenant_id, role_code)
);

-- 11. 引擎自治人员-角色关联表
CREATE TABLE IF NOT EXISTS open_org_user_role (
  id BIGSERIAL PRIMARY KEY,
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  username VARCHAR(64) NOT NULL,
  role_code VARCHAR(64) NOT NULL,
  CONSTRAINT uk_open_org_ur UNIQUE (tenant_id, username, role_code)
);
CREATE INDEX IF NOT EXISTS idx_open_org_ur_role ON open_org_user_role (tenant_id, role_code);

-- 12. 引擎自治角色-自定义部门数据权限表
CREATE TABLE IF NOT EXISTS open_org_role_dept (
  id BIGSERIAL PRIMARY KEY,
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  role_code VARCHAR(64) NOT NULL,
  dept_code VARCHAR(64) NOT NULL,
  CONSTRAINT uk_open_org_rd UNIQUE (tenant_id, role_code, dept_code)
);
