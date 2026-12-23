CREATE TABLE IF NOT EXISTS oa_dept (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  dept_code VARCHAR(64) NOT NULL,
  dept_name VARCHAR(128) NOT NULL,
  parent_code VARCHAR(64) NOT NULL DEFAULT '',
  ancestors VARCHAR(1024) NOT NULL DEFAULT '',
  leader_username VARCHAR(64),
  sort INT NOT NULL DEFAULT 0,
  status INT NOT NULL DEFAULT 1,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_oa_dept_code UNIQUE (dept_code)
);

CREATE TABLE IF NOT EXISTS oa_position (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  position_code VARCHAR(64) NOT NULL,
  position_name VARCHAR(128) NOT NULL,
  sort INT NOT NULL DEFAULT 0,
  status INT NOT NULL DEFAULT 1,
  remark VARCHAR(255),
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_oa_position_code UNIQUE (position_code)
);

CREATE TABLE IF NOT EXISTS oa_role (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  role_code VARCHAR(64) NOT NULL,
  role_name VARCHAR(128) NOT NULL,
  data_scope VARCHAR(24) NOT NULL DEFAULT 'SELF',
  sort INT NOT NULL DEFAULT 0,
  status INT NOT NULL DEFAULT 1,
  remark VARCHAR(255),
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_oa_role_code UNIQUE (role_code)
);

CREATE TABLE IF NOT EXISTS oa_role_dept (
  role_code VARCHAR(64) NOT NULL,
  dept_code VARCHAR(64) NOT NULL,
  CONSTRAINT pk_oa_role_dept PRIMARY KEY (role_code, dept_code)
);

CREATE TABLE IF NOT EXISTS oa_employee (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(64) NOT NULL,
  employee_no VARCHAR(64) NOT NULL,
  display_name VARCHAR(128) NOT NULL,
  dept_code VARCHAR(64) NOT NULL,
  position_code VARCHAR(64),
  email VARCHAR(128),
  mobile VARCHAR(32),
  hire_date DATE,
  sort INT NOT NULL DEFAULT 0,
  status INT NOT NULL DEFAULT 1,
  remark VARCHAR(255),
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_oa_employee_username UNIQUE (username),
  CONSTRAINT uk_oa_employee_no UNIQUE (employee_no)
);

CREATE TABLE IF NOT EXISTS oa_user_role (
  username VARCHAR(64) NOT NULL,
  role_code VARCHAR(64) NOT NULL,
  CONSTRAINT pk_oa_user_role PRIMARY KEY (username, role_code)
);
