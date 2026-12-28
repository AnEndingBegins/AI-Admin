-- Refresh only the original synthetic ERP records in tenant 1. Keeps IDs, amounts and dates.
START TRANSACTION;
UPDATE erp_product_category SET name='家居与旅行收纳'
WHERE tenant_id=1 AND id=9420001 AND name='DEMO-补货测试';
UPDATE erp_product_unit SET name='件'
WHERE tenant_id=1 AND id=9420001 AND name='DEMO-件';
UPDATE erp_supplier SET name='临栖生活用品供应链', remark='家居与旅行收纳系列供货'
WHERE tenant_id=1 AND id=9420001 AND name='DEMO-供应商' AND remark='ERP-FORECAST-DEMO';
UPDATE erp_customer SET name=CASE id
    WHEN 9420001 THEN '溪桥生活馆'
    WHEN 9420002 THEN '栖屿家居旗舰店'
    WHEN 9420003 THEN '木禾精选跨境店'
    WHEN 9420004 THEN '鲸湾日用商贸'
END, remark='电商渠道客户'
WHERE tenant_id=1 AND id BETWEEN 9420001 AND 9420004 AND remark='ERP-FORECAST-DEMO'
  AND name=CONCAT('DEMO-客户-', LPAD(id-9420000, 2, '0'));
UPDATE erp_warehouse SET name=IF(id=9420001,'杭州钱塘仓','深圳龙岗仓'), remark='区域履约仓'
WHERE tenant_id=1 AND id IN (9420001,9420002) AND name IN ('DEMO-华东仓','DEMO-华南仓')
  AND remark='ERP-FORECAST-DEMO';
UPDATE erp_product SET name=CASE id
    WHEN 9420001 THEN '抽屉分隔板 4片装'
    WHEN 9420002 THEN '棉麻收纳盒 28cm'
    WHEN 9420003 THEN '真空收纳袋 6件套'
    WHEN 9420004 THEN '透明衣物收纳箱 24L'
    WHEN 9420005 THEN '桌面理线夹 8枚装'
    WHEN 9420006 THEN '可叠加鞋盒 2只装'
    WHEN 9420007 THEN '壁挂网袋 3层'
    WHEN 9420008 THEN '衣架连接扣 12枚装'
    WHEN 9420009 THEN '旅行衣物收纳包 7件套'
    WHEN 9420010 THEN '床底收纳袋 60L'
    WHEN 9420011 THEN '旅行洗漱包 防泼水款'
    WHEN 9420012 THEN '硅胶分装瓶 60mL 4瓶装'
    WHEN 9420013 THEN '行李牌 2枚装'
    WHEN 9420014 THEN '便携衣物折叠挂袋'
    WHEN 9420015 THEN '双层电子配件收纳包'
    WHEN 9420016 THEN '可折叠手提收纳袋 32L'
    WHEN 9420017 THEN '随身证件夹 多隔层'
    WHEN 9420018 THEN '防水鞋袋 3只装'
    WHEN 9420019 THEN '行李箱固定绑带 2条装'
    WHEN 9420020 THEN '旅行首饰收纳盒'
END, bar_code=CASE id
    WHEN 9420001 THEN 'LN-ORG-0401'
    WHEN 9420002 THEN 'LN-ORG-0282'
    WHEN 9420003 THEN 'LN-ORG-0603'
    WHEN 9420004 THEN 'LN-ORG-2404'
    WHEN 9420005 THEN 'LN-ORG-0805'
    WHEN 9420006 THEN 'LN-ORG-0206'
    WHEN 9420007 THEN 'LN-ORG-0307'
    WHEN 9420008 THEN 'LN-ORG-1208'
    WHEN 9420009 THEN 'LN-TRV-0709'
    WHEN 9420010 THEN 'LN-ORG-6010'
    WHEN 9420011 THEN 'LN-TRV-1011'
    WHEN 9420012 THEN 'LN-TRV-6012'
    WHEN 9420013 THEN 'LN-TRV-0213'
    WHEN 9420014 THEN 'LN-TRV-1014'
    WHEN 9420015 THEN 'LN-TRV-2015'
    WHEN 9420016 THEN 'LN-TRV-3216'
    WHEN 9420017 THEN 'LN-TRV-1017'
    WHEN 9420018 THEN 'LN-TRV-0318'
    WHEN 9420019 THEN 'LN-TRV-0219'
    WHEN 9420020 THEN 'LN-TRV-1020'
END, remark='临栖收纳系列'
WHERE tenant_id=1 AND id BETWEEN 9420001 AND 9420020 AND remark='ERP-FORECAST-DEMO'
  AND bar_code=CONCAT('ERP-DEMO-', LPAD(id-9420000,4,'0'));
UPDATE erp_sale_order_items i JOIN erp_sale_order o ON o.id=i.order_id AND o.tenant_id=i.tenant_id
SET i.remark='' WHERE o.tenant_id=1 AND o.id BETWEEN 9420001 AND 9420336
  AND o.no LIKE 'DEMO-SO-%' AND o.remark='ERP-FORECAST-DEMO' AND i.remark='ERP-FORECAST-DEMO';
UPDATE erp_sale_order SET no=CONCAT('XS-LN-',LPAD(id-9420000,5,'0')), remark='渠道日常补货'
WHERE tenant_id=1 AND id BETWEEN 9420001 AND 9420336 AND remark='ERP-FORECAST-DEMO' AND no LIKE 'DEMO-SO-%';
UPDATE erp_sale_out_items i JOIN erp_sale_out o ON o.id=i.out_id AND o.tenant_id=i.tenant_id
SET i.remark='' WHERE o.tenant_id=1 AND o.id BETWEEN 9420001 AND 9420336
  AND o.no LIKE 'DEMO-OUT-%' AND o.remark='ERP-FORECAST-DEMO' AND i.remark='ERP-FORECAST-DEMO';
UPDATE erp_sale_out o JOIN erp_sale_order s ON s.id=o.order_id AND s.tenant_id=o.tenant_id
SET o.no=CONCAT('CK-LN-',LPAD(o.id-9420000,5,'0')), o.order_no=s.no, o.remark='区域仓履约发货'
WHERE o.tenant_id=1 AND o.id BETWEEN 9420001 AND 9420336 AND o.remark='ERP-FORECAST-DEMO'
  AND o.no LIKE 'DEMO-OUT-%';
UPDATE erp_stock_in_item i JOIN erp_stock_in o ON o.id=i.in_id AND o.tenant_id=i.tenant_id
SET i.remark='' WHERE o.tenant_id=1 AND o.id IN (9420001,9420002)
  AND o.no LIKE 'DEMO-IN-%' AND o.remark='ERP-FORECAST-DEMO' AND i.remark='ERP-FORECAST-DEMO';
UPDATE erp_stock_in SET no=CONCAT('RK-LN-',LPAD(id-9420000,2,'0')), remark='期初库存入库'
WHERE tenant_id=1 AND id IN (9420001,9420002) AND remark='ERP-FORECAST-DEMO' AND no LIKE 'DEMO-IN-%';
UPDATE erp_stock_record r JOIN erp_sale_out o ON o.id=r.biz_id AND o.tenant_id=r.tenant_id
SET r.biz_no=o.no WHERE r.tenant_id=1 AND r.biz_type=50 AND o.id BETWEEN 9420001 AND 9420336
  AND r.biz_no LIKE 'DEMO-OUT-%' AND o.no LIKE 'CK-LN-%';
UPDATE erp_stock_record r JOIN erp_stock_in o ON o.id=r.biz_id AND o.tenant_id=r.tenant_id
SET r.biz_no=o.no WHERE r.tenant_id=1 AND r.biz_type=10 AND o.id IN (9420001,9420002)
  AND r.biz_no LIKE 'DEMO-IN-%' AND o.no LIKE 'RK-LN-%';
COMMIT;
