-- H2 测试库（MODE=MySQL）专用 M4 扩展脚本：包含 M4 六张表与只读分析所需跨模块最小表。
-- 严禁修改 M3 的 schema-h2.sql；正式 MySQL 8 建表与实验请使用 sql/migrations/04_quality.sql。

CREATE TABLE IF NOT EXISTS repair_acceptance (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id      BIGINT       NOT NULL,
    repair_round  INT          NOT NULL,
    reporter_id   BIGINT       NOT NULL,
    passed        BOOLEAN      NOT NULL,
    reason        VARCHAR(500)     NULL,
    created_at    TIMESTAMP(3) NOT NULL,
    updated_at    TIMESTAMP(3) NOT NULL,
    CONSTRAINT uk_acceptance_order_round UNIQUE (order_id, repair_round),
    CONSTRAINT chk_acceptance_round CHECK (repair_round >= 1),
    CONSTRAINT chk_acceptance_reason_required CHECK (passed = TRUE OR (reason IS NOT NULL AND CHAR_LENGTH(TRIM(reason)) > 0))
);
CREATE INDEX IF NOT EXISTS idx_acceptance_reporter_time ON repair_acceptance (reporter_id, created_at);

CREATE TABLE IF NOT EXISTS repair_evaluation (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id        BIGINT        NOT NULL,
    reporter_id     BIGINT        NOT NULL,
    worker_id       BIGINT        NOT NULL,
    speed_score     INT           NOT NULL,
    attitude_score  INT           NOT NULL,
    quality_score   INT           NOT NULL,
    content         VARCHAR(1000)     NULL,
    created_at      TIMESTAMP(3)  NOT NULL,
    updated_at      TIMESTAMP(3)  NOT NULL,
    CONSTRAINT uk_evaluation_order UNIQUE (order_id),
    CONSTRAINT chk_eval_speed CHECK (speed_score BETWEEN 1 AND 5),
    CONSTRAINT chk_eval_attitude CHECK (attitude_score BETWEEN 1 AND 5),
    CONSTRAINT chk_eval_quality CHECK (quality_score BETWEEN 1 AND 5)
);
CREATE INDEX IF NOT EXISTS idx_evaluation_worker_time ON repair_evaluation (worker_id, created_at);
CREATE INDEX IF NOT EXISTS idx_evaluation_reporter_time ON repair_evaluation (reporter_id, created_at);

CREATE TABLE IF NOT EXISTS notification (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    receiver_id  BIGINT        NOT NULL,
    order_id     BIGINT            NULL,
    event_key    VARCHAR(128)  NOT NULL,
    type         VARCHAR(32)   NOT NULL,
    content      VARCHAR(1000) NOT NULL,
    read_at      TIMESTAMP(3)      NULL,
    created_at   TIMESTAMP(3)  NOT NULL,
    updated_at   TIMESTAMP(3)  NOT NULL,
    CONSTRAINT uk_notification_event_receiver UNIQUE (event_key, receiver_id)
);
CREATE INDEX IF NOT EXISTS idx_notification_receiver_read_time ON notification (receiver_id, read_at, created_at);
CREATE INDEX IF NOT EXISTS idx_notification_order ON notification (order_id);

CREATE TABLE IF NOT EXISTS sla_rule (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    priority        VARCHAR(16)  NOT NULL,
    version         INT          NOT NULL,
    accept_minutes  INT          NOT NULL,
    repair_minutes  INT          NOT NULL,
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP(3) NOT NULL,
    updated_at      TIMESTAMP(3) NOT NULL,
    CONSTRAINT uk_sla_rule_priority_version UNIQUE (priority, version),
    CONSTRAINT chk_sla_accept_minutes CHECK (accept_minutes > 0),
    CONSTRAINT chk_sla_repair_minutes CHECK (repair_minutes > 0),
    CONSTRAINT chk_sla_version CHECK (version >= 1)
);
CREATE INDEX IF NOT EXISTS idx_sla_rule_priority_enabled ON sla_rule (priority, enabled);

CREATE TABLE IF NOT EXISTS sla_event (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id       BIGINT       NOT NULL,
    repair_round   INT          NOT NULL,
    event_key      VARCHAR(128) NOT NULL,
    phase_version  BIGINT       NOT NULL,
    event_type     VARCHAR(32)  NOT NULL,
    status         VARCHAR(32)  NOT NULL,
    retry_count    INT          NOT NULL DEFAULT 0,
    next_retry_at  TIMESTAMP(3)     NULL,
    last_error     VARCHAR(255)     NULL,
    deadline       TIMESTAMP(3) NOT NULL,
    detected_at    TIMESTAMP(3) NOT NULL,
    created_at     TIMESTAMP(3) NOT NULL,
    updated_at     TIMESTAMP(3) NOT NULL,
    CONSTRAINT uk_sla_event_key UNIQUE (event_key),
    CONSTRAINT chk_sla_event_round CHECK (repair_round >= 1),
    CONSTRAINT chk_sla_retry_count CHECK (retry_count >= 0)
);
CREATE INDEX IF NOT EXISTS idx_sla_event_order_round_type ON sla_event (order_id, event_type, status, repair_round);
CREATE INDEX IF NOT EXISTS idx_sla_event_status_detected ON sla_event (status, detected_at);
CREATE INDEX IF NOT EXISTS idx_sla_event_retry_scan ON sla_event (status, next_retry_at);

CREATE TABLE IF NOT EXISTS operation_log (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_user_id  BIGINT            NULL,
    action         VARCHAR(64)   NOT NULL,
    target_type    VARCHAR(32)   NOT NULL,
    target_id      VARCHAR(64)       NULL,
    outcome        VARCHAR(24)   NOT NULL,
    duration_ms    BIGINT        NOT NULL,
    trace_id       VARCHAR(64)   NOT NULL,
    error_type     VARCHAR(128)      NULL,
    summary        VARCHAR(1000)     NULL,
    occurred_at    TIMESTAMP(3)  NOT NULL,
    CONSTRAINT chk_oplog_duration CHECK (duration_ms >= 0)
);
CREATE INDEX IF NOT EXISTS idx_oplog_actor_occurred ON operation_log (actor_user_id, occurred_at);
CREATE INDEX IF NOT EXISTS idx_oplog_trace ON operation_log (trace_id);
CREATE INDEX IF NOT EXISTS idx_oplog_action_occurred ON operation_log (action, occurred_at);

-- 跨模块只读统计所需的补充表与列（M1/M2）
ALTER TABLE repair_order ADD COLUMN IF NOT EXISTS campus_id BIGINT;
ALTER TABLE repair_order ADD COLUMN IF NOT EXISTS sla_rule_version INT NOT NULL DEFAULT 1;

CREATE TABLE IF NOT EXISTS order_attachment (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id     BIGINT      NOT NULL,
    file_id      BIGINT      NOT NULL,
    repair_round INT         NOT NULL DEFAULT 1,
    type         VARCHAR(32) NOT NULL DEFAULT 'REPORT',
    created_at   TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_m4_attachment_order_file_type UNIQUE (order_id, file_id, type)
);

CREATE TABLE IF NOT EXISTS campus_location (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    parent_id  BIGINT      NULL,
    level      INT         NOT NULL,
    name       VARCHAR(64) NOT NULL,
    x_meter    DECIMAL(12, 2) NULL,
    y_meter    DECIMAL(12, 2) NULL,
    status     VARCHAR(16) NOT NULL DEFAULT 'ENABLED'
);

CREATE TABLE IF NOT EXISTS fault_category (
    id     BIGINT AUTO_INCREMENT PRIMARY KEY,
    name   VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ENABLED'
);

CREATE TABLE IF NOT EXISTS dispatch_record (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id       BIGINT      NOT NULL,
    request_id     VARCHAR(64) NOT NULL,
    worker_id      BIGINT          NULL,
    dispatch_mode  VARCHAR(16) NOT NULL,
    outcome        VARCHAR(32) NOT NULL,
    created_at     TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS order_flow (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id      BIGINT      NOT NULL,
    version       BIGINT      NOT NULL,
    repair_round  INT         NOT NULL DEFAULT 1,
    action        VARCHAR(32) NOT NULL,
    from_status   VARCHAR(32)     NULL,
    to_status     VARCHAR(32)     NULL,
    actor_user_id BIGINT          NULL,
    occurred_at   TIMESTAMP(3) NOT NULL,
    CONSTRAINT uk_order_flow_order_version UNIQUE (order_id, version)
);

-- 种子 SLA 规则 v1
INSERT INTO sla_rule (priority, version, accept_minutes, repair_minutes, enabled, created_at, updated_at)
SELECT 'URGENT', 1, 15, 120, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM sla_rule WHERE priority = 'URGENT' AND version = 1);

INSERT INTO sla_rule (priority, version, accept_minutes, repair_minutes, enabled, created_at, updated_at)
SELECT 'HIGH', 1, 60, 480, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM sla_rule WHERE priority = 'HIGH' AND version = 1);

INSERT INTO sla_rule (priority, version, accept_minutes, repair_minutes, enabled, created_at, updated_at)
SELECT 'NORMAL', 1, 240, 2880, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM sla_rule WHERE priority = 'NORMAL' AND version = 1);
