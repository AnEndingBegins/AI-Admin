-- AI1 skill, MCP and knowledge base support tables.
-- Safe to run after 2026-12-24-ai1-chat-core.sql; creates only missing tables.
CREATE TABLE IF NOT EXISTS `ai1_tool` (
  `id` bigint NOT NULL AUTO_INCREMENT, `name` varchar(64) NOT NULL, `description` varchar(255) DEFAULT NULL,
  `status` tinyint NOT NULL DEFAULT 0, `creator` varchar(64) DEFAULT '',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP, `updater` varchar(64) DEFAULT '',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0', PRIMARY KEY (`id`), UNIQUE KEY `uk_ai1_tool_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI tools';

CREATE TABLE IF NOT EXISTS `ai1_workflow` (
  `id` bigint NOT NULL AUTO_INCREMENT, `name` varchar(64) NOT NULL, `code` varchar(64) NOT NULL,
  `graph` mediumtext DEFAULT NULL, `remark` varchar(255) DEFAULT NULL, `status` tinyint NOT NULL DEFAULT 0,
  `creator` varchar(64) DEFAULT '', `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '', `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0', PRIMARY KEY (`id`), UNIQUE KEY `uk_ai1_workflow_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI workflows';

CREATE TABLE IF NOT EXISTS `ai1_skill` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(100) NOT NULL,
  `description` varchar(1024) NOT NULL DEFAULT '',
  `version` varchar(32) NOT NULL DEFAULT '1.0.0',
  `status` tinyint NOT NULL DEFAULT 0,
  `user_id` bigint NOT NULL,
  `public_status` bit(1) NOT NULL DEFAULT b'0',
  `creator` varchar(64) DEFAULT '', `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '', `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0', `tenant_id` bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`), KEY `idx_ai1_skill_owner` (`tenant_id`,`user_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI skills';

CREATE TABLE IF NOT EXISTS `ai1_skill_file` (
  `id` bigint NOT NULL AUTO_INCREMENT, `skill_id` bigint NOT NULL, `parent_id` bigint NOT NULL DEFAULT 0,
  `name` varchar(200) NOT NULL, `type` tinyint NOT NULL DEFAULT 1, `file_type` varchar(20) DEFAULT NULL,
  `content` mediumtext DEFAULT NULL, `file_size` int NOT NULL DEFAULT 0, `locked` bit(1) NOT NULL DEFAULT b'0',
  `sort` int NOT NULL DEFAULT 0, `creator` varchar(64) DEFAULT '', `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '', `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0', `tenant_id` bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`), KEY `idx_ai1_skill_file_skill` (`tenant_id`,`skill_id`,`parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI skill files';

CREATE TABLE IF NOT EXISTS `ai1_mcp` (
  `id` bigint NOT NULL AUTO_INCREMENT, `name` varchar(100) NOT NULL, `transport` varchar(32) NOT NULL,
  `url` varchar(1024) DEFAULT NULL, `headers` mediumtext DEFAULT NULL, `config` mediumtext DEFAULT NULL,
  `status` tinyint NOT NULL DEFAULT 0, `description` text DEFAULT NULL, `request_timeout_ms` bigint NOT NULL DEFAULT 60000,
  `user_id` bigint NOT NULL, `public_status` bit(1) NOT NULL DEFAULT b'0', `allowed_tools` mediumtext DEFAULT NULL,
  `tools_snapshot` mediumtext DEFAULT NULL, `creator` varchar(64) DEFAULT '', `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '', `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0', `tenant_id` bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`), KEY `idx_ai1_mcp_owner` (`tenant_id`,`user_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI MCP servers';

CREATE TABLE IF NOT EXISTS `ai1_knowledge` (
  `id` bigint NOT NULL AUTO_INCREMENT, `name` varchar(100) NOT NULL, `description` varchar(500) DEFAULT NULL,
  `avatar` varchar(512) DEFAULT NULL, `status` tinyint NOT NULL DEFAULT 0,
  `dedup_config` mediumtext DEFAULT NULL, `user_id` bigint NOT NULL, `public_status` bit(1) NOT NULL DEFAULT b'0',
  `retrieval_mode` varchar(16) NOT NULL DEFAULT 'VECTOR', `embedding_model_id` bigint DEFAULT NULL,
  `rerank_model_id` bigint DEFAULT NULL, `rerank_model` varchar(100) DEFAULT NULL,
  `search_config` mediumtext DEFAULT NULL, `search_index_status` tinyint NOT NULL DEFAULT 0,
  `parse_config` mediumtext DEFAULT NULL, `ocr_model_id` bigint DEFAULT NULL,
  `creator` varchar(64) DEFAULT '', `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '', `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0', `tenant_id` bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`), KEY `idx_ai1_knowledge_owner` (`tenant_id`,`user_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI knowledge bases';

CREATE TABLE IF NOT EXISTS `ai1_knowledge_document` (
  `id` bigint NOT NULL AUTO_INCREMENT, `knowledge_id` bigint NOT NULL, `name` varchar(255) NOT NULL,
  `url` varchar(1024) DEFAULT NULL, `content` mediumtext DEFAULT NULL, `content_length` int DEFAULT 0,
  `tokens` int DEFAULT 0, `retrieval_count` int NOT NULL DEFAULT 0, `replace_document_id` bigint DEFAULT NULL,
  `process_status` tinyint NOT NULL DEFAULT 0, `process_error_message` text DEFAULT NULL,
  `process_duration` bigint DEFAULT NULL, `process_metadata` mediumtext DEFAULT NULL, `chunk_count` int NOT NULL DEFAULT 0,
  `chunk_strategy` tinyint NOT NULL DEFAULT 1, `chunk_max_tokens` int NOT NULL DEFAULT 0,
  `chunk_overlap_tokens` int DEFAULT NULL, `delimiter` varchar(255) DEFAULT NULL, `chunk_regex` varchar(255) DEFAULT NULL,
  `chunk_model_id` bigint DEFAULT NULL, `file_type` varchar(32) DEFAULT NULL, `file_size` bigint DEFAULT NULL,
  `source` tinyint NOT NULL DEFAULT 10, `content_hash` char(64) DEFAULT NULL,
  `page_count` int DEFAULT NULL, `element_count` int DEFAULT NULL, `table_count` int DEFAULT NULL,
  `image_count` int NOT NULL DEFAULT 0, `md_content` mediumtext DEFAULT NULL,
  `creator` varchar(64) DEFAULT '', `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '', `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0', `tenant_id` bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`), KEY `idx_ai1_doc_knowledge` (`tenant_id`,`knowledge_id`,`process_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI knowledge documents';

CREATE TABLE IF NOT EXISTS `ai1_knowledge_chunk` (
  `id` bigint NOT NULL AUTO_INCREMENT, `knowledge_id` bigint NOT NULL, `document_id` bigint NOT NULL,
  `content` mediumtext NOT NULL, `content_length` int NOT NULL, `vector_id` varchar(100) DEFAULT NULL,
  `tokens` int NOT NULL, `retrieval_count` int NOT NULL DEFAULT 0, `status` tinyint NOT NULL DEFAULT 0,
  `sort` int NOT NULL DEFAULT 0, `paragraph_index` int DEFAULT NULL, `content_hash` char(64) NOT NULL,
  `source` tinyint NOT NULL DEFAULT 10, `creator` varchar(64) DEFAULT '',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP, `updater` varchar(64) DEFAULT '',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0', `tenant_id` bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`), KEY `idx_ai1_chunk_document` (`tenant_id`,`document_id`,`status`),
  KEY `idx_ai1_chunk_knowledge` (`tenant_id`,`knowledge_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI knowledge chunks';

CREATE TABLE IF NOT EXISTS `ai1_knowledge_document_image` (
  `id` bigint NOT NULL AUTO_INCREMENT, `knowledge_id` bigint NOT NULL, `document_id` bigint NOT NULL,
  `sort` int NOT NULL DEFAULT 0, `page_no` int DEFAULT NULL, `caption` text DEFAULT NULL,
  `figure_no` varchar(64) DEFAULT NULL, `figure_title` varchar(512) DEFAULT NULL,
  `section_title` varchar(512) DEFAULT NULL, `chunk_id` bigint DEFAULT NULL, `ocr_text` text DEFAULT NULL,
  `url` varchar(1024) NOT NULL, `creator` varchar(64) DEFAULT '',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP, `updater` varchar(64) DEFAULT '',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0', `tenant_id` bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`), KEY `idx_ai1_image_document` (`tenant_id`,`document_id`,`sort`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI knowledge document images';
