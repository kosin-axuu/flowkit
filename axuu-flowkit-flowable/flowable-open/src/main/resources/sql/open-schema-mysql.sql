-- ============================================================================
-- FlowKit 开放接入（flowable-open）12 张轻量扩展表建表脚本（MySQL 8.x / MariaDB）
-- （含 7 张开放接入运行核心表 + 5 张引擎自治组织/人员/角色/数据权限表）
--
-- 说明：
--   1. 默认 flowkit.open.database.schema-update=true 时，OpenSchemaInitializer 会按
--      当前引擎数据库类型自动加载对应方言脚本并幂等建表；
--   2. 若生产环境设为 flowkit.open.database.schema-update=false（或环境变量
--      FLOWKIT_OPEN_DATABASE_SCHEMA_UPDATE=false），请直接复制本文件在引擎库执行。
-- ============================================================================

-- 1. 外部系统接入申请表
CREATE TABLE IF NOT EXISTS open_access_apply (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  apply_no VARCHAR(32) NOT NULL,
  system_code VARCHAR(64) NOT NULL,
  system_name VARCHAR(128) NOT NULL,
  clients VARCHAR(64) NOT NULL,
  actions VARCHAR(512) NOT NULL,
  reason VARCHAR(500) NOT NULL,
  owner VARCHAR(64) NOT NULL,
  callback_url VARCHAR(512),
  env VARCHAR(16) NOT NULL,
  tenant_id VARCHAR(32) NULL,
  org_mode VARCHAR(32) NOT NULL DEFAULT 'PUBLIC_OA',
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  process_instance_id VARCHAR(64),
  definition_id VARCHAR(64),
  grant_id BIGINT,
  callback_status VARCHAR(16),
  callback_error VARCHAR(255),
  callback_retries INT NOT NULL DEFAULT 0,
  decided_at DATETIME,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_open_apply_no (apply_no),
  KEY idx_open_apply_status (status, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放接入申请记录';

-- 2. 外部应用授权码表（仅存 SHA-256 哈希；明文交付后清除）
CREATE TABLE IF NOT EXISTS open_app_grant (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  apply_id BIGINT NOT NULL,
  system_code VARCHAR(64) NOT NULL,
  env VARCHAR(16) NOT NULL,
  tenant_id VARCHAR(32) NULL,
  org_mode VARCHAR(32) NOT NULL DEFAULT 'PUBLIC_OA',
  clients VARCHAR(64) NOT NULL,
  actions VARCHAR(512) NOT NULL,
  callback_url VARCHAR(512),
  code_prefix VARCHAR(16) NOT NULL,
  code_hash CHAR(64) NOT NULL,
  plain_code VARCHAR(80) NULL,
  status TINYINT NOT NULL DEFAULT 1,
  expires_at DATETIME NOT NULL,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_open_grant_prefix (code_prefix),
  KEY idx_open_grant_apply (apply_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放接入应用授权';

-- 3. 开放接口调用审计日志表
CREATE TABLE IF NOT EXISTS open_api_audit (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  system_code VARCHAR(64),
  client VARCHAR(16),
  operator VARCHAR(64),
  action VARCHAR(64),
  business_key VARCHAR(128),
  ok TINYINT NOT NULL DEFAULT 1,
  error_msg VARCHAR(255),
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_open_audit_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放接口调用审计';

-- 4. 发起流程幂等记录表
CREATE TABLE IF NOT EXISTS open_idempotency (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  grant_id BIGINT NOT NULL,
  idem_key VARCHAR(64) NOT NULL,
  response_json TEXT,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_open_idem_grant_key (grant_id, idem_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放接口幂等控制';

-- 5. 开放接入业务流程实例索引与办结回调表
CREATE TABLE IF NOT EXISTS open_biz_instance (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  grant_id BIGINT NOT NULL,
  system_code VARCHAR(64) NOT NULL,
  env VARCHAR(16) NOT NULL,
  tenant_id VARCHAR(32) NULL,
  process_instance_id VARCHAR(64) NOT NULL,
  process_key VARCHAR(64) NOT NULL,
  process_name VARCHAR(128),
  business_key VARCHAR(128) NOT NULL,
  start_user VARCHAR(64) NOT NULL,
  start_dept_code VARCHAR(64) NULL,
  callback_url VARCHAR(512),
  status VARCHAR(16) NOT NULL DEFAULT 'RUNNING',
  approved TINYINT NULL,
  callback_status VARCHAR(16),
  callback_error VARCHAR(255),
  callback_retries INT NOT NULL DEFAULT 0,
  finished_at DATETIME,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_open_biz_pid (process_instance_id),
  KEY idx_open_biz_sys_bk (system_code, env, business_key),
  KEY idx_open_biz_status (status, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放接入业务实例与回调状态';

-- 6. 任务加签子任务记录表
CREATE TABLE IF NOT EXISTS open_sign_task (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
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
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_open_sign_sub (sub_task_id),
  KEY idx_open_sign_parent (parent_task_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放接口加签记录';

-- 7. 流程抄送记录表
CREATE TABLE IF NOT EXISTS open_cc_record (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  system_code VARCHAR(64) NOT NULL,
  env VARCHAR(16) NOT NULL,
  process_instance_id VARCHAR(64) NOT NULL,
  business_key VARCHAR(128),
  process_name VARCHAR(128),
  user_name VARCHAR(64) NOT NULL,
  from_user VARCHAR(64) NOT NULL,
  reason VARCHAR(500),
  read_flag TINYINT NOT NULL DEFAULT 0,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_open_cc_user (user_name, id),
  KEY idx_open_cc_pid (process_instance_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放接口抄送记录';

-- 8. 引擎自治组织/部门树表（可选，flowkit.open.identity.mode=managed 时启用校验与数据权限）
CREATE TABLE IF NOT EXISTS open_org_dept (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  dept_code VARCHAR(64) NOT NULL,
  parent_code VARCHAR(64) NOT NULL DEFAULT '',
  ancestors VARCHAR(512) NOT NULL DEFAULT '',
  name VARCHAR(128) NOT NULL,
  leader_user VARCHAR(64),
  sort INT NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1,
  ext_json TEXT,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_open_org_dept (tenant_id, dept_code),
  KEY idx_open_org_dept_parent (tenant_id, parent_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='引擎自治部门组织树';

-- 9. 引擎自治人员表
CREATE TABLE IF NOT EXISTS open_org_user (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  username VARCHAR(64) NOT NULL,
  nickname VARCHAR(128) NOT NULL,
  dept_code VARCHAR(64) NOT NULL DEFAULT '',
  email VARCHAR(128),
  mobile VARCHAR(32),
  status TINYINT NOT NULL DEFAULT 1,
  ext_json TEXT,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_open_org_user (tenant_id, username),
  KEY idx_open_org_user_dept (tenant_id, dept_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='引擎自治人员表';

-- 10. 引擎自治角色与数据权限表
CREATE TABLE IF NOT EXISTS open_org_role (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  role_code VARCHAR(64) NOT NULL,
  name VARCHAR(128) NOT NULL,
  data_scope VARCHAR(24) NOT NULL DEFAULT 'SELF',
  status TINYINT NOT NULL DEFAULT 1,
  remark VARCHAR(255),
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_open_org_role (tenant_id, role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='引擎自治角色与数据权限';

-- 11. 引擎自治人员-角色关联表
CREATE TABLE IF NOT EXISTS open_org_user_role (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  username VARCHAR(64) NOT NULL,
  role_code VARCHAR(64) NOT NULL,
  UNIQUE KEY uk_open_org_ur (tenant_id, username, role_code),
  KEY idx_open_org_ur_role (tenant_id, role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='引擎自治人员角色关联';

-- 12. 引擎自治角色-自定义部门数据权限表（data_scope=CUSTOM_DEPT）
CREATE TABLE IF NOT EXISTS open_org_role_dept (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  role_code VARCHAR(64) NOT NULL,
  dept_code VARCHAR(64) NOT NULL,
  UNIQUE KEY uk_open_org_rd (tenant_id, role_code, dept_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='引擎自治角色自定义部门范围';
