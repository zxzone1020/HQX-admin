-- 由 Excel 项目统计生成：第1档 8 份完整合同（金额取原表 C 列）
DELETE FROM ly_fc_contract WHERE code IN ('7300002632','7300002665','7400001074','7300003175','7600013177','7600012197','7300003428','7300003542');

-- 7300002632 白鹤滩电站油质监测机柜总装成套及阜康电站1#-3#机组智慧监测设备总装成套买卖合
INSERT INTO ly_fc_contract(code,name,amount_tax,sign_date) VALUES('7300002632','白鹤滩电站油质监测机柜总装成套及阜康电站1#-3#机组智慧监测设备总装成套买卖合同',2948500.00,'2024-10-23');
SET @cid=LAST_INSERT_ID();
INSERT INTO ly_fc_event(contract_id,subproject,type,planned_date,actual_date) VALUES (@cid,'','SIGN','2024-10-23',NULL),(@cid,'','ARRIVAL','2024-11-13',NULL),(@cid,'','ACCEPTANCE','2025-06-17',NULL);
INSERT INTO ly_fc_node(contract_id,subproject,direction,category,seq,base_amount,ratio,fixed_amount,event_type,invoice_planned_date,invoice_actual_date,term_months,term_days,warranty_months,due_rule_date,due_override_date,purchase_id) VALUES
(@cid,'1-1','RECEIVE','ARRIVAL',1,146000.00,40.00000000,58400.00,'ARRIVAL','2024-12-11',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'1-1','RECEIVE','ACCEPTANCE',2,146000.00,50.00000000,73000.00,'ACCEPTANCE','2025-07-24',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'1-1','RECEIVE','WARRANTY',3,146000.00,10.00000000,14600.00,'ACCEPTANCE','2025-07-24',NULL,NULL,NULL,24,NULL,'2027-07-24',NULL),
(@cid,'1-2','RECEIVE','ARRIVAL',1,2802500.00,40.00000000,1121000.00,'ARRIVAL','2024-11-13',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'1-2','RECEIVE','ACCEPTANCE',2,2802500.00,50.00000000,1401250.00,'ACCEPTANCE','2025-06-17',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'1-2','RECEIVE','WARRANTY',3,2802500.00,10.00000000,280250.00,'ACCEPTANCE','2025-06-17',NULL,NULL,NULL,24,NULL,'2027-06-17',NULL);
INSERT INTO ly_fc_actual(node_id,kind,happened,amount) SELECT id,'RECEIPT','2024-12-11',58400.00 FROM ly_fc_node WHERE contract_id=@cid AND subproject='1-1' AND seq=1;
INSERT INTO ly_fc_actual(node_id,kind,happened,amount) SELECT id,'RECEIPT','2025-07-24',73000.00 FROM ly_fc_node WHERE contract_id=@cid AND subproject='1-1' AND seq=2;
INSERT INTO ly_fc_actual(node_id,kind,happened,amount) SELECT id,'RECEIPT','2024-11-13',1121000.00 FROM ly_fc_node WHERE contract_id=@cid AND subproject='1-2' AND seq=1;
INSERT INTO ly_fc_actual(node_id,kind,happened,amount) SELECT id,'RECEIPT','2025-06-17',1401250.00 FROM ly_fc_node WHERE contract_id=@cid AND subproject='1-2' AND seq=2;

-- 7300002665 安康电站1#、2#机组智慧总装成套及其2#无源无线测温装置买卖合同
INSERT INTO ly_fc_contract(code,name,amount_tax,sign_date) VALUES('7300002665','安康电站1#、2#机组智慧总装成套及其2#无源无线测温装置买卖合同',3599730.00,'2024-10-31');
SET @cid=LAST_INSERT_ID();
INSERT INTO ly_fc_event(contract_id,subproject,type,planned_date,actual_date) VALUES (@cid,'','SIGN','2024-10-31',NULL),(@cid,'','ARRIVAL','2024-11-27',NULL),(@cid,'','ACCEPTANCE','2025-03-25',NULL);
INSERT INTO ly_fc_node(contract_id,subproject,direction,category,seq,base_amount,ratio,fixed_amount,event_type,invoice_planned_date,invoice_actual_date,term_months,term_days,warranty_months,due_rule_date,due_override_date,purchase_id) VALUES
(@cid,'2-1','RECEIVE','ARRIVAL',1,1548856.00,40.00000000,619542.40,'ARRIVAL','2024-11-27',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'2-1','RECEIVE','ACCEPTANCE',2,1548856.00,50.00000000,774428.00,'ACCEPTANCE','2025-03-25',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'2-1','RECEIVE','WARRANTY',3,1548856.00,10.00000000,154885.60,'ACCEPTANCE','2025-03-25',NULL,NULL,NULL,24,NULL,'2027-03-25',NULL),
(@cid,'2-2','RECEIVE','ARRIVAL',1,1705494.00,40.00000000,682197.60,'ARRIVAL','2025-12-10',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'2-2','RECEIVE','ACCEPTANCE',2,1705494.00,50.00000000,852747.00,'ACCEPTANCE','2026-06-11',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'2-2','RECEIVE','WARRANTY',3,1705494.00,10.00000000,170549.40,'ACCEPTANCE','2026-06-11',NULL,NULL,NULL,24,NULL,NULL,NULL),
(@cid,'2-3','RECEIVE','ARRIVAL',1,345380.00,40.00000000,138152.00,'ARRIVAL','2026-12-15',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'2-3','RECEIVE','ACCEPTANCE',2,345380.00,50.00000000,172690.00,'ACCEPTANCE','2026-12-15',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'2-3','RECEIVE','WARRANTY',3,345380.00,10.00000000,34538.00,'ACCEPTANCE','2026-12-15',NULL,NULL,NULL,24,NULL,NULL,NULL);
INSERT INTO ly_fc_actual(node_id,kind,happened,amount) SELECT id,'RECEIPT','2024-11-27',619542.40 FROM ly_fc_node WHERE contract_id=@cid AND subproject='2-1' AND seq=1;
INSERT INTO ly_fc_actual(node_id,kind,happened,amount) SELECT id,'RECEIPT','2025-06-13',774428.00 FROM ly_fc_node WHERE contract_id=@cid AND subproject='2-1' AND seq=2;
INSERT INTO ly_fc_actual(node_id,kind,happened,amount) SELECT id,'RECEIPT','2026-01-30',682197.60 FROM ly_fc_node WHERE contract_id=@cid AND subproject='2-2' AND seq=1;

-- 7400001074 苏能白音华项目1-2#碳刷打火在线监测采购
INSERT INTO ly_fc_contract(code,name,amount_tax,sign_date) VALUES('7400001074','苏能白音华项目1-2#碳刷打火在线监测采购',122062.60,NULL);
SET @cid=LAST_INSERT_ID();
INSERT INTO ly_fc_event(contract_id,subproject,type,planned_date,actual_date) VALUES (@cid,'','ARRIVAL','2026-01-05',NULL);
INSERT INTO ly_fc_node(contract_id,subproject,direction,category,seq,base_amount,ratio,fixed_amount,event_type,invoice_planned_date,invoice_actual_date,term_months,term_days,warranty_months,due_rule_date,due_override_date,purchase_id) VALUES
(@cid,'','RECEIVE','ADVANCE',1,122062.60,10.00000000,12206.26,'SIGN','2025-12-08',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'','RECEIVE','ARRIVAL',2,122062.60,90.00000000,109856.34,'ARRIVAL','2026-01-05',NULL,2,NULL,NULL,NULL,NULL,NULL);

-- 7300003175 安康1#水轮机数据采集箱体及通讯设备
INSERT INTO ly_fc_contract(code,name,amount_tax,sign_date) VALUES('7300003175','安康1#水轮机数据采集箱体及通讯设备',299200.00,NULL);
SET @cid=LAST_INSERT_ID();
INSERT INTO ly_fc_event(contract_id,subproject,type,planned_date,actual_date) VALUES (@cid,'','ARRIVAL','2025-12-17',NULL),(@cid,'','ACCEPTANCE','2026-06-09',NULL);
INSERT INTO ly_fc_node(contract_id,subproject,direction,category,seq,base_amount,ratio,fixed_amount,event_type,invoice_planned_date,invoice_actual_date,term_months,term_days,warranty_months,due_rule_date,due_override_date,purchase_id) VALUES
(@cid,'','RECEIVE','ACCEPTANCE',1,299200.00,100.00000000,35200.00,'ACCEPTANCE','2025-09-17',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'4-2','RECEIVE','ARRIVAL',1,264000.00,45.00000000,118800.00,'ARRIVAL','2025-12-17',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'4-2','RECEIVE','ACCEPTANCE',2,264000.00,50.00000000,132000.00,'ACCEPTANCE','2026-06-09',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'4-2','RECEIVE','WARRANTY',3,264000.00,5.00000000,13200.00,'ACCEPTANCE','2026-06-09',NULL,NULL,NULL,24,NULL,NULL,NULL);
INSERT INTO ly_fc_actual(node_id,kind,happened,amount) SELECT id,'RECEIPT','2026-07-21',132000.00 FROM ly_fc_node WHERE contract_id=@cid AND subproject='4-2' AND seq=2;

-- 7600013177 水泵试验台架静压轴承部件采购
INSERT INTO ly_fc_contract(code,name,amount_tax,sign_date) VALUES('7600013177','水泵试验台架静压轴承部件采购',1650930.00,NULL);
SET @cid=LAST_INSERT_ID();
INSERT INTO ly_fc_event(contract_id,subproject,type,planned_date,actual_date) VALUES (@cid,'','ACCEPTANCE','2026-09-15',NULL);
INSERT INTO ly_fc_node(contract_id,subproject,direction,category,seq,base_amount,ratio,fixed_amount,event_type,invoice_planned_date,invoice_actual_date,term_months,term_days,warranty_months,due_rule_date,due_override_date,purchase_id) VALUES
(@cid,'','RECEIVE','ACCEPTANCE',1,1650930.00,30.00000000,495279.00,'ACCEPTANCE','2025-11-14',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'','RECEIVE','ACCEPTANCE',2,1650930.00,65.00000000,503352.85,'ACCEPTANCE','2026-09-15',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'','RECEIVE','ACCEPTANCE',3,1650930.00,65.00000000,569751.65,'ACCEPTANCE','2026-09-15',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'','RECEIVE','WARRANTY',4,1650930.00,5.00000000,82546.50,'ACCEPTANCE','2026-09-15',NULL,NULL,NULL,24,NULL,NULL,NULL);

-- 7600012197 主轴密封试验台
INSERT INTO ly_fc_contract(code,name,amount_tax,sign_date) VALUES('7600012197','主轴密封试验台',1939999.82,NULL);
SET @cid=LAST_INSERT_ID();
INSERT INTO ly_fc_event(contract_id,subproject,type,planned_date,actual_date) VALUES (@cid,'','ACCEPTANCE','2026-01-07',NULL);
INSERT INTO ly_fc_node(contract_id,subproject,direction,category,seq,base_amount,ratio,fixed_amount,event_type,invoice_planned_date,invoice_actual_date,term_months,term_days,warranty_months,due_rule_date,due_override_date,purchase_id) VALUES
(@cid,'','RECEIVE','ACCEPTANCE',1,1939999.82,95.00000000,1842999.83,'ACCEPTANCE','2026-01-07',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'','RECEIVE','WARRANTY',2,1939999.82,5.00000000,96999.99,'ACCEPTANCE','2026-01-07',NULL,NULL,NULL,24,NULL,NULL,NULL);

-- 7300003428 高度集成的抽水蓄能机组智能部件样机总装测试采购
INSERT INTO ly_fc_contract(code,name,amount_tax,sign_date) VALUES('7300003428','高度集成的抽水蓄能机组智能部件样机总装测试采购',78500.00,NULL);
SET @cid=LAST_INSERT_ID();
INSERT INTO ly_fc_event(contract_id,subproject,type,planned_date,actual_date) VALUES (@cid,'','ACCEPTANCE','2026-01-19',NULL);
INSERT INTO ly_fc_node(contract_id,subproject,direction,category,seq,base_amount,ratio,fixed_amount,event_type,invoice_planned_date,invoice_actual_date,term_months,term_days,warranty_months,due_rule_date,due_override_date,purchase_id) VALUES
(@cid,'','RECEIVE','ACCEPTANCE',1,78500.00,95.00000000,74575.00,'ACCEPTANCE','2026-01-19',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'','RECEIVE','WARRANTY',2,78500.00,5.00000000,3925.00,'ACCEPTANCE','2026-01-19',NULL,NULL,NULL,24,NULL,NULL,NULL);

-- 7300003542 潘口抽蓄轴承油液在线过滤装置及其控制柜总装成套采购
INSERT INTO ly_fc_contract(code,name,amount_tax,sign_date) VALUES('7300003542','潘口抽蓄轴承油液在线过滤装置及其控制柜总装成套采购',1362000.00,'2025-03-18');
SET @cid=LAST_INSERT_ID();
INSERT INTO ly_fc_event(contract_id,subproject,type,planned_date,actual_date) VALUES (@cid,'','SIGN','2025-03-18',NULL),(@cid,'','ARRIVAL','2026-08-20',NULL),(@cid,'','ACCEPTANCE','2026-11-15',NULL);
INSERT INTO ly_fc_node(contract_id,subproject,direction,category,seq,base_amount,ratio,fixed_amount,event_type,invoice_planned_date,invoice_actual_date,term_months,term_days,warranty_months,due_rule_date,due_override_date,purchase_id) VALUES
(@cid,'','RECEIVE','ARRIVAL',1,1362000.00,45.00000000,612900.00,'ARRIVAL','2026-08-20',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'','RECEIVE','ACCEPTANCE',2,1362000.00,50.00000000,681000.00,'ACCEPTANCE','2026-11-15',NULL,2,NULL,NULL,NULL,NULL,NULL),
(@cid,'','RECEIVE','WARRANTY',3,1362000.00,5.00000000,68100.00,'ACCEPTANCE','2026-11-15',NULL,NULL,NULL,24,NULL,NULL,NULL);
