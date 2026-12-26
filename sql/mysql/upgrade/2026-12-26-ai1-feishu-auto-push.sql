-- Disable legacy automatic reply notifications by default. Manual send tests remain available.
SET @has_auto_push = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='ai1_feishu_config' AND column_name='auto_push_enabled');
SET @ddl = IF(@has_auto_push=0, 'ALTER TABLE ai1_feishu_config ADD COLUMN auto_push_enabled BIT(1) NOT NULL DEFAULT 0', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
