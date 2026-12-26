-- Persist tenant-scoped Feishu app configuration with app_secret encrypted by EncryptTypeHandler.
CREATE TABLE IF NOT EXISTS ai1_feishu_config (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT 'primary key',
  tenant_id BIGINT NOT NULL DEFAULT 0 COMMENT 'tenant id',
  app_id VARCHAR(128) NOT NULL COMMENT 'Feishu app id',
  app_secret VARCHAR(1024) NOT NULL COMMENT 'encrypted Feishu app secret',
  receiver_open_id VARCHAR(128) NOT NULL COMMENT 'default recipient open id',
  creator VARCHAR(64) DEFAULT '' COMMENT 'creator',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'created at',
  updater VARCHAR(64) DEFAULT '' COMMENT 'updater',
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'updated at',
  deleted BIT(1) NOT NULL DEFAULT b'0' COMMENT 'deleted',
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai1_feishu_config_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI Feishu message configuration';

-- Add the page under the existing AI platform menu, idempotently.
SET @ai1_menu_id = (SELECT id FROM system_menu WHERE path='/ai1' AND type=1 AND deleted=b'0' ORDER BY id LIMIT 1);
INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon, component, component_name, status, visible, keep_alive, always_show, creator, create_time, updater, update_time, deleted)
SELECT '飞书消息配置', '', 2, 20, @ai1_menu_id, 'feishu', 'ep:chat-dot-round', 'ai1/feishu/index', 'AiFeishuConfig', 0, b'1', b'1', b'1', 'admin', NOW(), 'admin', NOW(), b'0'
WHERE @ai1_menu_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM system_menu WHERE parent_id=@ai1_menu_id AND path='feishu' AND deleted=b'0');
SET @feishu_menu_id = (SELECT id FROM system_menu WHERE parent_id=@ai1_menu_id AND path='feishu' AND deleted=b'0' ORDER BY id LIMIT 1);
INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon, component, component_name, status, visible, keep_alive, always_show, creator, create_time, updater, update_time, deleted)
SELECT x.name, x.permission, 3, x.sort, @feishu_menu_id, '', '', '', '', 0, b'1', b'1', b'1', 'admin', NOW(), 'admin', NOW(), b'0'
FROM (
  SELECT '飞书配置查询' name, 'ai1:feishu:query' permission, 1 sort UNION ALL
  SELECT '飞书配置修改', 'ai1:feishu:update', 2
) x
WHERE @feishu_menu_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM system_menu WHERE parent_id=@feishu_menu_id AND permission=x.permission AND deleted=b'0');

-- Grant this integration page to the existing super_admin role, matching the AI platform root.
INSERT INTO system_role_menu (role_id, menu_id, tenant_id, creator, create_time, updater, update_time, deleted)
SELECT r.id, m.id, r.tenant_id, 'admin', NOW(), 'admin', NOW(), b'0'
FROM system_role r JOIN system_menu m ON (m.id=@feishu_menu_id OR m.parent_id=@feishu_menu_id)
WHERE r.code='super_admin' AND r.deleted=b'0'
  AND NOT EXISTS (SELECT 1 FROM system_role_menu rm WHERE rm.role_id=r.id AND rm.menu_id=m.id AND rm.tenant_id=r.tenant_id AND rm.deleted=b'0');
