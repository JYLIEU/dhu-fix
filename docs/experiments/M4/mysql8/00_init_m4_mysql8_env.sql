-- ============================================================================
-- DHU Fix｜M4 MySQL 8 独立正式实验环境初始化脚本
-- 文件：docs/experiments/M4/mysql8/00_init_m4_mysql8_env.sql
-- 说明：
--   1. 创建隔离实验库 dhu_fix_m4_test（utf8mb4 / utf8mb4_0900_ai_ci，UTC 时区）
--   2. 创建 M3 表（与 sql/migrations/03_inventory.sql、03b_maintenance.sql 对齐）
--      以及 M1/M2 只读分析所需最小前置表（待全组冻结 schema.sql 后由总迁移脚本统一接管）
--   3. 随后需执行 sql/migrations/04_quality.sql 创建 M4 六张核心表
-- ============================================================================

CREATE DATABASE IF NOT EXISTS dhu_fix_m4_test
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE dhu_fix_m4_test;

SET NAMES utf8mb4;
SET time_zone = '+00:00';

-- ----------------------------------------------------------------------------
-- M1 / M2 只读分析最小前置表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS campus_location (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    parent_id  BIGINT           NULL,
    level      INT          NOT NULL,
    name       VARCHAR(64)  NOT NULL,
    PRIMARY KEY (id),
    KEY idx_campus_location_parent (parent_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M1-校区楼宇房间层级表（实验前置）';

CREATE TABLE IF NOT EXISTS fault_category (
    id    BIGINT      NOT NULL AUTO_INCREMENT,
    name  VARCHAR(64) NOT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M1-故障类型字典表（实验前置）';

CREATE TABLE IF NOT EXISTS worker_profile (
    id       BIGINT     NOT NULL AUTO_INCREMENT,
    user_id  BIGINT     NOT NULL,
    on_duty  TINYINT(1) NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    KEY idx_worker_profile_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M1-维修人员档案表（实验前置）';

CREATE TABLE IF NOT EXISTS repair_order (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    order_no          VARCHAR(64)  NOT NULL,
    reporter_id       BIGINT       NOT NULL,
    worker_id         BIGINT           NULL,
    category_id       BIGINT       NOT NULL,
    campus_id         BIGINT           NULL,
    location_id       BIGINT       NOT NULL,
    title             VARCHAR(255) NOT NULL,
    priority          VARCHAR(20)  NOT NULL,
    status            VARCHAR(32)  NOT NULL,
    version           BIGINT       NOT NULL DEFAULT 0,
    repair_round      INT          NOT NULL DEFAULT 1,
    sla_rule_version  INT          NOT NULL DEFAULT 1,
    phase_started_at  DATETIME(3)      NULL,
    deadline          DATETIME(3)      NULL,
    created_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_repair_order_created (created_at),
    KEY idx_repair_order_campus (campus_id),
    KEY idx_repair_order_location (location_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-报修工单表（实验前置）';

CREATE TABLE IF NOT EXISTS order_attachment (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    order_id     BIGINT      NOT NULL,
    file_id      BIGINT      NOT NULL,
    repair_round INT         NOT NULL DEFAULT 1,
    type         VARCHAR(32) NOT NULL DEFAULT 'REPORT',
    created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_attachment_order_file_type (order_id, file_id, type),
    KEY idx_attachment_order_round (order_id, repair_round)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-工单附件关联表（实验前置）';

CREATE TABLE IF NOT EXISTS dispatch_record (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    order_id       BIGINT      NOT NULL,
    request_id     VARCHAR(64) NOT NULL,
    worker_id      BIGINT          NULL,
    dispatch_mode  VARCHAR(16) NOT NULL,
    outcome        VARCHAR(32) NOT NULL,
    created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_dispatch_order (order_id),
    KEY idx_dispatch_req (request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-调度记录表（实验前置）';

CREATE TABLE IF NOT EXISTS order_flow (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    order_id       BIGINT      NOT NULL,
    version        BIGINT      NOT NULL,
    repair_round   INT         NOT NULL DEFAULT 1,
    action         VARCHAR(32) NOT NULL,
    from_status    VARCHAR(32)     NULL,
    to_status      VARCHAR(32)     NULL,
    actor_user_id  BIGINT          NULL,
    occurred_at    DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_flow_order_version (order_id, version),
    KEY idx_order_flow_occurred (occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-工单流转记录表（实验前置）';

CREATE TABLE IF NOT EXISTS order_phase_sla (
    id               BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    order_id         BIGINT      NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id）',
    repair_round     INT         NOT NULL COMMENT '维修轮次，与 repair_order.repair_round 对应',
    phase            VARCHAR(32) NOT NULL COMMENT '阶段：REVIEW/DISPATCH/ACCEPT/REPAIR/ACCEPTANCE/REWORK',
    phase_started_at DATETIME(3) NOT NULL COMMENT '阶段开始时间（UTC）',
    phase_ended_at   DATETIME(3)     NULL COMMENT '阶段结束时间（UTC）；NULL 表示仍在进行',
    deadline         DATETIME(3)     NULL COMMENT '进入阶段时按当时 SLA 规则计算的截止时间（UTC）',
    rule_version     BIGINT          NULL COMMENT '计算 deadline 时使用的 SLA 规则版本号',
    created_at       DATETIME(3) NOT NULL COMMENT '写入时间（UTC）',
    PRIMARY KEY (id),
    KEY idx_phase_sla_order (order_id, id),
    KEY idx_phase_sla_order_round (order_id, repair_round, phase),
    KEY idx_phase_sla_open (order_id, phase_ended_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-工单阶段 SLA 快照表（与 05_order_phase_sla.sql 对齐）';

-- ----------------------------------------------------------------------------
-- M3 物料与维修表（严格对齐 03_inventory.sql 与 03b_maintenance.sql）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS material_category (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    name        VARCHAR(64)  NOT NULL,
    status      TINYINT      NOT NULL DEFAULT 1,
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_material_category_name (name),
    KEY idx_material_category_status (status),
    CONSTRAINT chk_material_category_status CHECK (status IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M3-物料分类';

CREATE TABLE IF NOT EXISTS material (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    sku             VARCHAR(64)   NOT NULL,
    category_id     BIGINT        NOT NULL,
    name            VARCHAR(128)  NOT NULL,
    specification   VARCHAR(128)  NULL,
    unit            VARCHAR(16)   NOT NULL,
    unit_price      DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    stock_quantity  DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    safe_stock      DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    status          TINYINT       NOT NULL DEFAULT 1,
    created_at      DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_material_sku (sku),
    KEY idx_material_category_id_status (category_id, status),
    KEY idx_material_status (status),
    CONSTRAINT fk_material_category FOREIGN KEY (category_id)
        REFERENCES material_category (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_material_unit_price CHECK (unit_price >= 0),
    CONSTRAINT chk_material_stock_quantity CHECK (stock_quantity >= 0),
    CONSTRAINT chk_material_safe_stock CHECK (safe_stock >= 0),
    CONSTRAINT chk_material_status CHECK (status IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M3-物料基础信息';

CREATE TABLE IF NOT EXISTS stock_record (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    material_id         BIGINT        NOT NULL,
    request_detail_id   BIGINT        NULL,
    request_detail_key  BIGINT        GENERATED ALWAYS AS (COALESCE(request_detail_id, 0)) STORED,
    movement_type       VARCHAR(20)   NOT NULL,
    quantity_delta      DECIMAL(12,2) NOT NULL,
    unit_price          DECIMAL(12,2) NOT NULL,
    operation_key       VARCHAR(128)  NOT NULL,
    operator_id         BIGINT        NOT NULL,
    balance_after       DECIMAL(12,2) NOT NULL,
    created_at          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_stock_record_detail_movement_key (request_detail_key, movement_type, operation_key),
    KEY idx_stock_record_operation_key (operation_key),
    KEY idx_stock_record_material_created (material_id, created_at),
    KEY idx_stock_record_request_detail (request_detail_id),
    KEY idx_stock_record_operator_created (operator_id, created_at),
    CONSTRAINT fk_stock_record_material FOREIGN KEY (material_id)
        REFERENCES material (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_stock_record_movement_type CHECK (movement_type IN ('INBOUND', 'OUTBOUND', 'RETURN')),
    CONSTRAINT chk_stock_record_delta_nonzero CHECK (quantity_delta <> 0),
    CONSTRAINT chk_stock_record_balance CHECK (balance_after >= 0),
    CONSTRAINT chk_stock_record_unit_price CHECK (unit_price >= 0),
    CONSTRAINT chk_stock_record_sign CHECK (
        (movement_type = 'INBOUND' AND quantity_delta > 0)
        OR (movement_type = 'OUTBOUND' AND quantity_delta < 0)
        OR (movement_type = 'RETURN' AND quantity_delta > 0)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M3-库存变动流水';

CREATE TABLE IF NOT EXISTS repair_record (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    order_id     BIGINT       NOT NULL,
    repair_round INT          NOT NULL,
    worker_id    BIGINT       NOT NULL,
    progress     VARCHAR(20)  NOT NULL DEFAULT 'INSPECTING',
    diagnosis    VARCHAR(500) NULL,
    measures     TEXT         NULL,
    started_at   DATETIME(3)  NOT NULL,
    finished_at  DATETIME(3)  NULL,
    created_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_repair_record_order_round (order_id, repair_round),
    KEY idx_repair_record_worker_started (worker_id, started_at),
    KEY idx_repair_record_order (order_id),
    CONSTRAINT chk_repair_record_round CHECK (repair_round >= 1),
    CONSTRAINT chk_repair_record_progress CHECK (progress IN ('INSPECTING', 'WAITING_MATERIAL', 'PROCESSING'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M3-维修记录';

CREATE TABLE IF NOT EXISTS material_request (
    id               BIGINT      NOT NULL AUTO_INCREMENT,
    repair_record_id BIGINT      NOT NULL,
    requester_id     BIGINT      NOT NULL,
    status           VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    approver_id      BIGINT      NULL,
    approved_at      DATETIME(3) NULL,
    issued_at        DATETIME(3) NULL,
    created_at       DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at       DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_material_request_record_status (repair_record_id, status),
    KEY idx_material_request_requester_created (requester_id, created_at),
    CONSTRAINT fk_material_request_record FOREIGN KEY (repair_record_id)
        REFERENCES repair_record (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_material_request_status CHECK (
        status IN ('PENDING', 'APPROVED', 'ISSUED', 'REJECTED', 'CANCELLED')
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M3-物料领用单';

CREATE TABLE IF NOT EXISTS material_request_detail (
    id               BIGINT        NOT NULL AUTO_INCREMENT,
    request_id       BIGINT        NOT NULL,
    material_id      BIGINT        NOT NULL,
    quantity         DECIMAL(12,2) NOT NULL,
    returned_qty     DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    consumed_qty     DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    issue_unit_price DECIMAL(12,2) NULL,
    created_at       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_material_request_detail_request_material (request_id, material_id),
    KEY idx_material_request_detail_material (material_id),
    CONSTRAINT fk_material_request_detail_request FOREIGN KEY (request_id)
        REFERENCES material_request (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_material_request_detail_material FOREIGN KEY (material_id)
        REFERENCES material (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_material_request_detail_quantity CHECK (quantity > 0),
    CONSTRAINT chk_material_request_detail_returned CHECK (returned_qty >= 0 AND returned_qty <= quantity),
    CONSTRAINT chk_material_request_detail_consumed CHECK (consumed_qty >= 0),
    CONSTRAINT chk_material_request_detail_net CHECK (consumed_qty + returned_qty <= quantity),
    CONSTRAINT chk_material_request_detail_price CHECK (issue_unit_price IS NULL OR issue_unit_price >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M3-物料领用明细';
