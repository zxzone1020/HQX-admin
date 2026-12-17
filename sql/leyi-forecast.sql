-- 乐易合同收付款预测（条款层）。在目标库执行完 mars-system.sql、leyi-contract.sql 之后再执行本脚本。
-- 与 ly_batch/ly_balance/ly_plan 的“余额排期”分离：此处金额基数是合同/子项目含税额。

CREATE TABLE IF NOT EXISTS ly_fc_setting (
 id TINYINT PRIMARY KEY,
 prepay_ratio DECIMAL(5,2) NOT NULL DEFAULT 10.00,
 arrival_ratio DECIMAL(5,2) NOT NULL DEFAULT 30.00,
 acceptance_ratio DECIMAL(5,2) NOT NULL DEFAULT 55.00,
 warranty_ratio DECIMAL(5,2) NOT NULL DEFAULT 5.00,
 account_months INT NOT NULL DEFAULT 2,
 warranty_months INT NOT NULL DEFAULT 24,
 due_soon_days INT NOT NULL DEFAULT 30,
 updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT IGNORE INTO ly_fc_setting(id) VALUES (1);

CREATE TABLE IF NOT EXISTS ly_fc_contract (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 code VARCHAR(100) NOT NULL,
 name VARCHAR(512) NOT NULL DEFAULT '',
 amount_tax DECIMAL(18,2) NULL,
 sign_date DATE NULL,
 owner_id BIGINT NULL,
 defaults_json JSON NULL,
 batch_id BIGINT NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 UNIQUE KEY uk_fc_contract_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ly_fc_event (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 contract_id BIGINT NOT NULL,
 subproject VARCHAR(128) NOT NULL DEFAULT '',
 type VARCHAR(16) NOT NULL,
 planned_date DATE NULL,
 actual_date DATE NULL,
 updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 UNIQUE KEY uk_fc_event (contract_id, subproject, type),
 KEY idx_fc_event_acceptance (type, actual_date),
 CONSTRAINT fk_fc_event_contract FOREIGN KEY (contract_id) REFERENCES ly_fc_contract(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ly_fc_purchase (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 sales_contract_id BIGINT NOT NULL,
 contract_no VARCHAR(100) NOT NULL DEFAULT '',
 supplier VARCHAR(255) NOT NULL DEFAULT '',
 amount_tax DECIMAL(18,2) NULL,
 sign_date DATE NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 KEY idx_fc_purchase_sales (sales_contract_id),
 CONSTRAINT fk_fc_purchase_contract FOREIGN KEY (sales_contract_id) REFERENCES ly_fc_contract(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ly_fc_node (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 contract_id BIGINT NOT NULL,
 subproject VARCHAR(128) NOT NULL DEFAULT '',
 direction VARCHAR(8) NOT NULL,
 category VARCHAR(16) NOT NULL,
 seq INT NOT NULL,
 base_amount DECIMAL(18,2) NULL,
 ratio DECIMAL(12,8) NULL,
 fixed_amount DECIMAL(18,2) NULL,
 event_type VARCHAR(16) NULL,
 invoice_planned_date DATE NULL,
 invoice_actual_date DATE NULL,
 term_months INT NULL,
 term_days INT NULL,
 warranty_months INT NULL,
 due_rule_date DATE NULL,
 due_override_date DATE NULL,
 purchase_id BIGINT NULL,
 owner_id BIGINT NULL,
 note VARCHAR(512) NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 UNIQUE KEY uk_fc_node (contract_id, subproject, direction, seq),
 KEY idx_fc_node_due (due_rule_date),
 KEY idx_fc_node_purchase (purchase_id),
 CONSTRAINT fk_fc_node_contract FOREIGN KEY (contract_id) REFERENCES ly_fc_contract(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ly_fc_actual (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 node_id BIGINT NOT NULL,
 kind VARCHAR(12) NOT NULL,
 happened DATE NOT NULL,
 amount DECIMAL(18,2) NOT NULL,
 note VARCHAR(512) NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 KEY idx_fc_actual_node (node_id, happened),
 CONSTRAINT fk_fc_actual_node FOREIGN KEY (node_id) REFERENCES ly_fc_node(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ly_fc_reminder (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 node_id BIGINT NOT NULL,
 status VARCHAR(20) NOT NULL,
 due_date DATE NOT NULL,
 due_version INT NOT NULL DEFAULT 0,
 point INT NOT NULL,
 channel VARCHAR(16) NOT NULL,
 remind_at DATETIME NULL,
 sent_at DATETIME NULL,
 ack_at DATETIME NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE KEY uk_fc_reminder (node_id, due_version, point, channel),
 KEY idx_fc_reminder_due (due_date),
 CONSTRAINT fk_fc_reminder_node FOREIGN KEY (node_id) REFERENCES ly_fc_node(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

START TRANSACTION;
INSERT INTO sys_menu(parent_id,name,type,path,component,permission,icon,sort,visible,status,is_frame,deleted)
SELECT 0,'合同收付款预测',2,'/contract/forecast','/contract/forecast/index','contract:forecast:view','AnalyticsOutline',1,1,1,0,0
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE path='/contract/forecast' AND deleted=0);
SET @fc_menu=(SELECT MIN(id) FROM sys_menu WHERE path='/contract/forecast' AND deleted=0);
INSERT INTO sys_menu(parent_id,name,type,permission,sort,visible,status,deleted)
SELECT @fc_menu,x.title,3,x.perm,x.seq,1,1,0 FROM (
SELECT '导入条款' title,'contract:forecast:import' perm,1 seq UNION ALL SELECT '编辑节点','contract:forecast:edit',2
UNION ALL SELECT '导出预测','contract:forecast:export',3 UNION ALL SELECT '质保提醒','contract:forecast:remind',4) x
WHERE NOT EXISTS (SELECT 1 FROM sys_menu m WHERE m.parent_id=@fc_menu AND m.permission=x.perm AND m.deleted=0);
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT 1,id FROM sys_menu m WHERE (id=@fc_menu OR parent_id=@fc_menu) AND deleted=0
AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm WHERE rm.role_id=1 AND rm.menu_id=m.id);
COMMIT;
