-- M1-03B 独立 H2 测试库，资格测试允许部分损坏的逻辑关联。
CREATE TABLE sys_user (id BIGINT PRIMARY KEY, status VARCHAR(16) NOT NULL, display_name VARCHAR(100));
CREATE TABLE sys_role (id BIGINT PRIMARY KEY, role_code VARCHAR(32) NOT NULL UNIQUE);
CREATE TABLE sys_user_role (user_id BIGINT NOT NULL, role_id BIGINT NOT NULL, UNIQUE(user_id, role_id));
CREATE TABLE campus_location (
    id BIGINT PRIMARY KEY, parent_id BIGINT, level INT NOT NULL,
    name VARCHAR(64), x_meter DECIMAL(12,2), y_meter DECIMAL(12,2), status VARCHAR(16) NOT NULL
);
CREATE TABLE fault_category (id BIGINT PRIMARY KEY, name VARCHAR(64), status VARCHAR(16) NOT NULL);
CREATE TABLE worker_profile (
    id BIGINT PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE,
    base_location_id BIGINT,
    on_duty BOOLEAN NOT NULL DEFAULT FALSE,
    capacity INT NOT NULL,
    active_count INT NOT NULL DEFAULT 0,
    last_assigned_at TIMESTAMP(3),
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (capacity >= 0 AND active_count >= 0 AND active_count <= capacity)
);
CREATE TABLE worker_skill (
    worker_id BIGINT NOT NULL, category_id BIGINT NOT NULL, proficiency INT NOT NULL,
    UNIQUE(worker_id,category_id), CHECK (proficiency BETWEEN 0 AND 100)
);
CREATE TABLE worker_area (worker_id BIGINT NOT NULL, location_id BIGINT NOT NULL, UNIQUE(worker_id,location_id));
