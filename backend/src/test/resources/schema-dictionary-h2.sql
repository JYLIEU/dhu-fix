-- M1 独立查询测试结构。允许插入损坏的层级和状态，以验证查询拒绝非法数据。
CREATE TABLE campus_location (
    id BIGINT PRIMARY KEY,
    parent_id BIGINT,
    level INT,
    name VARCHAR(64),
    x_meter DECIMAL(12, 2),
    y_meter DECIMAL(12, 2),
    status VARCHAR(16),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP
);
CREATE TABLE fault_category (
    id BIGINT PRIMARY KEY,
    name VARCHAR(64),
    status VARCHAR(16),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP
);
