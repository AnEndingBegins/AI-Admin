-- Independent configuration for WeCom intelligent robots (API/WebSocket mode).
CREATE TABLE IF NOT EXISTS ai1_wecom_smart_config (
 id BIGINT NOT NULL AUTO_INCREMENT,
 tenant_id BIGINT NOT NULL,
 name VARCHAR(100) NOT NULL,
 bot_id VARCHAR(128) COLLATE utf8mb4_bin NOT NULL,
 secret VARCHAR(2048) NOT NULL COMMENT 'Encrypted long-connection secret',
 agent_id BIGINT NOT NULL,
 enabled BIT(1) NOT NULL DEFAULT b'0',
 creator VARCHAR(64) DEFAULT '', create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updater VARCHAR(64) DEFAULT '', update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 deleted BIT(1) NOT NULL DEFAULT b'0',
 PRIMARY KEY(id), UNIQUE KEY uk_wecom_smart_tenant(tenant_id), UNIQUE KEY uk_wecom_smart_bot(bot_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='WeCom intelligent robot';
CREATE TABLE IF NOT EXISTS ai1_wecom_smart_binding (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL,
 wecom_user_id VARCHAR(128) COLLATE utf8mb4_bin NOT NULL, user_id BIGINT NOT NULL,
 PRIMARY KEY(id), UNIQUE KEY uk_wecom_smart_binding(tenant_id,wecom_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='WeCom sender to project account binding';
CREATE TABLE IF NOT EXISTS ai1_wecom_smart_session (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL,
 conversation_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 session_id BIGINT NOT NULL,
 PRIMARY KEY(id), UNIQUE KEY uk_wecom_smart_session(tenant_id,conversation_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='WeCom isolated conversation mapping';

-- Add the page under the existing AI platform menu, idempotently.
SET @ai1_menu_id = (SELECT id FROM system_menu WHERE path='/ai1' AND type=1 AND deleted=b'0' ORDER BY id LIMIT 1);
INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon, component, component_name, status, visible, keep_alive, always_show, creator, create_time, updater, update_time, deleted)
SELECT '企业微信智能机器人', '', 2, 22, @ai1_menu_id, 'wecom-smart', 'ep:chat-dot-round', 'ai1/wecom-smart/index', 'AiWecomSmartConfig', 0, b'1', b'1', b'1', 'admin', NOW(), 'admin', NOW(), b'0'
WHERE @ai1_menu_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM system_menu WHERE parent_id=@ai1_menu_id AND path='wecom-smart' AND deleted=b'0');
SET @wecom_smart_menu_id = (SELECT id FROM system_menu WHERE parent_id=@ai1_menu_id AND path='wecom-smart' AND deleted=b'0' ORDER BY id LIMIT 1);
INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon, component, component_name, status, visible, keep_alive, always_show, creator, create_time, updater, update_time, deleted)
SELECT x.name, x.permission, 3, x.sort, @wecom_smart_menu_id, '', '', '', '', 0, b'1', b'1', b'1', 'admin', NOW(), 'admin', NOW(), b'0'
FROM (
  SELECT '智能机器人配置查询' name, 'ai1:wecom-smart:query' permission, 1 sort UNION ALL
  SELECT '智能机器人配置修改', 'ai1:wecom-smart:update', 2
) x
WHERE @wecom_smart_menu_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM system_menu WHERE parent_id=@wecom_smart_menu_id AND permission=x.permission AND deleted=b'0');

-- Grant this integration page to the existing super_admin role, matching the AI platform root.
INSERT INTO system_role_menu (role_id, menu_id, tenant_id, creator, create_time, updater, update_time, deleted)
SELECT r.id, m.id, r.tenant_id, 'admin', NOW(), 'admin', NOW(), b'0'
FROM system_role r JOIN system_menu m ON (m.id=@wecom_smart_menu_id OR m.parent_id=@wecom_smart_menu_id)
WHERE r.code='super_admin' AND r.deleted=b'0'
  AND NOT EXISTS (SELECT 1 FROM system_role_menu rm WHERE rm.role_id=r.id AND rm.menu_id=m.id AND rm.tenant_id=r.tenant_id AND rm.deleted=b'0');
