CREATE TABLE IF NOT EXISTS erp_forecast_day_context (
    tenant_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    sale_date DATE NOT NULL,
    available_minutes SMALLINT UNSIGNED NULL,
    discount_rate DECIMAL(5,4) NULL,
    promo_phase VARCHAR(12) NULL,
    known_at DATE NULL,
    PRIMARY KEY (tenant_id, warehouse_id, product_id, sale_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能补货逐日可售与促销计划';
