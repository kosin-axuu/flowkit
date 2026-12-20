CREATE TABLE IF NOT EXISTS sample_leave (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  business_key VARCHAR(64) NOT NULL,
  applicant VARCHAR(64) NOT NULL,
  leave_type VARCHAR(32) NOT NULL,
  days INT NOT NULL,
  reason VARCHAR(512),
  status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
  process_instance_id VARCHAR(64),
  engine VARCHAR(16),
  approved TINYINT NULL,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_bk (business_key)
);

-- ============ 立项审批域（原 camunda-biz 迁入） ============
CREATE TABLE IF NOT EXISTS biz_proj_initiation (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  business_key VARCHAR(64) NOT NULL,
  project_name VARCHAR(128) NOT NULL,
  project_type VARCHAR(32) NOT NULL COMMENT 'NORMAL/ROTATION_REFORM/DATA_PLATFORM',
  amount DECIMAL(18,2) NOT NULL,
  department VARCHAR(64),
  applicant VARCHAR(64) NOT NULL,
  packed TINYINT NOT NULL DEFAULT 0,
  hours_plan DECIMAL(12,2) DEFAULT 0,
  budget_total DECIMAL(18,2) DEFAULT 0,
  status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
  engine VARCHAR(16),
  process_instance_id VARCHAR(64),
  approved TINYINT NULL,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_init_bk (business_key)
);

CREATE TABLE IF NOT EXISTS biz_budget_change (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  business_key VARCHAR(64) NOT NULL,
  initiation_id BIGINT NOT NULL,
  change_amount DECIMAL(18,2) NOT NULL,
  reason VARCHAR(255),
  applicant VARCHAR(64) NOT NULL,
  status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
  engine VARCHAR(16),
  process_instance_id VARCHAR(64),
  approved TINYINT NULL,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_budget_bk (business_key)
);

-- ============ 粮食轮转域（原 flowable-biz 迁入） ============
CREATE TABLE IF NOT EXISTS biz_storage_house (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  house_code VARCHAR(32) NOT NULL,
  warehouse VARCHAR(32) NOT NULL,
  capacity_ton DECIMAL(12,2),
  status VARCHAR(16) NOT NULL DEFAULT 'READY',
  temp_cable_placed TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_wh_house (warehouse, house_code)
);

CREATE TABLE IF NOT EXISTS biz_grain_receipt (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  business_key VARCHAR(64) NOT NULL,
  plate_no VARCHAR(32) NOT NULL,
  variety VARCHAR(32) NOT NULL COMMENT 'WHEAT/RICE/MAIZE',
  grade VARCHAR(8),
  carrier VARCHAR(64),
  house_code VARCHAR(32),
  gross_weight DECIMAL(12,2),
  tare_weight DECIMAL(12,2),
  net_weight DECIMAL(12,2),
  moisture DECIMAL(5,2),
  impurity DECIMAL(5,2),
  food_safety VARCHAR(16) DEFAULT 'PASS',
  judgement VARCHAR(16) COMMENT 'PASS/DEDUCT/REJECT',
  applicant VARCHAR(64) NOT NULL,
  status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
  engine VARCHAR(16),
  process_instance_id VARCHAR(64),
  approved TINYINT NULL,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_receipt_bk (business_key)
);

CREATE TABLE IF NOT EXISTS biz_rotation_plan (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  business_key VARCHAR(64) NOT NULL,
  house_code VARCHAR(32) NOT NULL,
  variety VARCHAR(32) NOT NULL,
  plan_out_ton DECIMAL(12,2) NOT NULL,
  basis VARCHAR(16) NOT NULL DEFAULT 'QUALITY' COMMENT 'QUALITY/AGE',
  applicant VARCHAR(64) NOT NULL,
  status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
  engine VARCHAR(16),
  process_instance_id VARCHAR(64),
  approved TINYINT NULL,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_rotation_bk (business_key)
);
