-- Run once when upgrading an existing database to allow tenant-local SSO roles and menus.
-- Fresh databases already have these tenant-scoped keys in 2026-12-24-primate-demo.sql.
ALTER TABLE sso_user_biz_rel DROP INDEX uk_sso_user_biz, ADD UNIQUE KEY uk_sso_user_biz(tenant_id,user_id,biz_code);
ALTER TABLE sso_role DROP INDEX uk_sso_role, ADD UNIQUE KEY uk_sso_role(tenant_id,biz_code,role_code);
ALTER TABLE sso_menu DROP INDEX uk_sso_menu_permission, ADD UNIQUE KEY uk_sso_menu_permission(tenant_id,biz_code,permission_key);
ALTER TABLE sso_role_menu_rel DROP INDEX uk_sso_role_menu, ADD UNIQUE KEY uk_sso_role_menu(tenant_id,biz_code,role_id,menu_id);
ALTER TABLE sso_user_role_rel DROP INDEX uk_sso_user_role, ADD UNIQUE KEY uk_sso_user_role(tenant_id,biz_code,user_id,role_id);
