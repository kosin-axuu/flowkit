-- ============================================================================
-- FlowKit 开放接入（flowable-open）7 张轻量扩展表建表脚本（MySQL 8.x / MariaDB）
--
-- 说明：
--   1. 默认 flowkit.open.database.schema-update=true 时，OpenSchemaInitializer 会按
--      table-prefix（默认 axuu_fk_）与 schema-name 自动重写表名并幂等建表；
--   2. 若生产环境设为 flowkit.open.database.schema-update=false，请复制本文件并按需
--      为表名加上前缀（如 axuu_fk_open_access_apply）后在引擎库手动执行。
-- ============================================================================

-- 1. 外部系统接入申请表（默认物理表名：axuu_fk_open_access_apply）
CREATE TABLE IF NOT EXISTS open_access_apply (
  id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
  apply_no VARCHAR(32) NOT NULL COMMENT '接入申请单号（唯一，如 AP-20261224-XXXX）',
  system_code VARCHAR(64) NOT NULL COMMENT '接入业务系统唯一编码（如 erp / oa / crm）',
  system_name VARCHAR(128) NOT NULL COMMENT '接入业务系统名称',
  clients VARCHAR(64) NOT NULL COMMENT '申请允许的调用端列表，逗号分隔（web / app / server）',
  actions VARCHAR(512) NOT NULL COMMENT '申请的动作权限 Scope 列表，逗号分隔（如 instance:start,task:complete）',
  reason VARCHAR(500) NOT NULL COMMENT '接入申请说明',
  owner VARCHAR(64) NOT NULL COMMENT '接入系统负责人账号',
  callback_url VARCHAR(512) COMMENT '审批结果及默认业务流程回调地址（http/https）',
  env VARCHAR(16) NOT NULL COMMENT '目标接入环境（dev / test / prod）',
  tenant_id VARCHAR(32) NULL COMMENT '可选绑定的引擎原生租户编码（留空表示使用公共流程）',
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '申请单状态：PENDING=审批中 / APPROVED=已通过 / REJECTED=已驳回',
  process_instance_id VARCHAR(64) COMMENT '关联的引擎审批流程实例 ID',
  definition_id VARCHAR(64) COMMENT '发起审批时使用的流程定义 ID',
  grant_id BIGINT COMMENT '审批通过后生成的授权记录 ID（关联 open_app_grant.id）',
  callback_status VARCHAR(16) COMMENT '审批结果回调投递状态：NONE / OK / FAIL',
  callback_error VARCHAR(255) COMMENT '最近一次回调失败的错误信息',
  callback_retries INT NOT NULL DEFAULT 0 COMMENT '审批结果回调已重试次数',
  decided_at DATETIME COMMENT '审批通过或驳回的决策时间',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '申请创建时间',
  UNIQUE KEY uk_open_apply_no (apply_no),
  KEY idx_open_apply_status (status, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='外部系统开放接入申请记录表';

-- 2. 外部应用授权码表（默认物理表名：axuu_fk_open_app_grant）
CREATE TABLE IF NOT EXISTS open_app_grant (
  id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
  apply_id BIGINT NOT NULL COMMENT '来源接入申请 ID（关联 open_access_apply.id）',
  system_code VARCHAR(64) NOT NULL COMMENT '已授权业务系统编码',
  env VARCHAR(16) NOT NULL COMMENT '授权生效环境（dev / test / prod）',
  tenant_id VARCHAR(32) NULL COMMENT '绑定的引擎原生租户编码（留空表示公共流程）',
  clients VARCHAR(64) NOT NULL COMMENT '允许的调用端列表，逗号分隔（web / app / server）',
  actions VARCHAR(512) NOT NULL COMMENT '已授予的接口动作 Scope 列表，逗号分隔',
  callback_url VARCHAR(512) COMMENT '该应用的默认办结/节点/通知回调地址',
  code_prefix VARCHAR(16) NOT NULL COMMENT '授权码前缀（唯一索引，如 fk_a1b2c3d4，用于快速定位与脱敏展示）',
  code_hash CHAR(64) NOT NULL COMMENT '完整授权码的 SHA-256 十六进制哈希（运行时鉴权比对用）',
  plain_code VARCHAR(80) NULL COMMENT '临时明文授权码（供首次回调交付或管理员复制一次，交付后清空为 NULL）',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '授权状态：1=有效 / 0=已吊销',
  expires_at DATETIME NOT NULL COMMENT '授权过期时间',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '授权签发时间',
  UNIQUE KEY uk_open_grant_prefix (code_prefix),
  KEY idx_open_grant_apply (apply_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='外部应用开放接口授权码表';

-- 3. 开放接口调用审计日志表（默认物理表名：axuu_fk_open_api_audit）
CREATE TABLE IF NOT EXISTS open_api_audit (
  id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
  system_code VARCHAR(64) COMMENT '调用方业务系统编码',
  client VARCHAR(16) COMMENT '调用端标识（X-FK-Client：web / app / server）',
  operator VARCHAR(64) COMMENT '业务操作人账号（X-FK-Operator）',
  action VARCHAR(64) COMMENT '调用动作标识（对应 OpenScopes，如 instance:start / task:complete）',
  business_key VARCHAR(128) COMMENT '关联的业务单据号',
  ok TINYINT NOT NULL DEFAULT 1 COMMENT '本次调用是否成功：1=成功 / 0=失败',
  error_msg VARCHAR(255) COMMENT '失败时的错误摘要（截断至 255 字符）',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '调用发生时间',
  KEY idx_open_audit_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放接口调用审计日志表';

-- 4. 发起流程幂等控制表（默认物理表名：axuu_fk_open_idempotency）
CREATE TABLE IF NOT EXISTS open_idempotency (
  id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
  grant_id BIGINT NOT NULL COMMENT '调用方授权 ID（关联 open_app_grant.id）',
  idem_key VARCHAR(64) NOT NULL COMMENT '调用方传入的幂等键（请求头 Idempotency-Key，同一授权下唯一）',
  response_json TEXT COMMENT '首次发起成功的响应 JSON 快照（重复请求直接原样返回）',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '幂等记录创建时间',
  UNIQUE KEY uk_open_idem_grant_key (grant_id, idem_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放接口发起流程幂等控制表';

-- 5. 开放接入业务流程实例索引与办结回调表（默认物理表名：axuu_fk_open_biz_instance）
CREATE TABLE IF NOT EXISTS open_biz_instance (
  id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
  grant_id BIGINT NOT NULL COMMENT '发起该实例的应用授权 ID（关联 open_app_grant.id）',
  system_code VARCHAR(64) NOT NULL COMMENT '归属业务系统编码',
  env VARCHAR(16) NOT NULL COMMENT '归属环境（dev / test / prod）',
  tenant_id VARCHAR(32) NULL COMMENT '所属引擎租户编码',
  process_instance_id VARCHAR(64) NOT NULL COMMENT '引擎流程实例 ID（全局唯一）',
  process_key VARCHAR(64) NOT NULL COMMENT '流程定义 Key',
  process_name VARCHAR(128) COMMENT '流程定义名称',
  business_key VARCHAR(128) NOT NULL COMMENT '外部业务单据号',
  start_user VARCHAR(64) NOT NULL COMMENT '流程发起人账号（X-FK-Operator）',
  callback_url VARCHAR(512) COMMENT '本实例专属回调地址（未传时继承 open_app_grant.callback_url）',
  status VARCHAR(16) NOT NULL DEFAULT 'RUNNING' COMMENT '实例状态：RUNNING=运行中 / COMPLETED=已办结 / CANCELLED=已撤销',
  approved TINYINT NULL COMMENT '最终审批结论：1=通过 / 0=驳回 / NULL=无布尔审批结论',
  callback_status VARCHAR(16) COMMENT '办结回调投递状态：NONE / OK / FAIL',
  callback_error VARCHAR(255) COMMENT '办结回调最近一次失败原因',
  callback_retries INT NOT NULL DEFAULT 0 COMMENT '办结回调已重试次数（上限 5 次）',
  finished_at DATETIME COMMENT '流程实例办结时间',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '流程实例发起时间',
  UNIQUE KEY uk_open_biz_pid (process_instance_id),
  KEY idx_open_biz_sys_bk (system_code, env, business_key),
  KEY idx_open_biz_status (status, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放接入业务流程实例索引与办结回调状态表';

-- 6. 任务加签子任务记录表（默认物理表名：axuu_fk_open_sign_task）
CREATE TABLE IF NOT EXISTS open_sign_task (
  id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
  process_instance_id VARCHAR(64) NOT NULL COMMENT '所属流程实例 ID',
  parent_task_id VARCHAR(64) NOT NULL COMMENT '被加签的父任务 ID',
  parent_name VARCHAR(255) COMMENT '父任务节点名称',
  sub_task_id VARCHAR(64) NOT NULL COMMENT '生成的加签子任务 ID（唯一）',
  sign_type VARCHAR(16) NOT NULL COMMENT '加签类型：before=前加签（子任务先办） / after=后加签（父任务后办）',
  original_assignee VARCHAR(64) COMMENT '父任务原办理人账号',
  assignee VARCHAR(64) COMMENT '被加签人账号',
  status VARCHAR(16) NOT NULL DEFAULT 'WAIT' COMMENT '加签子任务状态：WAIT=待办理 / DONE=已办结 / REMOVED=已减签',
  reason VARCHAR(500) COMMENT '加签说明/原因',
  creator VARCHAR(64) COMMENT '发起加签的操作人账号',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '加签创建时间',
  UNIQUE KEY uk_open_sign_sub (sub_task_id),
  KEY idx_open_sign_parent (parent_task_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放接口任务前后加签记录表';

-- 7. 流程抄送记录表（默认物理表名：axuu_fk_open_cc_record）
CREATE TABLE IF NOT EXISTS open_cc_record (
  id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
  system_code VARCHAR(64) NOT NULL COMMENT '归属业务系统编码',
  env VARCHAR(16) NOT NULL COMMENT '归属环境（dev / test / prod）',
  process_instance_id VARCHAR(64) NOT NULL COMMENT '关联流程实例 ID',
  business_key VARCHAR(128) COMMENT '关联业务单据号',
  process_name VARCHAR(128) COMMENT '关联流程名称',
  user_name VARCHAR(64) NOT NULL COMMENT '被抄送人账号',
  from_user VARCHAR(64) NOT NULL COMMENT '发起抄送的操作人账号',
  reason VARCHAR(500) COMMENT '抄送附言/说明',
  read_flag TINYINT NOT NULL DEFAULT 0 COMMENT '已读状态：0=未读 / 1=已读',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '抄送时间',
  KEY idx_open_cc_user (user_name, id),
  KEY idx_open_cc_pid (process_instance_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开放接口流程抄送记录表';
