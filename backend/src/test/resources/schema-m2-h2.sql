-- H2 测试库：M2 在 M3 基线 schema-h2.sql 之上的增量扩展。
-- 仅追加，不修改 M3 已有的 repair_order 最小定义，避免影响 M3 既有测试。
ALTER TABLE repair_order ADD COLUMN IF NOT EXISTS description TEXT;
ALTER TABLE repair_order ADD COLUMN IF NOT EXISTS campus_id BIGINT;
ALTER TABLE repair_order ADD COLUMN IF NOT EXISTS sla_rule_version BIGINT;
ALTER TABLE repair_order ADD COLUMN IF NOT EXISTS consecutive_timeout_reassigns INT NOT NULL DEFAULT 0;
ALTER TABLE repair_order ADD COLUMN IF NOT EXISTS request_key VARCHAR(64);
ALTER TABLE repair_order ADD COLUMN IF NOT EXISTS review_reason VARCHAR(500);
ALTER TABLE repair_order ADD COLUMN IF NOT EXISTS cancel_reason VARCHAR(500);
ALTER TABLE repair_order ADD COLUMN IF NOT EXISTS completed_at TIMESTAMP(3);
ALTER TABLE repair_order ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE UNIQUE INDEX IF NOT EXISTS uk_order_no ON repair_order (order_no);
CREATE UNIQUE INDEX IF NOT EXISTS uk_order_reporter_request ON repair_order (reporter_id, request_key);
CREATE INDEX IF NOT EXISTS idx_order_status_deadline ON repair_order (status, deadline);
CREATE INDEX IF NOT EXISTS idx_order_worker_status ON repair_order (worker_id, status);

CREATE TABLE IF NOT EXISTS order_flow (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    version BIGINT NOT NULL,
    repair_round INT NOT NULL,
    action VARCHAR(32) NOT NULL,
    from_status VARCHAR(32),
    to_status VARCHAR(32),
    campus_id BIGINT,
    actor_user_id BIGINT,
    old_worker_id BIGINT,
    new_worker_id BIGINT,
    reason VARCHAR(500),
    occurred_at TIMESTAMP(3) NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_flow_order_id ON order_flow (order_id, id);
CREATE INDEX IF NOT EXISTS idx_flow_occurred ON order_flow (occurred_at);

CREATE TABLE IF NOT EXISTS order_attachment (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    file_id BIGINT NOT NULL,
    repair_round INT NOT NULL DEFAULT 1,
    type VARCHAR(32) NOT NULL DEFAULT 'REPORT',
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_attachment_order_file_type UNIQUE (order_id, file_id, type)
);

CREATE TABLE IF NOT EXISTS dispatch_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    request_id VARCHAR(128),
    dispatch_mode VARCHAR(16) NOT NULL DEFAULT 'AUTO',
    strategy VARCHAR(32),
    weights_version VARCHAR(32),
    candidate_count INT NOT NULL DEFAULT 0,
    worker_id BIGINT,
    score_detail TEXT,
    outcome VARCHAR(32) NOT NULL,
    operator_user_id BIGINT,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS dispatch_config (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    strategy VARCHAR(32) NOT NULL DEFAULT 'WEIGHTED',
    weight_distance DECIMAL(5,4) NOT NULL DEFAULT 0.3000,
    weight_load DECIMAL(5,4) NOT NULL DEFAULT 0.4000,
    weight_skill DECIMAL(5,4) NOT NULL DEFAULT 0.2000,
    weight_quality DECIMAL(5,4) NOT NULL DEFAULT 0.1000,
    urgent_weight_distance DECIMAL(5,4) NOT NULL DEFAULT 0.6000,
    urgent_weight_load DECIMAL(5,4) NOT NULL DEFAULT 0.2000,
    urgent_weight_skill DECIMAL(5,4) NOT NULL DEFAULT 0.1500,
    urgent_weight_quality DECIMAL(5,4) NOT NULL DEFAULT 0.0500,
    version BIGINT NOT NULL DEFAULT 1,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS dispatch_command (
    command_id VARCHAR(128) PRIMARY KEY,
    order_id BIGINT NOT NULL,
    expected_version BIGINT,
    outcome VARCHAR(32) NOT NULL,
    result_worker_id BIGINT,
    result_version BIGINT,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- M1 权威目录关系表：M2 调度候选人筛选依赖技能与服务区域关系
CREATE TABLE IF NOT EXISTS worker_skill (
    worker_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    proficiency INT NOT NULL,
    UNIQUE (worker_id, category_id)
);

CREATE TABLE IF NOT EXISTS worker_area (
    worker_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    UNIQUE (worker_id, location_id)
);

-- 管理员校区授权：通知补偿与校区范围查询依赖
CREATE TABLE IF NOT EXISTS sys_user_campus (
    user_id BIGINT NOT NULL,
    campus_id BIGINT NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (user_id, campus_id)
);

-- 阶段 SLA 快照（05_order_phase_sla.sql 的 H2 对应结构）
CREATE TABLE IF NOT EXISTS order_phase_sla (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    repair_round INT NOT NULL,
    phase VARCHAR(32) NOT NULL,
    phase_started_at TIMESTAMP(3) NOT NULL,
    phase_ended_at TIMESTAMP(3),
    deadline TIMESTAMP(3),
    rule_version BIGINT,
    created_at TIMESTAMP(3) NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_phase_sla_order ON order_phase_sla (order_id, id);

-- 维修人员技能/区域/容量投影（M1 权威表，此处仅为 M2 调度测试提供最小可查询结构）
ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS category_id BIGINT;
ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS location_id BIGINT;
ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS capacity INT NOT NULL DEFAULT 5;
ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS active_count INT NOT NULL DEFAULT 0;
ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS proficiency INT NOT NULL DEFAULT 80;
ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS last_assigned_at TIMESTAMP(3);
-- M1 权威目录适配器读取的基础位置与审计时间列
ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS base_location_id BIGINT;
ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP;
