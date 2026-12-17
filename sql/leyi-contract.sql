-- Run in the target mars-admin MySQL 8 schema after mars-system.sql.
CREATE TABLE IF NOT EXISTS ly_batch (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, digest CHAR(64) NOT NULL UNIQUE, filename VARCHAR(255) NOT NULL,
 as_of DATE NOT NULL, operator_id BIGINT NOT NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS ly_state (
 id TINYINT PRIMARY KEY, batch_id BIGINT NULL, revision BIGINT NOT NULL DEFAULT 0
) ENGINE=InnoDB;
INSERT IGNORE INTO ly_state(id,revision) VALUES (1,0);
CREATE TABLE IF NOT EXISTS ly_balance (
 batch_id BIGINT NOT NULL, code VARCHAR(100) NOT NULL, name VARCHAR(512) NOT NULL, source_row INT NOT NULL,
 amount DECIMAL(18,2), unbilled DECIMAL(18,2), payable DECIMAL(18,2), receivable DECIMAL(18,2),
 raw_invoice TEXT, raw_pay TEXT, raw_receipt TEXT,
 PRIMARY KEY(batch_id,code), FOREIGN KEY(batch_id) REFERENCES ly_batch(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS ly_plan (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, batch_id BIGINT NOT NULL, code VARCHAR(100) NOT NULL,
 kind VARCHAR(12) NOT NULL, seq INT NOT NULL, percent DECIMAL(12,8) NOT NULL, due DATE,
 UNIQUE KEY(batch_id,code,kind,seq), FOREIGN KEY(batch_id,code) REFERENCES ly_balance(batch_id,code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS ly_actual (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, plan_id BIGINT NOT NULL, happened DATE NOT NULL, amount DECIMAL(18,2) NOT NULL,
 KEY(plan_id,happened), FOREIGN KEY(plan_id) REFERENCES ly_plan(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
START TRANSACTION;
INSERT INTO sys_config_group(group_code,group_name,config_value,sort)
SELECT 'system','系统配置',JSON_OBJECT('siteName','乐易'),1
WHERE NOT EXISTS (SELECT 1 FROM sys_config_group WHERE group_code='system');
UPDATE sys_config_group
SET config_value=JSON_SET(COALESCE(config_value,JSON_OBJECT()),'$.siteName','乐易')
WHERE group_code='system' AND COALESCE(JSON_UNQUOTE(JSON_EXTRACT(config_value,'$.siteName')),'')
    IN ('','Mars管理系统','Mars Admin','Mars-Admin');
INSERT INTO sys_menu(parent_id,name,type,path,component,permission,icon,sort,visible,status,is_frame,deleted)
SELECT 0,'合同双月汇总',2,'/contract/bimonth','/contract/bimonth/index','contract:report:view','CalendarOutline',0,1,1,0,0
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE path='/contract/bimonth' AND deleted=0);
SET @ly_menu=(SELECT MIN(id) FROM sys_menu WHERE path='/contract/bimonth' AND deleted=0);
INSERT INTO sys_menu(parent_id,name,type,permission,sort,visible,status,deleted)
SELECT @ly_menu,x.title,3,x.perm,x.seq,1,1,0 FROM (
SELECT '导入台账' title,'contract:report:import' perm,1 seq UNION ALL SELECT '保存排期','contract:report:edit',2
UNION ALL SELECT '导出双月表','contract:report:export',3) x
WHERE NOT EXISTS (SELECT 1 FROM sys_menu m WHERE m.parent_id=@ly_menu AND m.permission=x.perm AND m.deleted=0);
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT 1,id FROM sys_menu m WHERE (id=@ly_menu OR parent_id=@ly_menu) AND deleted=0
AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm WHERE rm.role_id=1 AND rm.menu_id=m.id);
SET @ly_official_menu = (
  SELECT m.id FROM sys_menu m
  WHERE m.id=279 AND m.parent_id=0 AND m.type=1 AND m.is_frame=1
    AND m.name='系统官网' AND m.component='https://mars-coder.cn'
    AND NOT EXISTS (SELECT 1 FROM sys_menu child WHERE child.parent_id=m.id)
  FOR UPDATE
);
DELETE FROM sys_role_menu WHERE menu_id=@ly_official_menu;
DELETE FROM sys_menu WHERE id=@ly_official_menu;
COMMIT;
