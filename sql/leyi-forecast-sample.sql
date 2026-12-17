-- 合同收付款预测演示数据（可重复执行：先删同 code 的演示合同，级联清理事件/节点/实绩/采购）。
-- 依赖 ly_fc_* 表已创建（执行 sql/leyi-forecast.sql）。

DELETE FROM ly_fc_contract WHERE code IN ('DEMO-C-001', 'DEMO-C-002');

-- ============ 合同 1：预付10 / 到货60 / 验收25 / 质保5（正常流程 + 供应商付款） ============
INSERT INTO ly_fc_contract(code, name, amount_tax, sign_date)
VALUES ('DEMO-C-001', '演示合同-智慧监测设备（预付10/到货60/验收25/质保5）', 2089596.00, '2026-09-25');
SET @c1 = LAST_INSERT_ID();

INSERT INTO ly_fc_event(contract_id, subproject, type, planned_date, actual_date) VALUES
 (@c1, '', 'SIGN',       '2026-09-25', NULL),
 (@c1, '', 'ARRIVAL',    '2026-11-15', '2026-11-16'),
 (@c1, '', 'ACCEPTANCE', '2027-01-15', NULL);

INSERT INTO ly_fc_purchase(sales_contract_id, contract_no, supplier, amount_tax, sign_date)
VALUES (@c1, 'DEMO-P-001', '源信汇-乐易', 500000.00, '2026-09-28');
SET @p1 = LAST_INSERT_ID();

INSERT INTO ly_fc_node(contract_id, subproject, direction, category, seq, base_amount, ratio, fixed_amount,
  event_type, invoice_planned_date, invoice_actual_date, term_months, term_days, warranty_months,
  due_rule_date, due_override_date, purchase_id) VALUES
 (@c1, '', 'RECEIVE', 'ADVANCE',    1, 2089596.00, 10.00000000, NULL, 'SIGN',       '2026-09-30', NULL, 0,    NULL, NULL, '2026-09-30', NULL, NULL),
 (@c1, '', 'RECEIVE', 'ARRIVAL',    2, 2089596.00, 60.00000000, NULL, 'ARRIVAL',    '2026-11-20', NULL, 2,    NULL, NULL, '2027-01-20', NULL, NULL),
 (@c1, '', 'RECEIVE', 'ACCEPTANCE', 3, 2089596.00, 25.00000000, NULL, 'ACCEPTANCE', '2027-01-20', NULL, 2,    NULL, NULL, '2027-03-20', NULL, NULL),
 (@c1, '', 'RECEIVE', 'WARRANTY',   4, 2089596.00,  5.00000000, NULL, 'ACCEPTANCE', '2027-01-20', NULL, NULL, NULL, 24,   '2029-01-15', NULL, NULL),
 (@c1, '', 'PAY',     'ADVANCE',    1,  500000.00, 30.00000000, NULL, 'SIGN',       '2026-09-30', NULL, 0,    NULL, NULL, '2026-09-30', NULL, @p1),
 (@c1, '', 'PAY',     'ARRIVAL',    2,  500000.00, 70.00000000, NULL, 'ARRIVAL',    '2026-11-20', NULL, 2,    NULL, NULL, '2027-01-20', NULL, @p1);

-- 客户预付款已全额收讫（结清）；供应商预付款已支付
INSERT INTO ly_fc_actual(node_id, kind, happened, amount)
SELECT id, 'RECEIPT', '2026-10-08', 208959.60 FROM ly_fc_node WHERE contract_id = @c1 AND direction = 'RECEIVE' AND category = 'ADVANCE';
INSERT INTO ly_fc_actual(node_id, kind, happened, amount)
SELECT id, 'PAYMENT', '2026-10-05', 150000.00 FROM ly_fc_node WHERE contract_id = @c1 AND direction = 'PAY' AND category = 'ADVANCE';

-- ============ 合同 2：验收95 / 质保5（含部分收款、质保已部分逾期） ============
INSERT INTO ly_fc_contract(code, name, amount_tax, sign_date)
VALUES ('DEMO-C-002', '演示合同-主轴密封试验台（验收95/质保5，含部分逾期）', 1939999.82, '2024-08-10');
SET @c2 = LAST_INSERT_ID();

INSERT INTO ly_fc_event(contract_id, subproject, type, planned_date, actual_date) VALUES
 (@c2, '', 'SIGN',       '2024-08-10', NULL),
 (@c2, '', 'ARRIVAL',    '2024-08-25', '2024-08-26'),
 (@c2, '', 'ACCEPTANCE', '2024-09-20', '2024-09-20');

INSERT INTO ly_fc_node(contract_id, subproject, direction, category, seq, base_amount, ratio, fixed_amount,
  event_type, invoice_planned_date, invoice_actual_date, term_months, term_days, warranty_months,
  due_rule_date, due_override_date, purchase_id) VALUES
 (@c2, '', 'RECEIVE', 'ACCEPTANCE', 1, 1939999.82, 95.00000000, NULL, 'ACCEPTANCE', '2024-09-20', NULL, 2, NULL, NULL, '2024-11-20', NULL, NULL),
 (@c2, '', 'RECEIVE', 'WARRANTY',   2, 1939999.82,  5.00000000, NULL, 'ACCEPTANCE', '2024-09-20', NULL, NULL, NULL, 24, '2026-09-20', NULL, NULL);

-- 验收款部分收款（剩 342,999.83）；质保金部分收款（剩 56,999.99，已逾期）
INSERT INTO ly_fc_actual(node_id, kind, happened, amount)
SELECT id, 'RECEIPT', '2025-03-01', 1500000.00 FROM ly_fc_node WHERE contract_id = @c2 AND category = 'ACCEPTANCE';
INSERT INTO ly_fc_actual(node_id, kind, happened, amount)
SELECT id, 'RECEIPT', '2026-11-01', 40000.00 FROM ly_fc_node WHERE contract_id = @c2 AND category = 'WARRANTY';
