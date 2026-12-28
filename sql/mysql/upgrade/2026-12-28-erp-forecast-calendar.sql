CREATE TABLE IF NOT EXISTS erp_forecast_calendar (
    tenant_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    event_date DATE NOT NULL,
    event_name VARCHAR(120) NOT NULL,
    promo_flag TINYINT UNSIGNED NOT NULL DEFAULT 0,
    holiday_flag TINYINT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (tenant_id, warehouse_id, product_id, event_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='ERP 智能补货商品仓库日历';
