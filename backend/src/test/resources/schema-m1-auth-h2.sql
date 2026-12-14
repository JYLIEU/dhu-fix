-- 仅供 M1 认证集成测试使用，不执行项目迁移或初始化真实数据库。
-- H2 不支持 MySQL UTC_TIMESTAMP(3)，仅在测试库注册对应时间函数。
CREATE ALIAS UTC_TIMESTAMP FOR "com.dhu.fix.security.AuthIntegrationTest.utcTimestamp";
CREATE TABLE sys_user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    status VARCHAR(16) NOT NULL,
    auth_version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(3) NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL
);
CREATE TABLE sys_role (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    role_code VARCHAR(32) NOT NULL UNIQUE,
    role_name VARCHAR(64) NOT NULL
);
CREATE TABLE sys_user_role (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    UNIQUE (user_id, role_id)
);

-- Authentication and management operations use the M4 audit writer.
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
