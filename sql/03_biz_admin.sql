-- flowkit admin 初始化（schema: flowkit_admin）
-- 新人空库直接整文件执行即可；已含历史增量（M4~M23）最终态，无需再跑旧编号补丁。
-- 决策：ADR-0011~0018；运行态零扩展表（任务态/驳回/加签等待人等存引擎变量，ADR-0014）。
-- 启停类 status 统一 TINYINT 1=启用/0=停用；生命周期状态机（DRAFT/WAIT/PENDING 等）仍为字符串。

CREATE DATABASE IF NOT EXISTS flowkit_admin DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE flowkit_admin;

-- ============ M1 组织主数据（ADR-0012） ============

CREATE TABLE IF NOT EXISTS sys_tenant (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(32) NOT NULL COMMENT '租户编码，与引擎 tenantId 一致',
  name VARCHAR(64) NOT NULL,
  domain VARCHAR(16) NOT NULL DEFAULT 'shared' COMMENT 'camunda=立项域, flowable=粮食域, shared=平台共用',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_code (code)
);

CREATE TABLE IF NOT EXISTS sys_dept (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  parent_id BIGINT NOT NULL DEFAULT 0 COMMENT '0=根',
  name VARCHAR(64) NOT NULL,
  leader_user_id BIGINT COMMENT '部门负责人账号 id',
  sort INT NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  tenant_id VARCHAR(32) NOT NULL DEFAULT '' COMMENT '空=平台共用部门',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除'
);

CREATE TABLE IF NOT EXISTS sys_post (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(64) NOT NULL,
  sort INT NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_code (code)
);

CREATE TABLE IF NOT EXISTS sys_user (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(64) NOT NULL COMMENT '账号 ID：引擎 assignee/candidate 用 principal',
  nickname VARCHAR(64) NOT NULL,
  password VARCHAR(100) NOT NULL COMMENT 'DelegatingPasswordEncoder；种子 {noop}，新建用 bcrypt',
  email VARCHAR(128),
  mobile VARCHAR(32),
  dept_id BIGINT,
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用；停用账号由派单策略过滤',
  tenant_id VARCHAR(32) NOT NULL DEFAULT '' COMMENT '空=平台账号',
  remark VARCHAR(255),
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_username (username)
);

CREATE TABLE IF NOT EXISTS sys_user_post (
  user_id BIGINT NOT NULL,
  post_id BIGINT NOT NULL,
  PRIMARY KEY (user_id, post_id)
);

CREATE TABLE IF NOT EXISTS sys_role (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(64) NOT NULL,
  sort INT NOT NULL DEFAULT 0,
  data_scope VARCHAR(16) NOT NULL DEFAULT 'SELF' COMMENT 'ALL/DEPT/DEPT_CHILD/SELF',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  remark VARCHAR(255),
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_code (code)
);

CREATE TABLE IF NOT EXISTS sys_user_role (
  user_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  PRIMARY KEY (user_id, role_id)
);

CREATE TABLE IF NOT EXISTS sys_menu (
  id BIGINT PRIMARY KEY COMMENT '固定 id，便于种子与角色授权',
  parent_id BIGINT NOT NULL DEFAULT 0,
  name VARCHAR(64) NOT NULL,
  type VARCHAR(1) NOT NULL COMMENT 'M目录 C菜单 F按钮',
  path VARCHAR(128),
  component VARCHAR(255),
  perms VARCHAR(128) COMMENT '权限标识，如 bpm:model:list',
  icon VARCHAR(64) COMMENT 'Element Plus 图标组件名 PascalCase',
  sort INT NOT NULL DEFAULT 0,
  visible TINYINT NOT NULL DEFAULT 1,
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS sys_role_menu (
  role_id BIGINT NOT NULL,
  menu_id BIGINT NOT NULL,
  PRIMARY KEY (role_id, menu_id)
);

CREATE TABLE IF NOT EXISTS admin_sync_task (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  engine VARCHAR(16) NOT NULL COMMENT 'camunda/flowable',
  entity_type VARCHAR(16) NOT NULL COMMENT 'user/group/membership',
  entity_id VARCHAR(64) NOT NULL,
  op VARCHAR(16) NOT NULL COMMENT 'upsert/delete',
  payload JSON COMMENT '推送载荷',
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SUCCESS/FAILED/DEAD',
  retries INT NOT NULL DEFAULT 0,
  last_error VARCHAR(512),
  next_retry_at DATETIME,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_status_next (status, next_retry_at)
);

-- ============ M2/M3 流程定义域（ADR-0013） ============

CREATE TABLE IF NOT EXISTS bpm_category (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(64) NOT NULL,
  sort INT NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_name (name)
);

CREATE TABLE IF NOT EXISTS bpm_model (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  `key` VARCHAR(64) NOT NULL COMMENT '流程标识 = BPMN process id，建后不可改',
  name VARCHAR(128) NOT NULL,
  category_id BIGINT,
  engine VARCHAR(16) NOT NULL COMMENT 'camunda/flowable',
  type VARCHAR(16) NOT NULL DEFAULT 'BPMN' COMMENT 'BPMN/SIMPLE',
  form_type VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL=动态表单; CUSTOM=远程适配器',
  form_id BIGINT,
  form_adapter_code VARCHAR(64) NULL COMMENT 'CUSTOM 时引用 bpm_form_adapter.code',
  bpmn_xml LONGTEXT COMMENT '设计源 XML',
  simple_json LONGTEXT COMMENT '简易设计器 JSON',
  field_perms TEXT NULL COMMENT '节点×字段权限矩阵 JSON',
  status VARCHAR(16) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/DEPLOYED/OFFLINE',
  latest_deployment_id VARCHAR(64),
  latest_definition_id VARCHAR(64),
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  manager_user_ids VARCHAR(255) COMMENT '模型管理员 username 逗号分隔',
  visible TINYINT NOT NULL DEFAULT 1,
  allow_cancel_running TINYINT NOT NULL DEFAULT 1,
  allow_withdraw TINYINT NOT NULL DEFAULT 0,
  icon VARCHAR(128),
  remark VARCHAR(255),
  sort INT NOT NULL DEFAULT 0,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_engine_key (engine, tenant_id, `key`)
);

CREATE TABLE IF NOT EXISTS bpm_process_definition_info (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  engine VARCHAR(16) NOT NULL,
  definition_id VARCHAR(64) NOT NULL COMMENT '引擎流程定义 id',
  deployment_id VARCHAR(64),
  model_id BIGINT,
  flow_key VARCHAR(64) NOT NULL,
  version INT,
  name VARCHAR(128),
  form_id BIGINT,
  form_type VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/CUSTOM 快照',
  form_adapter_code VARCHAR(64) NULL COMMENT 'CUSTOM 适配器编码快照',
  form_conf LONGTEXT,
  form_fields LONGTEXT,
  simple_json LONGTEXT,
  model_xml LONGTEXT COMMENT '部署 XML（策略翻译后）',
  candidate_report LONGTEXT,
  field_perms TEXT NULL COMMENT '字段权限快照',
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  suspended TINYINT NOT NULL DEFAULT 0,
  remark VARCHAR(255),
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_engine_def (engine, definition_id),
  KEY idx_model (model_id)
);

-- ============ M4 工作台 / 表单 / 通知 / 审计 ============

CREATE TABLE IF NOT EXISTS bpm_form (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(128) NOT NULL,
  remark VARCHAR(255),
  conf LONGTEXT COMMENT 'form-create 渲染配置',
  fields LONGTEXT COMMENT 'form-create 规则 JSON',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  tenant_id VARCHAR(32) NOT NULL DEFAULT '',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS bpm_user_group (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(64) NOT NULL,
  description VARCHAR(255),
  user_ids VARCHAR(1024) COMMENT 'sys_user.username 逗号分隔',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS bpm_form_adapter (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(64) NOT NULL COMMENT '适配器编码，模型 form_adapter_code 引用',
  name VARCHAR(128) NOT NULL,
  base_url VARCHAR(512) NOT NULL COMMENT '业务系统根，如 http://localhost:8084',
  hmac_secret VARCHAR(128) NULL COMMENT '空=不验签',
  timeout_ms INT NOT NULL DEFAULT 8000,
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  remark VARCHAR(255),
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_code (code)
);

CREATE TABLE IF NOT EXISTS bpm_template (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(64) NOT NULL,
  icon VARCHAR(64) DEFAULT 'Document',
  description VARCHAR(255),
  category_id BIGINT,
  engine VARCHAR(16) NOT NULL,
  definition_id VARCHAR(64) NOT NULL COMMENT 'bpm_process_definition_info.definition_id',
  flow_key VARCHAR(64),
  process_name VARCHAR(128),
  form_id BIGINT,
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  sort INT DEFAULT 0,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  deleted TINYINT DEFAULT 0,
  KEY idx_cat (category_id),
  KEY idx_def (engine, definition_id)
);

CREATE TABLE IF NOT EXISTS bpm_instance_start_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  engine VARCHAR(16) NOT NULL,
  process_instance_id VARCHAR(64) NOT NULL,
  definition_id VARCHAR(64) NOT NULL,
  flow_key VARCHAR(64),
  process_name VARCHAR(128),
  business_key VARCHAR(64),
  start_user VARCHAR(64) NOT NULL COMMENT 'sys_user.username',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_inst (engine, process_instance_id),
  KEY uk_user (start_user, created_at)
);

CREATE TABLE IF NOT EXISTS bpm_sign_task (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  engine VARCHAR(16) NOT NULL,
  process_instance_id VARCHAR(64) NOT NULL,
  parent_task_id VARCHAR(64) NOT NULL,
  parent_name VARCHAR(128),
  sub_task_id VARCHAR(64) NOT NULL,
  sign_type VARCHAR(8) NOT NULL COMMENT 'before/after',
  original_assignee VARCHAR(64),
  status VARCHAR(16) NOT NULL DEFAULT 'WAIT' COMMENT 'WAIT/DONE/CANCELED',
  reason VARCHAR(255),
  creator VARCHAR(64) NOT NULL,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_sub (engine, sub_task_id),
  KEY idx_parent (parent_task_id, status)
);

CREATE TABLE IF NOT EXISTS bpm_hook_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  hook_type VARCHAR(16) NOT NULL COMMENT 'TIMEOUT / ASSIGN',
  engine VARCHAR(16),
  process_instance_id VARCHAR(64),
  activity_id VARCHAR(128),
  payload VARCHAR(2000),
  result VARCHAR(255),
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_pid (engine, process_instance_id),
  KEY idx_type (hook_type, created_at)
);

CREATE TABLE IF NOT EXISTS bpm_deferred_assign (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  engine VARCHAR(16) NOT NULL,
  process_instance_id VARCHAR(64) NOT NULL,
  activity_id VARCHAR(64) NOT NULL,
  variable_name VARCHAR(128) NOT NULL COMMENT '表单字段=流程变量名',
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SUCCESS/FAILED/DEAD',
  retries INT NOT NULL DEFAULT 0,
  last_error VARCHAR(255) NULL,
  created_at DATETIME NOT NULL,
  updated_at DATETIME NOT NULL,
  KEY idx_pending (status, id)
) COMMENT='FORM_USER 事务提交后派单队列';

CREATE TABLE IF NOT EXISTS bpm_cc_record (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  engine VARCHAR(16) NOT NULL,
  process_instance_id VARCHAR(64) NOT NULL,
  definition_id VARCHAR(255) NULL,
  activity_id VARCHAR(64) NOT NULL,
  node_name VARCHAR(255) NULL,
  process_name VARCHAR(255) NULL,
  user_name VARCHAR(64) NOT NULL COMMENT '被抄送人 username',
  from_user VARCHAR(64) NULL COMMENT '办结触发人',
  read_flag TINYINT NOT NULL DEFAULT 0 COMMENT '0未读 1已读',
  created_at DATETIME NOT NULL,
  read_at DATETIME NULL,
  KEY idx_user (user_name, read_flag, id),
  KEY idx_pid (engine, process_instance_id)
) COMMENT='抄送记录';

CREATE TABLE IF NOT EXISTS sys_notify_template (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(128) NOT NULL,
  type VARCHAR(16) NOT NULL DEFAULT 'SITE' COMMENT 'SITE/MAIL/SMS',
  template VARCHAR(1024),
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_code (code)
);

CREATE TABLE IF NOT EXISTS sys_notify_message (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  template_code VARCHAR(64),
  type VARCHAR(16) NOT NULL DEFAULT 'SITE',
  title VARCHAR(255) NOT NULL,
  content VARCHAR(1024),
  biz_key VARCHAR(128) COMMENT 'engine:processInstanceId 或 engine:taskId',
  read_flag TINYINT NOT NULL DEFAULT 0,
  read_time DATETIME,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_user_read (user_id, read_flag)
);

CREATE TABLE IF NOT EXISTS sys_oper_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  module VARCHAR(64),
  op_type VARCHAR(32),
  op_desc VARCHAR(255),
  operator VARCHAR(64),
  operator_id BIGINT,
  request_uri VARCHAR(255),
  request_param TEXT,
  response_code INT,
  error_msg TEXT,
  ip VARCHAR(64),
  cost_ms BIGINT,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_created (created_at)
);

-- ============ 种子数据（INSERT IGNORE 可重复执行） ============

INSERT IGNORE INTO sys_tenant (id, code, name, domain, status) VALUES
 (1,'SUB-A','分子公司A','camunda',1),(2,'SUB-B','分子公司B','camunda',1),(3,'SUB-C','分子公司C','camunda',1),
 (4,'WH-N01','华北直属库','flowable',1),(5,'WH-E02','华东直属库','flowable',1),(6,'WH-S03','华南直属库','flowable',1);

INSERT IGNORE INTO sys_dept (id, parent_id, name, leader_user_id, sort, status) VALUES
 (1, 0, '集团总部', 5, 1, 1),
 (2, 1, '研发部',     2, 2, 1),
 (3, 1, '数字化中心', 4, 3, 1),
 (4, 1, '经理层',     5, 4, 1),
 (5, 1, '财务部',     9, 5, 1),
 (6, 1, '储备粮库',  10, 6, 1);

INSERT IGNORE INTO sys_post (id, code, name, sort, status) VALUES
 (1,'engineer','职员',1,1),(2,'dept_head','部门负责人',2,1),(3,'vp','集团高管',3,1),
 (4,'accountant','财务会计',4,1),(5,'keeper','仓管员',5,1),(6,'registrar','登记员',6,1);

INSERT IGNORE INTO sys_user (id, username, nickname, password, email, dept_id, status, remark) VALUES
 (1,'admin','平台管理员','{noop}admin123','admin@flowkit.local',1,1,'平台账号，首次登录后请改密'),
 (2,'zhang','张工','{noop}flowkit','zhang@flowkit.local',2,1,'研发部负责人；立项/粮食两域演示账号'),
 (3,'li','李工','{noop}flowkit','li@flowkit.local',2,1,''),
 (4,'wang','王工','{noop}flowkit','wang@flowkit.local',3,1,'数字化中心负责人'),
 (5,'boss','赵经理','{noop}flowkit','boss@flowkit.local',4,1,'经理层负责人'),
 (6,'vp1','钱副总','{noop}flowkit','vp1@flowkit.local',4,1,''),
 (7,'vp2','孙副总','{noop}flowkit','vp2@flowkit.local',4,1,''),
 (8,'vp3','周副总','{noop}flowkit','vp3@flowkit.local',4,1,''),
 (9,'fin1','吴财务','{noop}flowkit','fin1@flowkit.local',5,1,''),
 (10,'keeper','库管员老周','{noop}flowkit','keeper@flowkit.local',6,1,'储备粮库负责人'),
 (11,'reg1','登记员小陈','{noop}flowkit','reg1@flowkit.local',6,1,'');

INSERT IGNORE INTO sys_user_post (user_id, post_id) VALUES
 (2,1),(3,1),(4,1),(5,2),(6,3),(7,3),(8,3),(9,4),(10,5),(11,6);

INSERT IGNORE INTO sys_role (id, code, name, sort, data_scope, status, remark) VALUES
 (1,'super_admin','平台超管',1,'ALL',1,'全部菜单；权限通配 *:*:*'),
 (2,'model_admin','流程模型管理员',2,'DEPT',1,'建模/发布/表单'),
 (3,'approver','审批办理人',3,'SELF',1,'工作台任务与消息'),
 (4,'ops_admin','流程运维管理员',4,'ALL',1,'定义运维与实例迁移'),
 (5,'viewer','观察者',5,'SELF',1,'只读列表');

INSERT IGNORE INTO sys_user_role (user_id, role_id) VALUES
 (1,1),(5,2),(5,4),(2,3),(3,3),(4,3),(6,3),(7,3),(8,3),(9,3),(10,3),(11,3);

INSERT IGNORE INTO bpm_category (id, name, sort, status) VALUES
 (1,'立项审批',10,1),
 (2,'储备粮管理',20,1),
 (3,'人事办公',30,1),
 (4,'财务费用',40,1);

INSERT IGNORE INTO bpm_form_adapter (id, code, name, base_url, hmac_secret, timeout_ms, status, remark) VALUES
 (1,'leave','请假单（biz-example）','http://localhost:8084',NULL,8000,1,'axuu-flowkit-biz-example leave 适配器演示'),
 (2,'initiation','项目立项（biz-example）','http://localhost:8084/initiation',NULL,8000,1,'axuu-flowkit-biz-example 立项审批域适配器'),
 (3,'grain','粮食入库（biz-example）','http://localhost:8084/grain',NULL,8000,1,'axuu-flowkit-biz-example 粮食轮转域适配器');

-- 一级菜单细化：工作台 / 流程设计 / 流程分析 / 系统管理（旧「流程中心」id=2 停用）
INSERT IGNORE INTO sys_menu (id, parent_id, name, type, path, component, perms, icon, sort) VALUES
 (3,0,'工作台','M','/work',NULL,NULL,'Monitor',10),
 (4,0,'流程设计','M','/design',NULL,NULL,'SetUp',20),
 (5,0,'流程分析','M','/analyze',NULL,NULL,'DataAnalysis',30),
 (1,0,'系统管理','M','/system',NULL,NULL,'Setting',90),
 (101,1,'用户管理','C','user','system/user/index','system:user:list','User',1),
 (1011,101,'新增用户','F',NULL,NULL,'system:user:create',NULL,1),
 (1012,101,'修改用户','F',NULL,NULL,'system:user:update',NULL,2),
 (1013,101,'删除用户','F',NULL,NULL,'system:user:delete',NULL,3),
 (102,1,'部门管理','C','dept','system/dept/index','system:dept:list','OfficeBuilding',2),
 (103,1,'岗位管理','C','post','system/post/index','system:post:list','Postcard',3),
 (104,1,'角色管理','C','role','system/role/index','system:role:list','UserFilled',4),
 (105,1,'菜单管理','C','menu','system/menu/index','system:menu:list','Menu',5),
 (107,1,'操作日志','C','operlog','system/operlog/index','system:operlog:list','Document',7),
 (1071,107,'删除日志','F',NULL,NULL,'system:operlog:delete',NULL,1),
 (209,3,'流程模板','C','template','bpm/template/index','bpm:template:list','Stamp',1),
 (2091,209,'新增模板','F',NULL,NULL,'bpm:template:create',NULL,1),
 (2092,209,'修改模板','F',NULL,NULL,'bpm:template:update',NULL,2),
 (2093,209,'删除模板','F',NULL,NULL,'bpm:template:delete',NULL,3),
 (206,3,'我的任务','C','task','bpm/task/index','bpm:task:list','List',2),
 (2061,206,'办理任务','F',NULL,NULL,'bpm:task:handle',NULL,1),
 (2062,206,'退回','F',NULL,NULL,'bpm:task:return',NULL,2),
 (2063,206,'撤回','F',NULL,NULL,'bpm:task:withdraw',NULL,3),
 (2064,206,'加签/减签','F',NULL,NULL,'bpm:task:sign',NULL,4),
 (210,3,'我的抄送','C','cc','bpm/cc/index','bpm:cc:query','CopyDocument',3),
 (2101,210,'抄送查询','F',NULL,NULL,'bpm:cc:query',NULL,1),
 (2102,210,'抄送已读','F',NULL,NULL,'bpm:cc:read',NULL,2),
 (207,3,'流程实例','C','instance','bpm/instance/index','bpm:instance:list','Monitor',4),
 (2071,207,'撤销实例','F',NULL,NULL,'bpm:instance:cancel',NULL,1),
 (2072,207,'发起流程','F',NULL,NULL,'bpm:instance:start',NULL,2),
 (2073,207,'修改变量','F',NULL,NULL,'bpm:instance:variable',NULL,3),
 (2074,207,'实例迁移','F',NULL,NULL,'bpm:instance:migrate',NULL,4),
 (2075,207,'历史轨迹','F',NULL,NULL,'bpm:instance:trace',NULL,5),
 (2076,207,'打印导出','F',NULL,NULL,'bpm:instance:print',NULL,6),
 (208,3,'消息中心','C','notice','system/notice/index','system:notice:list','Bell',5),
 (2081,208,'标记已读','F',NULL,NULL,'system:notice:update',NULL,1),
 (201,4,'流程分类','C','category','bpm/category/index','bpm:category:list','FolderOpened',1),
 (2011,201,'新增分类','F',NULL,NULL,'bpm:category:create',NULL,1),
 (2012,201,'修改分类','F',NULL,NULL,'bpm:category:update',NULL,2),
 (2013,201,'删除分类','F',NULL,NULL,'bpm:category:delete',NULL,3),
 (202,4,'流程模型','C','model','bpm/model/index','bpm:model:list','SetUp',2),
 (2021,202,'新建模型','F',NULL,NULL,'bpm:model:create',NULL,1),
 (2022,202,'编辑模型','F',NULL,NULL,'bpm:model:update',NULL,2),
 (2023,202,'删除模型','F',NULL,NULL,'bpm:model:delete',NULL,3),
 (2024,202,'部署发布','F',NULL,NULL,'bpm:model:deploy',NULL,4),
 (2025,202,'导入导出','F',NULL,NULL,'bpm:model:export',NULL,5),
 (203,4,'流程定义','C','definition','bpm/definition/index','bpm:definition:list','Collection',3),
 (2031,203,'定义运维','F',NULL,NULL,'bpm:definition:update',NULL,1),
 (204,4,'表单设计','C','form','bpm/form/index','bpm:form:list','EditPen',4),
 (2041,204,'新增表单','F',NULL,NULL,'bpm:form:create',NULL,1),
 (2042,204,'修改表单','F',NULL,NULL,'bpm:form:update',NULL,2),
 (2043,204,'删除表单','F',NULL,NULL,'bpm:form:delete',NULL,3),
 (212,4,'表单适配器','C','adapter','bpm/adapter/index','bpm:adapter:list','Connection',5),
 (2121,212,'新建适配器','F',NULL,NULL,'bpm:adapter:create',NULL,1),
 (2122,212,'编辑适配器','F',NULL,NULL,'bpm:adapter:update',NULL,2),
 (2123,212,'删除适配器','F',NULL,NULL,'bpm:adapter:delete',NULL,3),
 (205,4,'工作台用户组','C','usergroup','bpm/usergroup/index','bpm:user-group:list','Avatar',6),
 (211,5,'流程分析','C','bi','bpm/bi/index','bpm:bi:view','DataAnalysis',1),
 (2111,211,'BI 查看','F',NULL,NULL,'bpm:bi:view',NULL,1),
 (108,1,'开放接入','C','access','system/access/index','system:access:list','Key',8),
 (1081,108,'接入配置','F',NULL,NULL,'system:access:update',NULL,1),
 (106,108,'租户查询','F',NULL,NULL,'system:tenant:list',NULL,2),
 (1061,108,'新增租户','F',NULL,NULL,'system:tenant:create',NULL,3),
 (1062,108,'修改租户','F',NULL,NULL,'system:tenant:update',NULL,4),
 (1063,108,'删除租户','F',NULL,NULL,'system:tenant:delete',NULL,5),
 (109,1,'调用审计','C','audit','system/audit/index','system:audit:list','Notebook',9);

-- 角色菜单：1=超管全量；其余按职责收敛（一级目录 3/4/5/1）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id) VALUES
 -- super_admin
 (1,1),(1,101),(1,1011),(1,1012),(1,1013),(1,102),(1,103),(1,104),(1,105),
 (1,106),(1,1061),(1,1062),(1,1063),(1,107),(1,1071),(1,108),(1,1081),(1,109),
 (1,3),(1,209),(1,2091),(1,2092),(1,2093),(1,206),(1,2061),(1,2062),(1,2063),(1,2064),
 (1,210),(1,2101),(1,2102),(1,207),(1,2071),(1,2072),(1,2073),(1,2074),(1,2075),(1,2076),
 (1,208),(1,2081),
 (1,4),(1,201),(1,2011),(1,2012),(1,2013),(1,202),(1,2021),(1,2022),(1,2023),(1,2024),(1,2025),
 (1,203),(1,2031),(1,204),(1,2041),(1,2042),(1,2043),(1,212),(1,2121),(1,2122),(1,2123),(1,205),
 (1,5),(1,211),(1,2111),
 -- model_admin
 (2,3),(2,209),(2,2091),(2,2092),(2,2093),(2,207),(2,2072),(2,2075),
 (2,4),(2,201),(2,2011),(2,2012),(2,2013),(2,202),(2,2021),(2,2022),(2,2023),(2,2024),(2,2025),
 (2,203),(2,2031),(2,204),(2,2041),(2,2042),(2,2043),(2,205),(2,2064),
 (2,212),(2,2121),(2,2122),(2,2123),
 -- approver
 (3,3),(3,206),(3,2061),(3,2062),(3,2063),(3,2064),
 (3,207),(3,2071),(3,2072),(3,2075),(3,2076),
 (3,208),(3,2081),(3,209),(3,210),(3,2101),(3,2102),
 (3,5),(3,211),(3,2111),
 -- ops_admin
 (4,3),(4,206),(4,2061),(4,2064),(4,207),(4,2071),(4,2072),(4,2073),(4,2074),(4,2075),(4,2076),(4,209),(4,2091),(4,2092),(4,2093),
 (4,4),(4,201),(4,2011),(4,2012),(4,2013),(4,203),(4,2031),(4,204),(4,2041),(4,2042),(4,2043),
 -- viewer
 (5,3),(5,207),(5,2075),(5,2076),(5,209),(5,4),(5,203),(5,2031);

INSERT IGNORE INTO sys_notify_template (id, code, name, type, template, status) VALUES
 (1,'bpm_task_assigned','任务到达','SITE','你有新任务待办理：{processName} / {taskName}',1),
 (2,'bpm_task_timeout','超时提醒','SITE','任务「{taskName}」已超时{duration}，请尽快办理（第{remindCount}/{maxRemind}次催办）',1),
 (3,'bpm_process_approve','审批通过','SITE','你发起的「{processName}」已审批通过',1),
 (4,'bpm_process_reject','审批驳回','SITE','你发起的「{processName}」被驳回：{reason}',1),
 (5,'bpm_process_cc','抄送通知','SITE','{startUser} 向你抄送了「{processName}」',1),
 (6,'bpm_task_urge','手动催办','SITE','{fromUser} 催办：{taskName}',1);

-- 开放接入表（open_* 共 9 张）已下沉至各引擎独立库（flowkit_camunda / flowkit_flowable），
-- 由 camunda-open / flowable-open 的 OpenSchemaInitializer 启动时自动幂等创建。

-- ============ 专用应用账号（按需执行；密码自行替换，并同步 MYSQL_PASSWORD） ============
-- CREATE USER 'flowkit_admin'@'%' IDENTIFIED BY 'change-me-to-a-strong-password';
-- GRANT ALL PRIVILEGES ON flowkit_admin.* TO 'flowkit_admin'@'%';
-- FLUSH PRIVILEGES;
