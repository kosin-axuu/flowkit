-- ============================================================================
-- FlowKit 开放接入（flowable-open）7 张轻量扩展表建表脚本
-- 适用数据库：PostgreSQL / KingbaseES / OpenGauss / CockroachDB
--
-- 说明：
--   1. 默认 flowkit.open.database.schema-update=true 时，OpenSchemaInitializer 会按
--      table-prefix（默认 axuu_fk_）与 schema-name 自动重写表名并幂等执行本脚本；
--   2. 若生产环境设为 flowkit.open.database.schema-update=false，请复制本文件并按需
--      为表名加上前缀（如 axuu_fk_open_access_apply）后在引擎库手动执行。
-- ============================================================================

-- 1. 外部系统接入申请表（默认物理表名：axuu_fk_open_access_apply）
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
COMMENT ON TABLE open_access_apply IS '外部系统开放接入申请记录表';
COMMENT ON COLUMN open_access_apply.id IS '主键 ID';
COMMENT ON COLUMN open_access_apply.apply_no IS '接入申请单号（唯一）';
COMMENT ON COLUMN open_access_apply.system_code IS '接入业务系统唯一编码';
COMMENT ON COLUMN open_access_apply.system_name IS '接入业务系统名称';
COMMENT ON COLUMN open_access_apply.clients IS '申请允许的调用端列表，逗号分隔（web / app / server）';
COMMENT ON COLUMN open_access_apply.actions IS '申请的动作权限 Scope 列表，逗号分隔';
COMMENT ON COLUMN open_access_apply.reason IS '接入申请说明';
COMMENT ON COLUMN open_access_apply.owner IS '接入系统负责人账号';
COMMENT ON COLUMN open_access_apply.callback_url IS '审批结果及默认业务流程回调地址（http/https）';
COMMENT ON COLUMN open_access_apply.env IS '目标接入环境（dev / test / prod）';
COMMENT ON COLUMN open_access_apply.tenant_id IS '可选绑定的引擎原生租户编码（留空表示公共流程）';
COMMENT ON COLUMN open_access_apply.status IS '申请单状态：PENDING=审批中 / APPROVED=已通过 / REJECTED=已驳回';
COMMENT ON COLUMN open_access_apply.process_instance_id IS '关联的引擎审批流程实例 ID';
COMMENT ON COLUMN open_access_apply.definition_id IS '发起审批时使用的流程定义 ID';
COMMENT ON COLUMN open_access_apply.grant_id IS '审批通过后生成的授权记录 ID';
COMMENT ON COLUMN open_access_apply.callback_status IS '审批结果回调投递状态：NONE / OK / FAIL';
COMMENT ON COLUMN open_access_apply.callback_error IS '最近一次回调失败错误信息';
COMMENT ON COLUMN open_access_apply.callback_retries IS '审批结果回调已重试次数';
COMMENT ON COLUMN open_access_apply.decided_at IS '审批决策时间';
COMMENT ON COLUMN open_access_apply.created_at IS '申请创建时间';

-- 2. 外部应用授权码表（默认物理表名：axuu_fk_open_app_grant）
CREATE TABLE IF NOT EXISTS open_app_grant (
  id BIGSERIAL PRIMARY KEY,
  apply_id BIGINT NOT NULL,
  system_code VARCHAR(64) NOT NULL,
  env VARCHAR(16) NOT NULL,
  tenant_id VARCHAR(32),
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
COMMENT ON TABLE open_app_grant IS '外部应用开放接口授权码表';
COMMENT ON COLUMN open_app_grant.id IS '主键 ID';
COMMENT ON COLUMN open_app_grant.apply_id IS '来源接入申请 ID';
COMMENT ON COLUMN open_app_grant.system_code IS '已授权业务系统编码';
COMMENT ON COLUMN open_app_grant.env IS '授权生效环境（dev / test / prod）';
COMMENT ON COLUMN open_app_grant.tenant_id IS '绑定的引擎原生租户编码（留空表示公共流程）';
COMMENT ON COLUMN open_app_grant.clients IS '允许的调用端列表，逗号分隔';
COMMENT ON COLUMN open_app_grant.actions IS '已授予的接口动作 Scope 列表，逗号分隔';
COMMENT ON COLUMN open_app_grant.callback_url IS '默认办结/节点/通知回调地址';
COMMENT ON COLUMN open_app_grant.code_prefix IS '授权码前缀（唯一索引，用于快速定位与脱敏展示）';
COMMENT ON COLUMN open_app_grant.code_hash IS '完整授权码 SHA-256 十六进制哈希';
COMMENT ON COLUMN open_app_grant.plain_code IS '临时明文授权码（交付后清空为 NULL）';
COMMENT ON COLUMN open_app_grant.status IS '授权状态：1=有效 / 0=已吊销';
COMMENT ON COLUMN open_app_grant.expires_at IS '授权过期时间';
COMMENT ON COLUMN open_app_grant.created_at IS '授权签发时间';

-- 3. 开放接口调用审计日志表（默认物理表名：axuu_fk_open_api_audit）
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
COMMENT ON TABLE open_api_audit IS '开放接口调用审计日志表';
COMMENT ON COLUMN open_api_audit.id IS '主键 ID';
COMMENT ON COLUMN open_api_audit.system_code IS '调用方业务系统编码';
COMMENT ON COLUMN open_api_audit.client IS '调用端标识（X-FK-Client）';
COMMENT ON COLUMN open_api_audit.operator IS '业务操作人账号（X-FK-Operator）';
COMMENT ON COLUMN open_api_audit.action IS '调用动作标识（对应 OpenScopes）';
COMMENT ON COLUMN open_api_audit.business_key IS '关联业务单据号';
COMMENT ON COLUMN open_api_audit.ok IS '调用是否成功：1=成功 / 0=失败';
COMMENT ON COLUMN open_api_audit.error_msg IS '失败时的错误摘要';
COMMENT ON COLUMN open_api_audit.created_at IS '调用发生时间';

-- 4. 发起流程幂等控制表（默认物理表名：axuu_fk_open_idempotency）
CREATE TABLE IF NOT EXISTS open_idempotency (
  id BIGSERIAL PRIMARY KEY,
  grant_id BIGINT NOT NULL,
  idem_key VARCHAR(64) NOT NULL,
  response_json TEXT,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_open_idem_grant_key UNIQUE (grant_id, idem_key)
);
COMMENT ON TABLE open_idempotency IS '开放接口发起流程幂等控制表';
COMMENT ON COLUMN open_idempotency.id IS '主键 ID';
COMMENT ON COLUMN open_idempotency.grant_id IS '调用方授权 ID';
COMMENT ON COLUMN open_idempotency.idem_key IS '幂等键（Idempotency-Key，同一授权下唯一）';
COMMENT ON COLUMN open_idempotency.response_json IS '首次发起成功的响应 JSON 快照';
COMMENT ON COLUMN open_idempotency.created_at IS '幂等记录创建时间';

-- 5. 开放接入业务流程实例索引与办结回调表（默认物理表名：axuu_fk_open_biz_instance）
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
COMMENT ON TABLE open_biz_instance IS '开放接入业务流程实例索引与办结回调状态表';
COMMENT ON COLUMN open_biz_instance.id IS '主键 ID';
COMMENT ON COLUMN open_biz_instance.grant_id IS '发起该实例的应用授权 ID';
COMMENT ON COLUMN open_biz_instance.system_code IS '归属业务系统编码';
COMMENT ON COLUMN open_biz_instance.env IS '归属环境（dev / test / prod）';
COMMENT ON COLUMN open_biz_instance.tenant_id IS '所属引擎租户编码';
COMMENT ON COLUMN open_biz_instance.process_instance_id IS '引擎流程实例 ID（全局唯一）';
COMMENT ON COLUMN open_biz_instance.process_key IS '流程定义 Key';
COMMENT ON COLUMN open_biz_instance.process_name IS '流程定义名称';
COMMENT ON COLUMN open_biz_instance.business_key IS '外部业务单据号';
COMMENT ON COLUMN open_biz_instance.start_user IS '流程发起人账号';
COMMENT ON COLUMN open_biz_instance.callback_url IS '本实例专属回调地址';
COMMENT ON COLUMN open_biz_instance.status IS '实例状态：RUNNING=运行中 / COMPLETED=已办结 / CANCELLED=已撤销';
COMMENT ON COLUMN open_biz_instance.approved IS '最终审批结论：1=通过 / 0=驳回 / NULL=无结论';
COMMENT ON COLUMN open_biz_instance.callback_status IS '办结回调投递状态：NONE / OK / FAIL';
COMMENT ON COLUMN open_biz_instance.callback_error IS '办结回调最近一次失败原因';
COMMENT ON COLUMN open_biz_instance.callback_retries IS '办结回调已重试次数';
COMMENT ON COLUMN open_biz_instance.finished_at IS '流程实例办结时间';
COMMENT ON COLUMN open_biz_instance.created_at IS '流程实例发起时间';

-- 6. 任务加签子任务记录表（默认物理表名：axuu_fk_open_sign_task）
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
COMMENT ON TABLE open_sign_task IS '开放接口任务前后加签记录表';
COMMENT ON COLUMN open_sign_task.id IS '主键 ID';
COMMENT ON COLUMN open_sign_task.process_instance_id IS '所属流程实例 ID';
COMMENT ON COLUMN open_sign_task.parent_task_id IS '被加签的父任务 ID';
COMMENT ON COLUMN open_sign_task.parent_name IS '父任务节点名称';
COMMENT ON COLUMN open_sign_task.sub_task_id IS '生成的加签子任务 ID（唯一）';
COMMENT ON COLUMN open_sign_task.sign_type IS '加签类型：before=前加签 / after=后加签';
COMMENT ON COLUMN open_sign_task.original_assignee IS '父任务原办理人账号';
COMMENT ON COLUMN open_sign_task.assignee IS '被加签人账号';
COMMENT ON COLUMN open_sign_task.status IS '加签子任务状态：WAIT=待办 / DONE=已办结 / REMOVED=已减签';
COMMENT ON COLUMN open_sign_task.reason IS '加签说明/原因';
COMMENT ON COLUMN open_sign_task.creator IS '发起加签的操作人账号';
COMMENT ON COLUMN open_sign_task.created_at IS '加签创建时间';

-- 7. 流程抄送记录表（默认物理表名：axuu_fk_open_cc_record）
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
COMMENT ON TABLE open_cc_record IS '开放接口流程抄送记录表';
COMMENT ON COLUMN open_cc_record.id IS '主键 ID';
COMMENT ON COLUMN open_cc_record.system_code IS '归属业务系统编码';
COMMENT ON COLUMN open_cc_record.env IS '归属环境（dev / test / prod）';
COMMENT ON COLUMN open_cc_record.process_instance_id IS '关联流程实例 ID';
COMMENT ON COLUMN open_cc_record.business_key IS '关联业务单据号';
COMMENT ON COLUMN open_cc_record.process_name IS '关联流程名称';
COMMENT ON COLUMN open_cc_record.user_name IS '被抄送人账号';
COMMENT ON COLUMN open_cc_record.from_user IS '发起抄送的操作人账号';
COMMENT ON COLUMN open_cc_record.reason IS '抄送附言/说明';
COMMENT ON COLUMN open_cc_record.read_flag IS '已读状态：0=未读 / 1=已读';
COMMENT ON COLUMN open_cc_record.created_at IS '抄送时间';
