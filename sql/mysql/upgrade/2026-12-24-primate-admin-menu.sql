-- Add the primate navigation to the existing Vue admin menu system.
-- The shell reads system_menu/system_role_menu; sso_menu alone is not rendered by that frontend.
INSERT INTO system_menu(name,permission,type,sort,parent_id,path,icon,component,component_name,status,visible,keep_alive,always_show,creator,updater)
SELECT '灵长类管理','',1,35,0,'/primate','ep:eleme',NULL,NULL,0,b'1',b'1',b'1','admin','admin'
WHERE NOT EXISTS (SELECT 1 FROM system_menu WHERE path='/primate' AND type=1 AND deleted=b'0');
SET @primate_menu_root = (SELECT id FROM system_menu WHERE path='/primate' AND type=1 AND deleted=b'0' ORDER BY id LIMIT 1);
INSERT INTO system_menu(name,permission,type,sort,parent_id,path,icon,component,component_name,status,visible,keep_alive,always_show,creator,updater)
SELECT '动物档案','primate:animal:list',2,1,@primate_menu_root,'animal','ep:collection-tag','primate/animal/index','PrimateAnimal',0,b'1',b'1',b'1','admin','admin'
WHERE NOT EXISTS (SELECT 1 FROM system_menu WHERE parent_id=@primate_menu_root AND path='animal' AND deleted=b'0');
INSERT INTO system_menu(name,permission,type,sort,parent_id,path,icon,component,component_name,status,visible,keep_alive,always_show,creator,updater)
SELECT x.name,x.permission,2,x.sort,@primate_menu_root,x.path,x.icon,'primate/modules/index',x.component_name,0,b'1',b'1',b'1','admin','admin'
FROM (
  SELECT '栏舍笼位' name,'primate:cage:list' permission,2 sort,'cages' path,'ep:office-building' icon,'PrimateCages' component_name UNION ALL
  SELECT '寄养托管','primate:foster:list',3,'foster','ep:user','PrimateFoster' UNION ALL
  SELECT '繁育管理','primate:breeding:list',4,'breeding','ep:connection','PrimateBreeding' UNION ALL
  SELECT '兽医健康','primate:health:list',5,'health','ep:first-aid-kit','PrimateHealth' UNION ALL
  SELECT '实验分配','primate:experiment:list',6,'experiments','ep:operation','PrimateExperiments' UNION ALL
  SELECT '销售出库','primate:shipment:list',7,'shipments','ep:van','PrimateShipments' UNION ALL
  SELECT '物料库存','primate:inventory:list',8,'inventory','ep:box','PrimateInventory' UNION ALL
  SELECT '一猴一档','primate:archive:list',9,'archive','ep:files','PrimateArchive'
) x
WHERE NOT EXISTS (SELECT 1 FROM system_menu m WHERE m.parent_id=@primate_menu_root AND m.path=x.path AND m.deleted=b'0');
UPDATE system_menu SET permission='primate:breed:list'
WHERE parent_id=@primate_menu_root AND path='breeding' AND deleted=b'0';
-- Button permissions mirror the @PreAuthorize permission keys used by the primate APIs.
INSERT INTO system_menu(name,permission,type,sort,parent_id,path,icon,component,component_name,status,visible,keep_alive,always_show,creator,updater)
SELECT x.name,x.permission,3,x.sort,parent.id,'','', '',NULL,0,b'0',b'0',b'0','admin','admin'
FROM (
  SELECT '动物详情' name,'primate:animal:query' permission,1 sort,'animal' parent_path UNION ALL
  SELECT '新增动物','primate:animal:create',2,'animal' UNION ALL
  SELECT '修改动物','primate:animal:update',3,'animal' UNION ALL
  SELECT '删除动物','primate:animal:delete',4,'animal' UNION ALL
  SELECT '管理笼位','primate:cage:manage',1,'cages' UNION ALL
  SELECT '转笼转群','primate:cage:move',2,'cages' UNION ALL
  SELECT '管理寄养','primate:foster:manage',1,'foster' UNION ALL
  SELECT '登记繁育','primate:breed:create',1,'breeding' UNION ALL
  SELECT '审批繁育','primate:breed:review',2,'breeding' UNION ALL
  SELECT '登记健康与用药','primate:health:create',1,'health' UNION ALL
  SELECT '管理物料库存','primate:inventory:manage',1,'inventory' UNION ALL
  SELECT '实验分配','primate:experiment:assign',1,'experiments' UNION ALL
  SELECT '实验回收','primate:experiment:recover',2,'experiments' UNION ALL
  SELECT '申请动物出库','primate:shipment:create',1,'shipments' UNION ALL
  SELECT '审批动物出库','primate:shipment:review',2,'shipments'
) x
JOIN system_menu parent ON parent.parent_id=@primate_menu_root AND parent.path=x.parent_path AND parent.deleted=b'0'
WHERE NOT EXISTS (SELECT 1 FROM system_menu existing WHERE existing.permission=x.permission AND existing.deleted=b'0');

-- Keep Animal package administrators eligible to receive these menu permissions.
UPDATE system_tenant_package p
SET p.menu_ids=CAST(JSON_MERGE_PRESERVE(CAST(p.menu_ids AS JSON), COALESCE((
  SELECT JSON_ARRAYAGG(button.id) FROM system_menu button
  WHERE button.permission LIKE 'primate:%' AND button.type=3 AND button.deleted=b'0'
    AND NOT JSON_CONTAINS(CAST(p.menu_ids AS JSON), CAST(button.id AS JSON))
), JSON_ARRAY())) AS CHAR)
WHERE p.name='动物管理专项' AND p.deleted=b'0';

INSERT INTO system_role_menu(role_id,menu_id,creator,updater,deleted,tenant_id)
SELECT r.id,m.id,'admin','admin',b'0',r.tenant_id
FROM system_tenant t
JOIN system_tenant_package p ON p.id=t.package_id AND p.name='动物管理专项' AND p.deleted=b'0'
JOIN system_role r ON r.tenant_id=t.id AND r.code='tenant_admin' AND r.deleted=b'0'
JOIN system_menu m ON m.permission LIKE 'primate:%' AND m.deleted=b'0'
WHERE t.deleted=b'0' AND JSON_CONTAINS(CAST(p.menu_ids AS JSON),CAST(m.id AS JSON))
  AND NOT EXISTS (SELECT 1 FROM system_role_menu rm WHERE rm.role_id=r.id AND rm.menu_id=m.id AND rm.tenant_id=r.tenant_id AND rm.deleted=b'0');

INSERT INTO system_role_menu(role_id,menu_id,creator,updater,deleted,tenant_id)
SELECT r.id,m.id,'admin','admin',b'0',r.tenant_id
FROM system_role r JOIN system_menu m ON (m.id=@primate_menu_root OR m.parent_id=@primate_menu_root)
WHERE r.code='super_admin' AND r.deleted=b'0'
  AND NOT EXISTS (SELECT 1 FROM system_role_menu rm WHERE rm.role_id=r.id AND rm.menu_id=m.id AND rm.tenant_id=r.tenant_id AND rm.deleted=b'0');
