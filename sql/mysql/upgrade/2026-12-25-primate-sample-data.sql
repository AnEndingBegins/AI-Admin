-- 虚构演示数据。先执行 2026-12-24-primate-demo.sql 建表。
-- 默认写入 tenant_id=173（与本项目 MCP 默认租户一致）；部署到其他租户时请先修改此值。
-- 记录均使用 DEMO 标识，脚本可重复执行，不会重复插入这些演示记录。
SET @demo_tenant_id = 173;
SET @demo_biz_code = 'primate';

-- 栏舍
INSERT IGNORE INTO primate_cage
    (biz_code, tenant_id, building, room, cage_no, occupancy_status, isolation_start, isolation_end)
VALUES
    (@demo_biz_code, @demo_tenant_id, '演示楼', '一层', 'DEMO-C01', 'OCCUPIED', NULL, NULL),
    (@demo_biz_code, @demo_tenant_id, '演示楼', '一层', 'DEMO-C02', 'OCCUPIED', NULL, NULL),
    (@demo_biz_code, @demo_tenant_id, '演示楼', '一层', 'DEMO-C03', 'OCCUPIED', NULL, NULL),
    (@demo_biz_code, @demo_tenant_id, '演示楼', '一层', 'DEMO-C04', 'OCCUPIED', NULL, NULL),
    (@demo_biz_code, @demo_tenant_id, '演示楼', '二层', 'DEMO-C05', 'OCCUPIED', NULL, NULL),
    (@demo_biz_code, @demo_tenant_id, '演示楼', '二层', 'DEMO-C06', 'OCCUPIED', NULL, NULL),
    (@demo_biz_code, @demo_tenant_id, '演示楼', '二层', 'DEMO-C07', 'EMPTY', CURDATE() - INTERVAL 3 DAY, CURDATE() + INTERVAL 4 DAY);

-- 虚构寄养客户与协议，联系电话使用不可拨打的示例号码。
INSERT INTO primate_customer (biz_code, tenant_id, name, phone, user_id)
SELECT @demo_biz_code, @demo_tenant_id, '演示客户甲', '000-0000-0001', NULL
WHERE NOT EXISTS (
    SELECT 1 FROM primate_customer
    WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND name = '演示客户甲'
);
INSERT INTO primate_customer (biz_code, tenant_id, name, phone, user_id)
SELECT @demo_biz_code, @demo_tenant_id, '演示客户乙', '000-0000-0002', NULL
WHERE NOT EXISTS (
    SELECT 1 FROM primate_customer
    WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND name = '演示客户乙'
);

INSERT IGNORE INTO primate_foster_agreement
    (biz_code, tenant_id, customer_id, agreement_no, start_date, end_date, fee, status)
SELECT @demo_biz_code, @demo_tenant_id, c.id, 'DEMO-AGR-001', CURDATE() - INTERVAL 60 DAY,
       CURDATE() + INTERVAL 180 DAY, 12000.00, 'ACTIVE'
FROM primate_customer c
WHERE c.biz_code = @demo_biz_code AND c.tenant_id = @demo_tenant_id AND c.name = '演示客户甲'
ORDER BY c.id LIMIT 1;
INSERT IGNORE INTO primate_foster_agreement
    (biz_code, tenant_id, customer_id, agreement_no, start_date, end_date, fee, status)
SELECT @demo_biz_code, @demo_tenant_id, c.id, 'DEMO-AGR-002', CURDATE() - INTERVAL 25 DAY,
       CURDATE() + INTERVAL 120 DAY, 8500.00, 'ACTIVE'
FROM primate_customer c
WHERE c.biz_code = @demo_biz_code AND c.tenant_id = @demo_tenant_id AND c.name = '演示客户乙'
ORDER BY c.id LIMIT 1;

-- 猴只档案：均为虚构记录，耳标和芯片号带 DEMO 前缀。
INSERT IGNORE INTO primate_animal
    (biz_code, tenant_id, ear_tag, chip_no, species, sex, birth_date, source, status, owner_type,
     owner_customer_id, foster_agreement_id, cage_id, sire_id, dam_id, assigned_user_id)
VALUES
    (@demo_biz_code, @demo_tenant_id, 'DEMO-AN-001', 'DEMO-CHIP-001', '恒河猴', 'MALE', '2020-04-12', 'BREED', 'ACTIVE', 'OWNED', NULL, NULL,
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'DEMO-C01' LIMIT 1), NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'DEMO-AN-002', 'DEMO-CHIP-002', '恒河猴', 'FEMALE', '2020-08-03', 'BREED', 'ACTIVE', 'OWNED', NULL, NULL,
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'DEMO-C02' LIMIT 1), NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'DEMO-AN-003', 'DEMO-CHIP-003', '食蟹猴', 'MALE', '2019-11-22', 'PURCHASE', 'ACTIVE', 'OWNED', NULL, NULL,
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'DEMO-C03' LIMIT 1), NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'DEMO-AN-004', 'DEMO-CHIP-004', '食蟹猴', 'FEMALE', '2021-02-16', 'BREED', 'ASSIGNED', 'OWNED', NULL, NULL,
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'DEMO-C04' LIMIT 1), NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'DEMO-AN-005', 'DEMO-CHIP-005', '恒河猴', 'FEMALE', '2024-05-08', 'BREED', 'ACTIVE', 'OWNED', NULL, NULL,
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'DEMO-C05' LIMIT 1), NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'DEMO-AN-006', 'DEMO-CHIP-006', '食蟹猴', 'MALE', '2018-09-30', 'PURCHASE', 'SOLD', 'OWNED', NULL, NULL, NULL, NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'DEMO-AN-007', 'DEMO-CHIP-007', '恒河猴', 'FEMALE', '2021-06-19', 'FOSTER', 'ACTIVE', 'FOSTER',
     (SELECT id FROM primate_customer WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND name = '演示客户甲' ORDER BY id LIMIT 1),
     (SELECT id FROM primate_foster_agreement WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND agreement_no = 'DEMO-AGR-001' LIMIT 1),
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'DEMO-C05' LIMIT 1), NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'DEMO-AN-008', 'DEMO-CHIP-008', '食蟹猴', 'FEMALE', '2022-01-14', 'PURCHASE', 'QUARANTINE', 'OWNED', NULL, NULL,
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'DEMO-C06' LIMIT 1), NULL, NULL, 1);

UPDATE primate_animal infant
JOIN primate_animal sire ON sire.biz_code = @demo_biz_code AND sire.tenant_id = @demo_tenant_id AND sire.ear_tag = 'DEMO-AN-001'
JOIN primate_animal dam ON dam.biz_code = @demo_biz_code AND dam.tenant_id = @demo_tenant_id AND dam.ear_tag = 'DEMO-AN-002'
SET infant.sire_id = sire.id, infant.dam_id = dam.id
WHERE infant.biz_code = @demo_biz_code AND infant.tenant_id = @demo_tenant_id AND infant.ear_tag = 'DEMO-AN-005';

-- 寄养台账。
INSERT INTO primate_foster_fee_ledger
    (biz_code, tenant_id, agreement_id, customer_id, entry_type, amount, entry_date, remark, created_by)
SELECT @demo_biz_code, @demo_tenant_id, a.id, a.customer_id, 'CHARGE', 12000.00,
       a.start_date, '[演示数据] 协议期初费用', 1
FROM primate_foster_agreement a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.agreement_no = 'DEMO-AGR-001'
  AND NOT EXISTS (SELECT 1 FROM primate_foster_fee_ledger f WHERE f.tenant_id = @demo_tenant_id AND f.agreement_id = a.id AND f.remark = '[演示数据] 协议期初费用');
INSERT INTO primate_foster_fee_ledger
    (biz_code, tenant_id, agreement_id, customer_id, entry_type, amount, entry_date, remark, created_by)
SELECT @demo_biz_code, @demo_tenant_id, a.id, a.customer_id, 'PAYMENT', 6000.00,
       CURDATE() - INTERVAL 10 DAY, '[演示数据] 阶段性收款', 1
FROM primate_foster_agreement a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.agreement_no = 'DEMO-AGR-001'
  AND NOT EXISTS (SELECT 1 FROM primate_foster_fee_ledger f WHERE f.tenant_id = @demo_tenant_id AND f.agreement_id = a.id AND f.remark = '[演示数据] 阶段性收款');

-- 繁育、健康、疫苗和休药记录。
INSERT INTO primate_breed_record
    (biz_code, tenant_id, animal_id, infant_id, sire_id, dam_id, event_type, event_date,
     inbreeding_checked, inbreeding_result, approval_status, remark)
SELECT @demo_biz_code, @demo_tenant_id, dam.id, infant.id, sire.id, dam.id, 'INFANT',
       CURDATE() - INTERVAL 45 DAY, b'1', 'PASSED_TWO_GENERATION_CHECK', 'APPROVED', '[演示数据] 幼仔出生登记'
FROM primate_animal infant
JOIN primate_animal sire ON sire.ear_tag = 'DEMO-AN-001' AND sire.tenant_id = @demo_tenant_id
JOIN primate_animal dam ON dam.ear_tag = 'DEMO-AN-002' AND dam.tenant_id = @demo_tenant_id
WHERE infant.biz_code = @demo_biz_code AND infant.tenant_id = @demo_tenant_id AND infant.ear_tag = 'DEMO-AN-005'
  AND NOT EXISTS (SELECT 1 FROM primate_breed_record b WHERE b.tenant_id = @demo_tenant_id AND b.infant_id = infant.id AND b.event_type = 'INFANT');
INSERT INTO primate_approval (biz_code, tenant_id, object_type, object_id, status, applicant_id, reviewer_id, review_note, created_at, reviewed_at)
SELECT @demo_biz_code, @demo_tenant_id, 'BREED', b.id, b.approval_status, 1, 1,
       '[演示数据] 繁育样例审批通过', NOW() - INTERVAL 45 DAY, NOW() - INTERVAL 44 DAY
FROM primate_breed_record b
WHERE b.biz_code = @demo_biz_code AND b.tenant_id = @demo_tenant_id AND b.remark = '[演示数据] 幼仔出生登记'
  AND NOT EXISTS (SELECT 1 FROM primate_approval p WHERE p.tenant_id = @demo_tenant_id AND p.object_type = 'BREED' AND p.object_id = b.id);

INSERT INTO primate_health_record (biz_code, tenant_id, animal_id, record_type, record_time, diagnosis)
SELECT @demo_biz_code, @demo_tenant_id, a.id, 'PATROL', NOW() - INTERVAL 2 DAY, '[演示数据] 日常巡栏，采食和活动正常'
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'DEMO-AN-001'
  AND NOT EXISTS (SELECT 1 FROM primate_health_record h WHERE h.tenant_id = @demo_tenant_id AND h.animal_id = a.id AND h.diagnosis = '[演示数据] 日常巡栏，采食和活动正常');
INSERT INTO primate_health_record (biz_code, tenant_id, animal_id, record_type, record_time, diagnosis)
SELECT @demo_biz_code, @demo_tenant_id, a.id, 'VACCINE', NOW() - INTERVAL 12 DAY, '[演示数据] 常规疫苗接种，观察无异常'
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'DEMO-AN-002'
  AND NOT EXISTS (SELECT 1 FROM primate_health_record h WHERE h.tenant_id = @demo_tenant_id AND h.animal_id = a.id AND h.diagnosis = '[演示数据] 常规疫苗接种，观察无异常');
INSERT INTO primate_health_record (biz_code, tenant_id, animal_id, record_type, record_time, diagnosis)
SELECT @demo_biz_code, @demo_tenant_id, a.id, 'DIAGNOSIS', NOW() - INTERVAL 1 DAY, '[演示数据] 隔离观察记录，建议复查'
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'DEMO-AN-008'
  AND NOT EXISTS (SELECT 1 FROM primate_health_record h WHERE h.tenant_id = @demo_tenant_id AND h.animal_id = a.id AND h.diagnosis = '[演示数据] 隔离观察记录，建议复查');

INSERT INTO primate_vaccine_plan (biz_code, tenant_id, animal_id, vaccine_name, planned_date, status, created_by)
SELECT @demo_biz_code, @demo_tenant_id, a.id, '演示用常规疫苗', CURDATE() + INTERVAL 7 DAY, 'PLANNED', 1
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'DEMO-AN-003'
  AND NOT EXISTS (SELECT 1 FROM primate_vaccine_plan v WHERE v.tenant_id = @demo_tenant_id AND v.animal_id = a.id AND v.vaccine_name = '演示用常规疫苗');
INSERT INTO primate_drug_rest (biz_code, tenant_id, animal_id, drug_name, administered_at, rest_days, rest_until, status)
SELECT @demo_biz_code, @demo_tenant_id, a.id, '演示用药品', NOW() - INTERVAL 2 DAY, 7, CURDATE() + INTERVAL 5 DAY, 'ACTIVE'
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'DEMO-AN-008'
  AND NOT EXISTS (SELECT 1 FROM primate_drug_rest d WHERE d.tenant_id = @demo_tenant_id AND d.animal_id = a.id AND d.drug_name = '演示用药品');

-- 实验分配：一条已回收、一条进行中。
INSERT INTO primate_experiment_assignment (biz_code, tenant_id, animal_id, project_code, assigned_at, recovered_at, recovery_note, created_by)
SELECT @demo_biz_code, @demo_tenant_id, a.id, 'DEMO-PRJ-001', NOW() - INTERVAL 60 DAY,
       NOW() - INTERVAL 35 DAY, '[演示数据] 项目阶段完成，动物已回收', 1
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'DEMO-AN-003'
  AND NOT EXISTS (SELECT 1 FROM primate_experiment_assignment x WHERE x.tenant_id = @demo_tenant_id AND x.animal_id = a.id AND x.project_code = 'DEMO-PRJ-001');
INSERT INTO primate_experiment_assignment (biz_code, tenant_id, animal_id, project_code, assigned_at, created_by)
SELECT @demo_biz_code, @demo_tenant_id, a.id, 'DEMO-PRJ-002', NOW() - INTERVAL 8 DAY, 1
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'DEMO-AN-004'
  AND NOT EXISTS (SELECT 1 FROM primate_experiment_assignment x WHERE x.tenant_id = @demo_tenant_id AND x.animal_id = a.id AND x.project_code = 'DEMO-PRJ-002');

-- 销售/实验出库：一条已完成销售、一条已完成实验转出、一条待审批。
INSERT IGNORE INTO primate_shipment
    (biz_code, tenant_id, shipment_no, animal_id, shipment_type, requested_by, approval_status, approved_by, approved_at, shipped_at, created_at)
SELECT @demo_biz_code, @demo_tenant_id, 'DEMO-SHIP-SALE-001', a.id, 'SALE', 1, 'APPROVED', 1,
       NOW() - INTERVAL 21 DAY, NOW() - INTERVAL 20 DAY, NOW() - INTERVAL 23 DAY
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'DEMO-AN-006';
INSERT IGNORE INTO primate_shipment
    (biz_code, tenant_id, shipment_no, animal_id, shipment_type, requested_by, approval_status, approved_by, approved_at, shipped_at, created_at)
SELECT @demo_biz_code, @demo_tenant_id, 'DEMO-SHIP-EXP-001', a.id, 'EXPERIMENT', 1, 'APPROVED', 1,
       NOW() - INTERVAL 58 DAY, NOW() - INTERVAL 57 DAY, NOW() - INTERVAL 61 DAY
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'DEMO-AN-003';
INSERT IGNORE INTO primate_shipment
    (biz_code, tenant_id, shipment_no, animal_id, shipment_type, requested_by, approval_status, created_at)
SELECT @demo_biz_code, @demo_tenant_id, 'DEMO-SHIP-PENDING-001', a.id, 'SALE', 1, 'PENDING', NOW() - INTERVAL 1 DAY
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'DEMO-AN-001';

INSERT INTO primate_approval (biz_code, tenant_id, object_type, object_id, status, applicant_id, reviewer_id, review_note, created_at, reviewed_at)
SELECT @demo_biz_code, @demo_tenant_id, 'SHIPMENT', s.id, s.approval_status, s.requested_by, s.approved_by,
       '[演示数据] 样例审批记录', s.created_at, s.approved_at
FROM primate_shipment s
WHERE s.biz_code = @demo_biz_code AND s.tenant_id = @demo_tenant_id AND s.shipment_no IN
      ('DEMO-SHIP-SALE-001', 'DEMO-SHIP-EXP-001', 'DEMO-SHIP-PENDING-001')
  AND NOT EXISTS (SELECT 1 FROM primate_approval p WHERE p.tenant_id = @demo_tenant_id AND p.object_type = 'SHIPMENT' AND p.object_id = s.id);

-- 药品耗材库存和流水。
INSERT IGNORE INTO primate_inventory_item (biz_code, tenant_id, item_code, item_name, category, unit, quantity)
VALUES
    (@demo_biz_code, @demo_tenant_id, 'DEMO-MED-001', '演示用常规疫苗', 'DRUG', '支', 24.000),
    (@demo_biz_code, @demo_tenant_id, 'DEMO-MED-002', '演示用药品', 'DRUG', '盒', 12.000),
    (@demo_biz_code, @demo_tenant_id, 'DEMO-SUP-001', '一次性采样耗材', 'CONSUMABLE', '包', 50.000);
INSERT INTO primate_inventory_txn (biz_code, tenant_id, item_id, txn_type, quantity, reference_no, operator_id, created_at)
SELECT @demo_biz_code, @demo_tenant_id, i.id, 'IN', 30.000, 'DEMO-TXN-IN-001', 1, NOW() - INTERVAL 30 DAY
FROM primate_inventory_item i
WHERE i.biz_code = @demo_biz_code AND i.tenant_id = @demo_tenant_id AND i.item_code = 'DEMO-MED-001'
  AND NOT EXISTS (SELECT 1 FROM primate_inventory_txn t WHERE t.tenant_id = @demo_tenant_id AND t.reference_no = 'DEMO-TXN-IN-001');
INSERT INTO primate_inventory_txn (biz_code, tenant_id, item_id, txn_type, quantity, reference_no, operator_id, created_at)
SELECT @demo_biz_code, @demo_tenant_id, i.id, 'OUT', 6.000, 'DEMO-TXN-OUT-001', 1, NOW() - INTERVAL 5 DAY
FROM primate_inventory_item i
WHERE i.biz_code = @demo_biz_code AND i.tenant_id = @demo_tenant_id AND i.item_code = 'DEMO-SUP-001'
  AND NOT EXISTS (SELECT 1 FROM primate_inventory_txn t WHERE t.tenant_id = @demo_tenant_id AND t.reference_no = 'DEMO-TXN-OUT-001');

-- 审计和转笼历史。
INSERT INTO primate_cage_move_record (biz_code, tenant_id, animal_id, from_cage_id, to_cage_id, move_time, reason, operator_id)
SELECT @demo_biz_code, @demo_tenant_id, a.id, c1.id, c2.id, NOW() - INTERVAL 50 DAY, '[演示数据] 适应期结束后转入常规栏位', 1
FROM primate_animal a
JOIN primate_cage c1 ON c1.biz_code = @demo_biz_code AND c1.tenant_id = @demo_tenant_id AND c1.cage_no = 'DEMO-C01'
JOIN primate_cage c2 ON c2.biz_code = @demo_biz_code AND c2.tenant_id = @demo_tenant_id AND c2.cage_no = 'DEMO-C02'
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'DEMO-AN-002'
  AND NOT EXISTS (SELECT 1 FROM primate_cage_move_record m WHERE m.tenant_id = @demo_tenant_id AND m.animal_id = a.id AND m.reason = '[演示数据] 适应期结束后转入常规栏位');
INSERT INTO primate_audit_log (biz_code, tenant_id, animal_id, user_id, action, detail, created_at)
SELECT @demo_biz_code, @demo_tenant_id, a.id, 1, 'DEMO_INITIALIZED', '[演示数据] 虚构演示档案初始化', NOW() - INTERVAL 60 DAY
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'DEMO-AN-001'
  AND NOT EXISTS (SELECT 1 FROM primate_audit_log l WHERE l.tenant_id = @demo_tenant_id AND l.animal_id = a.id AND l.action = 'DEMO_INITIALIZED');

-- 每次重复执行后，笼位状态按当前演示档案归整。
UPDATE primate_cage c
SET c.occupancy_status = CASE
    WHEN c.cage_no IN ('DEMO-C01', 'DEMO-C02', 'DEMO-C03', 'DEMO-C04', 'DEMO-C05') THEN 'OCCUPIED'
    WHEN c.cage_no = 'DEMO-C07' THEN 'EMPTY'
    ELSE c.occupancy_status
END
WHERE c.biz_code = @demo_biz_code AND c.tenant_id = @demo_tenant_id AND c.cage_no LIKE 'DEMO-C%';
