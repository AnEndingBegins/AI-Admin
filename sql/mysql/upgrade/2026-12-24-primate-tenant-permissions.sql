-- Synchronize tenants on the dedicated animal package with the primate business authorization data.
-- This file is idempotent and can be run again after creating another tenant on that package.

-- Copy the primate menu tree from platform tenant 1 to tenants assigned the animal package.
INSERT INTO sso_menu(biz_code,tenant_id,parent_id,menu_name,menu_type,permission_key,path,sort)
SELECT source_menu.biz_code, tenant.id, 0, source_menu.menu_name, source_menu.menu_type,
       source_menu.permission_key, source_menu.path, source_menu.sort
FROM system_tenant tenant
JOIN system_tenant_package package ON package.id=tenant.package_id AND package.name='动物管理专项' AND package.deleted=b'0'
JOIN sso_menu source_menu ON source_menu.tenant_id=1 AND source_menu.biz_code='primate' AND source_menu.parent_id=0
WHERE tenant.deleted=b'0'
  AND source_menu.id=(SELECT MIN(source_id.id) FROM sso_menu source_id
                      WHERE source_id.tenant_id=1 AND source_id.biz_code=source_menu.biz_code
                        AND source_id.parent_id=0 AND source_id.menu_name=source_menu.menu_name
                        AND source_id.menu_type=source_menu.menu_type AND source_id.permission_key <=> source_menu.permission_key)
  AND NOT EXISTS (
    SELECT 1 FROM sso_menu target_menu
    WHERE target_menu.tenant_id=tenant.id AND target_menu.biz_code=source_menu.biz_code
      AND target_menu.menu_name=source_menu.menu_name AND target_menu.menu_type=source_menu.menu_type
      AND target_menu.permission_key <=> source_menu.permission_key
  );

-- The demo seed may have created duplicate root folders before tenant-scoped uniqueness existed.
DELETE duplicate_root FROM sso_menu duplicate_root
JOIN sso_menu kept_root ON kept_root.tenant_id=duplicate_root.tenant_id AND kept_root.biz_code=duplicate_root.biz_code
  AND kept_root.parent_id=0 AND duplicate_root.parent_id=0 AND kept_root.menu_name=duplicate_root.menu_name
  AND kept_root.menu_type=duplicate_root.menu_type AND kept_root.permission_key <=> duplicate_root.permission_key
  AND kept_root.id<duplicate_root.id
JOIN system_tenant tenant ON tenant.id=duplicate_root.tenant_id AND tenant.deleted=b'0'
JOIN system_tenant_package package ON package.id=tenant.package_id AND package.name='动物管理专项' AND package.deleted=b'0'
LEFT JOIN sso_menu child ON child.parent_id=duplicate_root.id
LEFT JOIN sso_role_menu_rel rel ON rel.menu_id=duplicate_root.id AND rel.tenant_id=duplicate_root.tenant_id
WHERE duplicate_root.biz_code='primate'
  AND child.id IS NULL AND rel.id IS NULL;

INSERT INTO sso_menu(biz_code,tenant_id,parent_id,menu_name,menu_type,permission_key,path,sort)
SELECT source_menu.biz_code, tenant.id, target_parent.id, source_menu.menu_name, source_menu.menu_type,
       source_menu.permission_key, source_menu.path, source_menu.sort
FROM system_tenant tenant
JOIN system_tenant_package package ON package.id=tenant.package_id AND package.name='动物管理专项' AND package.deleted=b'0'
JOIN sso_menu source_menu ON source_menu.tenant_id=1 AND source_menu.biz_code='primate' AND source_menu.parent_id<>0
JOIN sso_menu source_parent ON source_parent.id=source_menu.parent_id AND source_parent.tenant_id=1 AND source_parent.biz_code='primate'
JOIN sso_menu target_parent ON target_parent.id=(SELECT MIN(target_id.id) FROM sso_menu target_id
  WHERE target_id.tenant_id=tenant.id AND target_id.biz_code=source_parent.biz_code
    AND target_id.menu_name=source_parent.menu_name AND target_id.menu_type=source_parent.menu_type
    AND target_id.permission_key <=> source_parent.permission_key)
  AND target_parent.tenant_id=tenant.id AND target_parent.biz_code=source_parent.biz_code
  AND target_parent.menu_name=source_parent.menu_name AND target_parent.menu_type=source_parent.menu_type
  AND target_parent.permission_key <=> source_parent.permission_key
WHERE tenant.deleted=b'0'
  AND NOT EXISTS (
    SELECT 1 FROM sso_menu target_menu
    WHERE target_menu.tenant_id=tenant.id AND target_menu.biz_code=source_menu.biz_code
      AND target_menu.menu_name=source_menu.menu_name AND target_menu.menu_type=source_menu.menu_type
      AND target_menu.permission_key <=> source_menu.permission_key
  );

INSERT INTO sso_role(biz_code,tenant_id,role_code,role_name,data_scope)
SELECT 'primate',tenant.id,'primate_admin','灵长类管理员','ALL'
FROM system_tenant tenant
JOIN system_tenant_package package ON package.id=tenant.package_id AND package.name='动物管理专项' AND package.deleted=b'0'
WHERE tenant.deleted=b'0'
  AND NOT EXISTS (SELECT 1 FROM sso_role role WHERE role.tenant_id=tenant.id AND role.biz_code='primate' AND role.role_code='primate_admin');

INSERT INTO sso_role_menu_rel(biz_code,tenant_id,role_id,menu_id)
SELECT 'primate',tenant.id,role.id,menu.id
FROM system_tenant tenant
JOIN system_tenant_package package ON package.id=tenant.package_id AND package.name='动物管理专项' AND package.deleted=b'0'
JOIN sso_role role ON role.tenant_id=tenant.id AND role.biz_code='primate' AND role.role_code='primate_admin'
JOIN sso_menu menu ON menu.tenant_id=tenant.id AND menu.biz_code='primate'
WHERE tenant.deleted=b'0'
  AND NOT EXISTS (SELECT 1 FROM sso_role_menu_rel rel WHERE rel.tenant_id=tenant.id AND rel.biz_code='primate' AND rel.role_id=role.id AND rel.menu_id=menu.id);

-- Provision users assigned the platform tenant_admin role in that tenant.
INSERT INTO sso_user_biz_rel(user_id,biz_code,tenant_id)
SELECT DISTINCT user.id,'primate',tenant.id
FROM system_tenant tenant
JOIN system_tenant_package package ON package.id=tenant.package_id AND package.name='动物管理专项' AND package.deleted=b'0'
JOIN system_users user ON user.tenant_id=tenant.id AND user.deleted=b'0'
JOIN system_user_role user_role ON user_role.user_id=user.id AND user_role.tenant_id=tenant.id AND user_role.deleted=b'0'
JOIN system_role platform_role ON platform_role.id=user_role.role_id AND platform_role.tenant_id=tenant.id AND platform_role.code='tenant_admin' AND platform_role.deleted=b'0'
WHERE tenant.deleted=b'0'
  AND NOT EXISTS (SELECT 1 FROM sso_user_biz_rel rel WHERE rel.user_id=user.id AND rel.biz_code='primate' AND rel.tenant_id=tenant.id);

INSERT INTO sso_user_role_rel(biz_code,tenant_id,user_id,role_id)
SELECT DISTINCT 'primate',tenant.id,user.id,role.id
FROM system_tenant tenant
JOIN system_tenant_package package ON package.id=tenant.package_id AND package.name='动物管理专项' AND package.deleted=b'0'
JOIN system_users user ON user.tenant_id=tenant.id AND user.deleted=b'0'
JOIN system_user_role user_role ON user_role.user_id=user.id AND user_role.tenant_id=tenant.id AND user_role.deleted=b'0'
JOIN system_role platform_role ON platform_role.id=user_role.role_id AND platform_role.tenant_id=tenant.id AND platform_role.code='tenant_admin' AND platform_role.deleted=b'0'
JOIN sso_role role ON role.tenant_id=tenant.id AND role.biz_code='primate' AND role.role_code='primate_admin'
WHERE tenant.deleted=b'0'
  AND NOT EXISTS (SELECT 1 FROM sso_user_role_rel rel WHERE rel.tenant_id=tenant.id AND rel.biz_code='primate' AND rel.user_id=user.id AND rel.role_id=role.id);
