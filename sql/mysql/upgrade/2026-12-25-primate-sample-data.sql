-- 虚构的保育运营样例，使用默认租户 1；需先执行同目录灵长类建表脚本。
-- 如已导入旧版本，只更新可识别的旧样例标识，保留原记录主键与业务关联。
SET @demo_tenant_id = 1;
SET @demo_biz_code = 'primate';
START TRANSACTION;

UPDATE primate_animal
SET ear_tag = CASE ear_tag
    WHEN 'DEMO-AN-001' THEN 'RH-20-0041'
    WHEN 'DEMO-AN-002' THEN 'RH-20-0068'
    WHEN 'DEMO-AN-003' THEN 'CY-19-0035'
    WHEN 'DEMO-AN-004' THEN 'CY-21-0072'
    WHEN 'DEMO-AN-005' THEN 'RH-26-0105'
    WHEN 'DEMO-AN-006' THEN 'CY-18-0026'
    WHEN 'DEMO-AN-007' THEN 'RH-21-0083'
    WHEN 'DEMO-AN-008' THEN 'CY-22-0039'
    ELSE ear_tag END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND ear_tag IN ('DEMO-AN-001', 'DEMO-AN-002', 'DEMO-AN-003', 'DEMO-AN-004', 'DEMO-AN-005', 'DEMO-AN-006', 'DEMO-AN-007', 'DEMO-AN-008');

UPDATE primate_animal
SET chip_no = CASE chip_no
    WHEN 'DEMO-CHIP-001' THEN '981700420000001'
    WHEN 'DEMO-CHIP-002' THEN '981700420000002'
    WHEN 'DEMO-CHIP-003' THEN '981700420000003'
    WHEN 'DEMO-CHIP-004' THEN '981700420000004'
    WHEN 'DEMO-CHIP-005' THEN '981700420000005'
    WHEN 'DEMO-CHIP-006' THEN '981700420000006'
    WHEN 'DEMO-CHIP-007' THEN '981700420000007'
    WHEN 'DEMO-CHIP-008' THEN '981700420000008'
    ELSE chip_no END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND chip_no IN ('DEMO-CHIP-001', 'DEMO-CHIP-002', 'DEMO-CHIP-003', 'DEMO-CHIP-004', 'DEMO-CHIP-005', 'DEMO-CHIP-006', 'DEMO-CHIP-007', 'DEMO-CHIP-008') AND ear_tag IN ('RH-20-0041', 'RH-20-0068', 'CY-19-0035', 'CY-21-0072', 'RH-26-0105', 'CY-18-0026', 'RH-21-0083', 'CY-22-0039');

UPDATE primate_cage
SET cage_no = CASE cage_no
    WHEN 'DEMO-C01' THEN 'A1-101'
    WHEN 'DEMO-C02' THEN 'A1-102'
    WHEN 'DEMO-C03' THEN 'A1-103'
    WHEN 'DEMO-C04' THEN 'A1-104'
    WHEN 'DEMO-C05' THEN 'B2-201'
    WHEN 'DEMO-C06' THEN 'B2-202'
    WHEN 'DEMO-C07' THEN 'B2-203'
    ELSE cage_no END,
    room=IF(room='一层','日常饲养区','隔离观察区'), building='青岚保育楼'
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND building='演示楼' AND room IN ('一层','二层')
  AND cage_no IN ('DEMO-C01', 'DEMO-C02', 'DEMO-C03', 'DEMO-C04', 'DEMO-C05', 'DEMO-C06', 'DEMO-C07');

UPDATE primate_customer
SET name = CASE name
    WHEN '演示客户甲' THEN '青岚动物健康服务中心'
    WHEN '演示客户乙' THEN '云汀生态观察中心'
    ELSE name END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND name IN ('演示客户甲', '演示客户乙') AND user_id IS NULL AND phone IN ('000-0000-0001','000-0000-0002');

UPDATE primate_foster_agreement
SET agreement_no = CASE agreement_no
    WHEN 'DEMO-AGR-001' THEN 'TY-QS-26001'
    WHEN 'DEMO-AGR-002' THEN 'TY-QS-26002'
    ELSE agreement_no END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND agreement_no IN ('DEMO-AGR-001', 'DEMO-AGR-002');

UPDATE primate_experiment_assignment
SET project_code = CASE project_code
    WHEN 'DEMO-PRJ-001' THEN 'XM-BH-26001'
    WHEN 'DEMO-PRJ-002' THEN 'XM-BH-26002'
    ELSE project_code END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND project_code IN ('DEMO-PRJ-001', 'DEMO-PRJ-002');

UPDATE primate_shipment
SET shipment_no = CASE shipment_no
    WHEN 'DEMO-SHIP-SALE-001' THEN 'CK-ZY-26001'
    WHEN 'DEMO-SHIP-EXP-001' THEN 'CK-XM-26002'
    WHEN 'DEMO-SHIP-PENDING-001' THEN 'CK-ZY-26003'
    ELSE shipment_no END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND shipment_no IN ('DEMO-SHIP-SALE-001', 'DEMO-SHIP-EXP-001', 'DEMO-SHIP-PENDING-001');

UPDATE primate_inventory_item
SET item_code = CASE item_code
    WHEN 'DEMO-MED-001' THEN 'WL-HL-101'
    WHEN 'DEMO-MED-002' THEN 'WL-HL-102'
    WHEN 'DEMO-SUP-001' THEN 'WL-HC-203'
    ELSE item_code END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND item_code IN ('DEMO-MED-001', 'DEMO-MED-002', 'DEMO-SUP-001');

UPDATE primate_inventory_txn
SET reference_no = CASE reference_no
    WHEN 'DEMO-TXN-IN-001' THEN 'RK-WL-26031'
    WHEN 'DEMO-TXN-OUT-001' THEN 'CK-WL-26051'
    ELSE reference_no END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND reference_no IN ('DEMO-TXN-IN-001', 'DEMO-TXN-OUT-001');

UPDATE primate_inventory_item
SET item_name = CASE item_name
    WHEN '演示用常规疫苗' THEN '常规免疫物资'
    WHEN '演示用药品' THEN '兽医处置用品'
    WHEN '一次性采样耗材' THEN '独立包装采样耗材'
    ELSE item_name END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND item_name IN ('演示用常规疫苗', '演示用药品', '一次性采样耗材') AND item_code IN ('WL-HL-101','WL-HL-102','WL-HC-203');

UPDATE primate_vaccine_plan
SET vaccine_name = CASE vaccine_name
    WHEN '演示用常规疫苗' THEN '常规免疫物资'
    ELSE vaccine_name END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND vaccine_name IN ('演示用常规疫苗') AND animal_id IN (SELECT id FROM primate_animal WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND ear_tag IN ('CY-19-0035'));

UPDATE primate_drug_rest
SET drug_name = CASE drug_name
    WHEN '演示用药品' THEN '兽医处置用品'
    ELSE drug_name END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND drug_name IN ('演示用药品') AND animal_id IN (SELECT id FROM primate_animal WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND ear_tag IN ('CY-22-0039'));

UPDATE primate_foster_fee_ledger
SET remark = CASE remark
    WHEN '[演示数据] 协议期初费用' THEN '寄养协议首期应收'
    WHEN '[演示数据] 阶段性收款' THEN '寄养服务首期到账'
    ELSE remark END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND remark IN ('[演示数据] 协议期初费用', '[演示数据] 阶段性收款') AND agreement_id IN (SELECT id FROM primate_foster_agreement WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND agreement_no='TY-QS-26001');

UPDATE primate_breed_record
SET remark = CASE remark
    WHEN '[演示数据] 幼仔出生登记' THEN '出生观察与谱系登记'
    ELSE remark END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND remark IN ('[演示数据] 幼仔出生登记') AND infant_id IN (SELECT id FROM primate_animal WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND ear_tag IN ('RH-26-0105'));

UPDATE primate_approval
SET review_note = CASE review_note
    WHEN '[演示数据] 繁育样例审批通过' THEN '谱系资料已复核，准予归档'
    WHEN '[演示数据] 样例审批记录' THEN '出库审批记录'
    ELSE review_note END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND review_note IN ('[演示数据] 繁育样例审批通过', '[演示数据] 样例审批记录');

UPDATE primate_health_record
SET diagnosis = CASE diagnosis
    WHEN '[演示数据] 巡栏记录，精神食欲正常' THEN '早班巡栏，精神与采食正常'
    WHEN '[演示数据] 日常巡栏，采食和活动正常' THEN '日常巡栏，采食和活动正常'
    WHEN '[演示数据] 常规疫苗接种，观察无异常' THEN '免疫档案补录，现场观察无异常'
    WHEN '[演示数据] 隔离观察记录，建议复查' THEN '隔离观察记录，安排复查'
    ELSE diagnosis END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND diagnosis IN ('[演示数据] 日常巡栏，采食和活动正常', '[演示数据] 巡栏记录，精神食欲正常', '[演示数据] 常规疫苗接种，观察无异常', '[演示数据] 隔离观察记录，建议复查') AND animal_id IN (SELECT id FROM primate_animal WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND ear_tag IN ('RH-20-0041', 'RH-20-0068', 'CY-19-0035', 'CY-21-0072', 'RH-26-0105', 'CY-18-0026', 'RH-21-0083', 'CY-22-0039'));

UPDATE primate_experiment_assignment
SET recovery_note = CASE recovery_note
    WHEN '[演示数据] 项目阶段完成，动物已回收' THEN '项目阶段结束，已核对动物交接记录'
    ELSE recovery_note END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND recovery_note IN ('[演示数据] 项目阶段完成，动物已回收') AND project_code='XM-BH-26001';

UPDATE primate_cage_move_record
SET reason = CASE reason
    WHEN '[演示数据] 适应期结束后转入常规栏位' THEN '适应期满，经复核转入常规栏位'
    ELSE reason END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND reason IN ('[演示数据] 适应期结束后转入常规栏位') AND animal_id IN (SELECT id FROM primate_animal WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND ear_tag IN ('RH-20-0068'));

UPDATE primate_audit_log
SET detail = CASE detail
    WHEN '[演示数据] 虚构演示档案初始化' THEN '迁入档案登记'
    ELSE detail END
WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND detail IN ('[演示数据] 虚构演示档案初始化') AND animal_id IN (SELECT id FROM primate_animal WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND ear_tag IN ('RH-20-0041'));

UPDATE primate_audit_log SET action='ARCHIVE_CREATED' WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND action='DEMO_INITIALIZED' AND detail='迁入档案登记' AND animal_id IN (SELECT id FROM primate_animal WHERE tenant_id=@demo_tenant_id AND biz_code=@demo_biz_code AND ear_tag IN ('RH-20-0041'));

-- 栏舍
INSERT IGNORE INTO primate_cage
    (biz_code, tenant_id, building, room, cage_no, occupancy_status, isolation_start, isolation_end)
VALUES
    (@demo_biz_code, @demo_tenant_id, '青岚保育楼', '日常饲养区', 'A1-101', 'OCCUPIED', NULL, NULL),
    (@demo_biz_code, @demo_tenant_id, '青岚保育楼', '日常饲养区', 'A1-102', 'OCCUPIED', NULL, NULL),
    (@demo_biz_code, @demo_tenant_id, '青岚保育楼', '日常饲养区', 'A1-103', 'OCCUPIED', NULL, NULL),
    (@demo_biz_code, @demo_tenant_id, '青岚保育楼', '日常饲养区', 'A1-104', 'OCCUPIED', NULL, NULL),
    (@demo_biz_code, @demo_tenant_id, '青岚保育楼', '隔离观察区', 'B2-201', 'OCCUPIED', NULL, NULL),
    (@demo_biz_code, @demo_tenant_id, '青岚保育楼', '隔离观察区', 'B2-202', 'OCCUPIED', NULL, NULL),
    (@demo_biz_code, @demo_tenant_id, '青岚保育楼', '隔离观察区', 'B2-203', 'EMPTY', CURDATE() - INTERVAL 3 DAY, CURDATE() + INTERVAL 4 DAY);

-- 虚构寄养客户与协议，联系电话使用不可拨打的示例号码。
INSERT INTO primate_customer (biz_code, tenant_id, name, phone, user_id)
SELECT @demo_biz_code, @demo_tenant_id, '青岚动物健康服务中心', '000-0000-0001', NULL
WHERE NOT EXISTS (
    SELECT 1 FROM primate_customer
    WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND name = '青岚动物健康服务中心'
);
INSERT INTO primate_customer (biz_code, tenant_id, name, phone, user_id)
SELECT @demo_biz_code, @demo_tenant_id, '云汀生态观察中心', '000-0000-0002', NULL
WHERE NOT EXISTS (
    SELECT 1 FROM primate_customer
    WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND name = '云汀生态观察中心'
);

INSERT IGNORE INTO primate_foster_agreement
    (biz_code, tenant_id, customer_id, agreement_no, start_date, end_date, fee, status)
SELECT @demo_biz_code, @demo_tenant_id, c.id, 'TY-QS-26001', CURDATE() - INTERVAL 60 DAY,
       CURDATE() + INTERVAL 180 DAY, 12000.00, 'ACTIVE'
FROM primate_customer c
WHERE c.biz_code = @demo_biz_code AND c.tenant_id = @demo_tenant_id AND c.name = '青岚动物健康服务中心'
ORDER BY c.id LIMIT 1;
INSERT IGNORE INTO primate_foster_agreement
    (biz_code, tenant_id, customer_id, agreement_no, start_date, end_date, fee, status)
SELECT @demo_biz_code, @demo_tenant_id, c.id, 'TY-QS-26002', CURDATE() - INTERVAL 25 DAY,
       CURDATE() + INTERVAL 120 DAY, 8500.00, 'ACTIVE'
FROM primate_customer c
WHERE c.biz_code = @demo_biz_code AND c.tenant_id = @demo_tenant_id AND c.name = '云汀生态观察中心'
ORDER BY c.id LIMIT 1;

-- 猴只档案：耳标与电子标识均为虚构编号。
INSERT IGNORE INTO primate_animal
    (biz_code, tenant_id, ear_tag, chip_no, species, sex, birth_date, source, status, owner_type,
     owner_customer_id, foster_agreement_id, cage_id, sire_id, dam_id, assigned_user_id)
VALUES
    (@demo_biz_code, @demo_tenant_id, 'RH-20-0041', '981700420000001', '恒河猴', 'MALE', '2020-04-12', 'BREED', 'ACTIVE', 'OWNED', NULL, NULL,
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'A1-101' LIMIT 1), NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'RH-20-0068', '981700420000002', '恒河猴', 'FEMALE', '2020-08-03', 'BREED', 'ACTIVE', 'OWNED', NULL, NULL,
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'A1-102' LIMIT 1), NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'CY-19-0035', '981700420000003', '食蟹猴', 'MALE', '2019-11-22', 'PURCHASE', 'ACTIVE', 'OWNED', NULL, NULL,
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'A1-103' LIMIT 1), NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'CY-21-0072', '981700420000004', '食蟹猴', 'FEMALE', '2021-02-16', 'BREED', 'ASSIGNED', 'OWNED', NULL, NULL,
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'A1-104' LIMIT 1), NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'RH-26-0105', '981700420000005', '恒河猴', 'FEMALE', CURDATE() - INTERVAL 45 DAY, 'BREED', 'ACTIVE', 'OWNED', NULL, NULL,
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'B2-201' LIMIT 1), NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'CY-18-0026', '981700420000006', '食蟹猴', 'MALE', '2018-09-30', 'PURCHASE', 'SOLD', 'OWNED', NULL, NULL, NULL, NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'RH-21-0083', '981700420000007', '恒河猴', 'FEMALE', '2021-06-19', 'FOSTER', 'ACTIVE', 'FOSTER',
     (SELECT id FROM primate_customer WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND name = '青岚动物健康服务中心' ORDER BY id LIMIT 1),
     (SELECT id FROM primate_foster_agreement WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND agreement_no = 'TY-QS-26001' LIMIT 1),
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'B2-201' LIMIT 1), NULL, NULL, 1),
    (@demo_biz_code, @demo_tenant_id, 'CY-22-0039', '981700420000008', '食蟹猴', 'FEMALE', '2022-01-14', 'PURCHASE', 'QUARANTINE', 'OWNED', NULL, NULL,
     (SELECT id FROM primate_cage WHERE biz_code = @demo_biz_code AND tenant_id = @demo_tenant_id AND cage_no = 'B2-202' LIMIT 1), NULL, NULL, 1);

UPDATE primate_animal infant
JOIN primate_animal sire ON sire.biz_code = @demo_biz_code AND sire.tenant_id = @demo_tenant_id AND sire.ear_tag = 'RH-20-0041'
JOIN primate_animal dam ON dam.biz_code = @demo_biz_code AND dam.tenant_id = @demo_tenant_id AND dam.ear_tag = 'RH-20-0068'
SET infant.sire_id = sire.id, infant.dam_id = dam.id
WHERE infant.biz_code = @demo_biz_code AND infant.tenant_id = @demo_tenant_id AND infant.ear_tag = 'RH-26-0105'
  AND infant.sire_id IS NULL AND infant.dam_id IS NULL;

-- 寄养台账。
INSERT INTO primate_foster_fee_ledger
    (biz_code, tenant_id, agreement_id, customer_id, entry_type, amount, entry_date, remark, created_by)
SELECT @demo_biz_code, @demo_tenant_id, a.id, a.customer_id, 'CHARGE', 12000.00,
       a.start_date, '寄养协议首期应收', 1
FROM primate_foster_agreement a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.agreement_no = 'TY-QS-26001'
  AND NOT EXISTS (SELECT 1 FROM primate_foster_fee_ledger f WHERE f.tenant_id = @demo_tenant_id AND f.agreement_id = a.id AND f.remark = '寄养协议首期应收');
INSERT INTO primate_foster_fee_ledger
    (biz_code, tenant_id, agreement_id, customer_id, entry_type, amount, entry_date, remark, created_by)
SELECT @demo_biz_code, @demo_tenant_id, a.id, a.customer_id, 'PAYMENT', 6000.00,
       CURDATE() - INTERVAL 10 DAY, '寄养服务首期到账', 1
FROM primate_foster_agreement a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.agreement_no = 'TY-QS-26001'
  AND NOT EXISTS (SELECT 1 FROM primate_foster_fee_ledger f WHERE f.tenant_id = @demo_tenant_id AND f.agreement_id = a.id AND f.remark = '寄养服务首期到账');

-- 繁育、健康、疫苗和休药记录。
INSERT INTO primate_breed_record
    (biz_code, tenant_id, animal_id, infant_id, sire_id, dam_id, event_type, event_date,
     inbreeding_checked, inbreeding_result, approval_status, remark)
SELECT @demo_biz_code, @demo_tenant_id, dam.id, infant.id, sire.id, dam.id, 'INFANT',
       CURDATE() - INTERVAL 45 DAY, b'1', 'PASSED_TWO_GENERATION_CHECK', 'APPROVED', '出生观察与谱系登记'
FROM primate_animal infant
JOIN primate_animal sire ON sire.biz_code = @demo_biz_code AND sire.ear_tag = 'RH-20-0041' AND sire.tenant_id = @demo_tenant_id
JOIN primate_animal dam ON dam.biz_code = @demo_biz_code AND dam.ear_tag = 'RH-20-0068' AND dam.tenant_id = @demo_tenant_id
WHERE infant.biz_code = @demo_biz_code AND infant.tenant_id = @demo_tenant_id AND infant.ear_tag = 'RH-26-0105'
  AND NOT EXISTS (SELECT 1 FROM primate_breed_record b WHERE b.tenant_id = @demo_tenant_id AND b.infant_id = infant.id AND b.event_type = 'INFANT');
INSERT INTO primate_approval (biz_code, tenant_id, object_type, object_id, status, applicant_id, reviewer_id, review_note, created_at, reviewed_at)
SELECT @demo_biz_code, @demo_tenant_id, 'BREED', b.id, b.approval_status, 1, 1,
       '谱系资料已复核，准予归档', NOW() - INTERVAL 45 DAY, NOW() - INTERVAL 44 DAY
FROM primate_breed_record b
WHERE b.biz_code = @demo_biz_code AND b.tenant_id = @demo_tenant_id AND b.remark = '出生观察与谱系登记'
  AND NOT EXISTS (SELECT 1 FROM primate_approval p WHERE p.tenant_id = @demo_tenant_id AND p.object_type = 'BREED' AND p.object_id = b.id);

INSERT INTO primate_health_record (biz_code, tenant_id, animal_id, record_type, record_time, diagnosis)
SELECT @demo_biz_code, @demo_tenant_id, a.id, 'PATROL', NOW() - INTERVAL 2 DAY, '日常巡栏，采食和活动正常'
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'RH-20-0041'
  AND NOT EXISTS (SELECT 1 FROM primate_health_record h WHERE h.tenant_id = @demo_tenant_id AND h.animal_id = a.id AND h.diagnosis = '日常巡栏，采食和活动正常');
INSERT INTO primate_health_record (biz_code, tenant_id, animal_id, record_type, record_time, diagnosis)
SELECT @demo_biz_code, @demo_tenant_id, a.id, 'VACCINE', NOW() - INTERVAL 12 DAY, '免疫档案补录，现场观察无异常'
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'RH-20-0068'
  AND NOT EXISTS (SELECT 1 FROM primate_health_record h WHERE h.tenant_id = @demo_tenant_id AND h.animal_id = a.id AND h.diagnosis = '免疫档案补录，现场观察无异常');
INSERT INTO primate_health_record (biz_code, tenant_id, animal_id, record_type, record_time, diagnosis)
SELECT @demo_biz_code, @demo_tenant_id, a.id, 'DIAGNOSIS', NOW() - INTERVAL 1 DAY, '隔离观察记录，安排复查'
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'CY-22-0039'
  AND NOT EXISTS (SELECT 1 FROM primate_health_record h WHERE h.tenant_id = @demo_tenant_id AND h.animal_id = a.id AND h.diagnosis = '隔离观察记录，安排复查');

INSERT INTO primate_vaccine_plan (biz_code, tenant_id, animal_id, vaccine_name, planned_date, status, created_by)
SELECT @demo_biz_code, @demo_tenant_id, a.id, '常规免疫物资', CURDATE() + INTERVAL 7 DAY, 'PLANNED', 1
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'CY-19-0035'
  AND NOT EXISTS (SELECT 1 FROM primate_vaccine_plan v WHERE v.tenant_id = @demo_tenant_id AND v.animal_id = a.id AND v.vaccine_name = '常规免疫物资');
INSERT INTO primate_drug_rest (biz_code, tenant_id, animal_id, drug_name, administered_at, rest_days, rest_until, status)
SELECT @demo_biz_code, @demo_tenant_id, a.id, '兽医处置用品', NOW() - INTERVAL 2 DAY, 7, CURDATE() + INTERVAL 5 DAY, 'ACTIVE'
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'CY-22-0039'
  AND NOT EXISTS (SELECT 1 FROM primate_drug_rest d WHERE d.tenant_id = @demo_tenant_id AND d.animal_id = a.id AND d.drug_name = '兽医处置用品');

-- 实验分配：一条已回收、一条进行中。
INSERT INTO primate_experiment_assignment (biz_code, tenant_id, animal_id, project_code, assigned_at, recovered_at, recovery_note, created_by)
SELECT @demo_biz_code, @demo_tenant_id, a.id, 'XM-BH-26001', NOW() - INTERVAL 60 DAY,
       NOW() - INTERVAL 35 DAY, '项目阶段结束，已核对动物交接记录', 1
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'CY-19-0035'
  AND NOT EXISTS (SELECT 1 FROM primate_experiment_assignment x WHERE x.tenant_id = @demo_tenant_id AND x.animal_id = a.id AND x.project_code = 'XM-BH-26001');
INSERT INTO primate_experiment_assignment (biz_code, tenant_id, animal_id, project_code, assigned_at, created_by)
SELECT @demo_biz_code, @demo_tenant_id, a.id, 'XM-BH-26002', NOW() - INTERVAL 8 DAY, 1
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'CY-21-0072'
  AND NOT EXISTS (SELECT 1 FROM primate_experiment_assignment x WHERE x.tenant_id = @demo_tenant_id AND x.animal_id = a.id AND x.project_code = 'XM-BH-26002');

-- 销售/实验出库：一条已完成销售、一条已完成实验转出、一条待审批。
INSERT IGNORE INTO primate_shipment
    (biz_code, tenant_id, shipment_no, animal_id, shipment_type, requested_by, approval_status, approved_by, approved_at, shipped_at, created_at)
SELECT @demo_biz_code, @demo_tenant_id, 'CK-ZY-26001', a.id, 'SALE', 1, 'APPROVED', 1,
       NOW() - INTERVAL 21 DAY, NOW() - INTERVAL 20 DAY, NOW() - INTERVAL 23 DAY
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'CY-18-0026';
INSERT IGNORE INTO primate_shipment
    (biz_code, tenant_id, shipment_no, animal_id, shipment_type, requested_by, approval_status, approved_by, approved_at, shipped_at, created_at)
SELECT @demo_biz_code, @demo_tenant_id, 'CK-XM-26002', a.id, 'EXPERIMENT', 1, 'APPROVED', 1,
       NOW() - INTERVAL 58 DAY, NOW() - INTERVAL 57 DAY, NOW() - INTERVAL 61 DAY
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'CY-19-0035';
INSERT IGNORE INTO primate_shipment
    (biz_code, tenant_id, shipment_no, animal_id, shipment_type, requested_by, approval_status, created_at)
SELECT @demo_biz_code, @demo_tenant_id, 'CK-ZY-26003', a.id, 'SALE', 1, 'PENDING', NOW() - INTERVAL 1 DAY
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'RH-20-0041';

INSERT INTO primate_approval (biz_code, tenant_id, object_type, object_id, status, applicant_id, reviewer_id, review_note, created_at, reviewed_at)
SELECT @demo_biz_code, @demo_tenant_id, 'SHIPMENT', s.id, s.approval_status, s.requested_by, s.approved_by,
       '出库审批记录', s.created_at, s.approved_at
FROM primate_shipment s
WHERE s.biz_code = @demo_biz_code AND s.tenant_id = @demo_tenant_id AND s.shipment_no IN
      ('CK-ZY-26001', 'CK-XM-26002', 'CK-ZY-26003')
  AND NOT EXISTS (SELECT 1 FROM primate_approval p WHERE p.tenant_id = @demo_tenant_id AND p.object_type = 'SHIPMENT' AND p.object_id = s.id);

-- 药品耗材库存和流水。
INSERT IGNORE INTO primate_inventory_item (biz_code, tenant_id, item_code, item_name, category, unit, quantity)
VALUES
    (@demo_biz_code, @demo_tenant_id, 'WL-HL-101', '常规免疫物资', 'DRUG', '支', 24.000),
    (@demo_biz_code, @demo_tenant_id, 'WL-HL-102', '兽医处置用品', 'DRUG', '盒', 12.000),
    (@demo_biz_code, @demo_tenant_id, 'WL-HC-203', '独立包装采样耗材', 'CONSUMABLE', '包', 50.000);
INSERT INTO primate_inventory_txn (biz_code, tenant_id, item_id, txn_type, quantity, reference_no, operator_id, created_at)
SELECT @demo_biz_code, @demo_tenant_id, i.id, 'IN', 30.000, 'RK-WL-26031', 1, NOW() - INTERVAL 30 DAY
FROM primate_inventory_item i
WHERE i.biz_code = @demo_biz_code AND i.tenant_id = @demo_tenant_id AND i.item_code = 'WL-HL-101'
  AND NOT EXISTS (SELECT 1 FROM primate_inventory_txn t WHERE t.tenant_id = @demo_tenant_id AND t.reference_no = 'RK-WL-26031');
INSERT INTO primate_inventory_txn (biz_code, tenant_id, item_id, txn_type, quantity, reference_no, operator_id, created_at)
SELECT @demo_biz_code, @demo_tenant_id, i.id, 'OUT', 6.000, 'CK-WL-26051', 1, NOW() - INTERVAL 5 DAY
FROM primate_inventory_item i
WHERE i.biz_code = @demo_biz_code AND i.tenant_id = @demo_tenant_id AND i.item_code = 'WL-HC-203'
  AND NOT EXISTS (SELECT 1 FROM primate_inventory_txn t WHERE t.tenant_id = @demo_tenant_id AND t.reference_no = 'CK-WL-26051');

-- 审计和转笼历史。
INSERT INTO primate_cage_move_record (biz_code, tenant_id, animal_id, from_cage_id, to_cage_id, move_time, reason, operator_id)
SELECT @demo_biz_code, @demo_tenant_id, a.id, c1.id, c2.id, NOW() - INTERVAL 50 DAY, '适应期满，经复核转入常规栏位', 1
FROM primate_animal a
JOIN primate_cage c1 ON c1.biz_code = @demo_biz_code AND c1.tenant_id = @demo_tenant_id AND c1.cage_no = 'A1-101'
JOIN primate_cage c2 ON c2.biz_code = @demo_biz_code AND c2.tenant_id = @demo_tenant_id AND c2.cage_no = 'A1-102'
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'RH-20-0068'
  AND NOT EXISTS (SELECT 1 FROM primate_cage_move_record m WHERE m.tenant_id = @demo_tenant_id AND m.animal_id = a.id AND m.reason = '适应期满，经复核转入常规栏位');
INSERT INTO primate_audit_log (biz_code, tenant_id, animal_id, user_id, action, detail, created_at)
SELECT @demo_biz_code, @demo_tenant_id, a.id, 1, 'ARCHIVE_CREATED', '迁入档案登记', NOW() - INTERVAL 60 DAY
FROM primate_animal a
WHERE a.biz_code = @demo_biz_code AND a.tenant_id = @demo_tenant_id AND a.ear_tag = 'RH-20-0041'
  AND NOT EXISTS (SELECT 1 FROM primate_audit_log l WHERE l.tenant_id = @demo_tenant_id AND l.animal_id = a.id AND l.action = 'ARCHIVE_CREATED');
COMMIT;
