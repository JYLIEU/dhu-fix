-- H2 测试库：仅包含 M3 单元/集成测试所需的表与字段，不替代 MySQL 迁移脚本。
CREATE TABLE IF NOT EXISTS material_category (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(64) NOT NULL,
    status INT NOT NULL DEFAULT 1,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS material (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sku VARCHAR(64) NOT NULL,
    category_id BIGINT NOT NULL,
    name VARCHAR(128) NOT NULL,
    specification VARCHAR(128),
    unit VARCHAR(16) NOT NULL,
    unit_price DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    stock_quantity DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    safe_stock DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    status INT NOT NULL DEFAULT 1,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS stock_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    material_id BIGINT NOT NULL,
    request_detail_id BIGINT,
    request_detail_key BIGINT,
    movement_type VARCHAR(20) NOT NULL,
    quantity_delta DECIMAL(12,2) NOT NULL,
    unit_price DECIMAL(12,2) NOT NULL,
    operation_key VARCHAR(128) NOT NULL,
    operator_id BIGINT NOT NULL,
    balance_after DECIMAL(12,2) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_stock_record_detail_movement_key UNIQUE (request_detail_key, movement_type, operation_key)
);

CREATE TABLE IF NOT EXISTS repair_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    repair_round INT NOT NULL,
    worker_id BIGINT NOT NULL,
    progress VARCHAR(20) NOT NULL DEFAULT 'INSPECTING',
    diagnosis VARCHAR(500),
    measures CLOB,
    started_at TIMESTAMP(3) NOT NULL,
    finished_at TIMESTAMP(3),
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_repair_record_order_round UNIQUE (order_id, repair_round)
);

CREATE TABLE IF NOT EXISTS material_request (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    repair_record_id BIGINT NOT NULL,
    requester_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    approver_id BIGINT,
    approved_at TIMESTAMP(3),
    issued_at TIMESTAMP(3),
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS material_request_detail (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    request_id BIGINT NOT NULL,
    material_id BIGINT NOT NULL,
    quantity DECIMAL(12,2) NOT NULL,
    returned_qty DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    consumed_qty DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    issue_unit_price DECIMAL(12,2),
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_material_request_detail_request_material UNIQUE (request_id, material_id)
);

-- M1/M2 只读投影所需的最小表结构
CREATE TABLE IF NOT EXISTS worker_profile (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    on_duty BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS repair_order (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_no VARCHAR(64) NOT NULL,
    reporter_id BIGINT NOT NULL,
    worker_id BIGINT,
    category_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    title VARCHAR(255) NOT NULL,
    priority VARCHAR(20) NOT NULL,
    status VARCHAR(32) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    repair_round INT NOT NULL DEFAULT 1,
    phase_started_at TIMESTAMP(3),
    deadline TIMESTAMP(3),
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);
