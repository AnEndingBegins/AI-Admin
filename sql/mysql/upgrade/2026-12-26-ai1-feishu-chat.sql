-- Feishu chat is opt-in; existing push credentials and receiver remain unchanged.
SET @has_chat = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='ai1_feishu_config' AND column_name='chat_enabled');
SET @ddl = IF(@has_chat=0, 'ALTER TABLE ai1_feishu_config ADD COLUMN chat_enabled BIT(1) NOT NULL DEFAULT b\'0\', ADD COLUMN agent_id BIGINT NULL', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
CREATE TABLE IF NOT EXISTS ai1_feishu_chat_binding (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL,
 app_id VARCHAR(128) COLLATE utf8mb4_bin NOT NULL,
 open_id VARCHAR(128) COLLATE utf8mb4_bin NOT NULL, user_id BIGINT NOT NULL,
 PRIMARY KEY(id), UNIQUE KEY uk_feishu_binding(tenant_id,app_id,open_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Feishu sender to project account';
CREATE TABLE IF NOT EXISTS ai1_feishu_chat_session (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL,
 conversation_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 session_id BIGINT NOT NULL,
 PRIMARY KEY(id), UNIQUE KEY uk_feishu_session(tenant_id,conversation_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Feishu isolated conversation mapping';
