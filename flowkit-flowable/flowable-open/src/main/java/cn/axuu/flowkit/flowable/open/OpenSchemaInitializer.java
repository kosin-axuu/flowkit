package cn.axuu.flowkit.flowable.open;

import jakarta.annotation.PostConstruct;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 启动时在当前引擎库幂等创建开放接入所需的 9 张轻量表（无需依赖 admin）。 */
@Component
public class OpenSchemaInitializer {
    private final JdbcTemplate jdbc;

    public OpenSchemaInitializer(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @PostConstruct
    public void init() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS open_flow_binding (
                  id BIGINT AUTO_INCREMENT PRIMARY KEY,
                  binding_key VARCHAR(64) NOT NULL,
                  process_key VARCHAR(64) NOT NULL,
                  remark VARCHAR(255),
                  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  UNIQUE KEY uk_binding (binding_key)
                )""");
        jdbc.execute("""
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
                  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
                  process_instance_id VARCHAR(64),
                  definition_id VARCHAR(64),
                  grant_id BIGINT,
                  callback_status VARCHAR(16),
                  callback_error VARCHAR(255),
                  callback_retries INT NOT NULL DEFAULT 0,
                  decided_at DATETIME,
                  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
                  UNIQUE KEY uk_apply_no (apply_no),
                  KEY idx_status (status, id)
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS open_app_grant (
                  id BIGINT AUTO_INCREMENT PRIMARY KEY,
                  apply_id BIGINT NOT NULL,
                  system_code VARCHAR(64) NOT NULL,
                  env VARCHAR(16) NOT NULL,
                  tenant_id VARCHAR(32) NULL,
                  clients VARCHAR(64) NOT NULL,
                  actions VARCHAR(512) NOT NULL,
                  callback_url VARCHAR(512),
                  code_prefix VARCHAR(16) NOT NULL,
                  code_hash CHAR(64) NOT NULL,
                  plain_code VARCHAR(80) NULL,
                  status TINYINT NOT NULL DEFAULT 1,
                  expires_at DATETIME NOT NULL,
                  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
                  UNIQUE KEY uk_prefix (code_prefix),
                  KEY idx_apply (apply_id)
                )""");
        jdbc.execute("""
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
                  KEY idx_created (created_at)
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS open_idempotency (
                  id BIGINT AUTO_INCREMENT PRIMARY KEY,
                  grant_id BIGINT NOT NULL,
                  idem_key VARCHAR(64) NOT NULL,
                  response_json TEXT,
                  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
                  UNIQUE KEY uk_grant_key (grant_id, idem_key)
                )""");
        jdbc.execute("""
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
                  callback_url VARCHAR(512),
                  status VARCHAR(16) NOT NULL DEFAULT 'RUNNING',
                  approved TINYINT NULL,
                  callback_status VARCHAR(16),
                  callback_error VARCHAR(255),
                  callback_retries INT NOT NULL DEFAULT 0,
                  finished_at DATETIME,
                  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
                  UNIQUE KEY uk_pid (process_instance_id),
                  KEY idx_sys_bk (system_code, env, business_key),
                  KEY idx_status (status, id)
                )""");
        jdbc.execute("""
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
                  UNIQUE KEY uk_sub (sub_task_id),
                  KEY idx_parent (parent_task_id, status)
                )""");
        jdbc.execute("""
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
                  KEY idx_user (user_name, id),
                  KEY idx_pid (process_instance_id)
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS open_notify_record (
                  id BIGINT AUTO_INCREMENT PRIMARY KEY,
                  system_code VARCHAR(64) NOT NULL,
                  env VARCHAR(16) NOT NULL,
                  process_instance_id VARCHAR(64),
                  business_key VARCHAR(128),
                  user_name VARCHAR(64) NOT NULL,
                  type VARCHAR(64) NOT NULL,
                  title VARCHAR(128) NOT NULL,
                  content VARCHAR(512),
                  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
                  KEY idx_user (user_name, id)
                )""");
        ensureColumn("open_access_apply", "tenant_id", "VARCHAR(32) NULL AFTER env");
        ensureColumn("open_app_grant", "tenant_id", "VARCHAR(32) NULL AFTER env");
        ensureColumn("open_biz_instance", "tenant_id", "VARCHAR(32) NULL AFTER env");
    }

    private void ensureColumn(String table, String column, String definition) {
        Integer cnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?",
                Integer.class, table, column);
        if (cnt == null || cnt == 0) {
            jdbc.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        }
    }
}
