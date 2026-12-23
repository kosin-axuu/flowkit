-- axuu-flowkit-oa-mock：公司公共人事 OA（可选 MySQL 存储初始化）
-- 默认 H2 文件库启动时由 classpath:schema.sql 幂等建表；使用 MySQL 时先执行本脚本。
CREATE DATABASE IF NOT EXISTS flowkit_oa_mock DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE flowkit_oa_mock;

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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='公共 OA 部门树';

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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='公共 OA 岗位目录';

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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='公共 OA 角色与数据范围';

CREATE TABLE IF NOT EXISTS oa_role_dept (
  role_code VARCHAR(64) NOT NULL,
  dept_code VARCHAR(64) NOT NULL,
  CONSTRAINT pk_oa_role_dept PRIMARY KEY (role_code, dept_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='CUSTOM_DEPT 角色自定义部门';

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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='公共 OA 人员档案';

CREATE TABLE IF NOT EXISTS oa_user_role (
  username VARCHAR(64) NOT NULL,
  role_code VARCHAR(64) NOT NULL,
  CONSTRAINT pk_oa_user_role PRIMARY KEY (username, role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='公共 OA 人员角色关联';

-- 首次启动由应用 OaSeedDataInitializer 在空库写入演示组织与人员。
-- 如生产库使用专用账号，请由 DBA 执行（密码自行替换）：
-- CREATE USER 'flowkit_oa_mock'@'%' IDENTIFIED BY 'change-me';
-- GRANT ALL PRIVILEGES ON flowkit_oa_mock.* TO 'flowkit_oa_mock'@'%';
