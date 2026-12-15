-- =============================================================================
-- DHU-Fix M3 维修记录与物料领用表（草案 v1）
-- 状态：待 G1 评审，不是已冻结的数据库契约。
-- 责任：M3（维修执行与物料库存）
-- 迁移：追加式管理；合并后不得修改，任何变更新增后续迁移文件。
-- 前置：03_inventory.sql 已创建 material_category / material / stock_record。
-- 范围：repair_record / material_request / material_request_detail。
-- 跨模块：order_id、worker_id、requester_id、approver_id 均为逻辑外键，不建物理 FK；
--         工单状态仍由 M2 统一写入，M3 只读取并提交维修事实。
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. 维修记录
--    每轮维修唯一一条记录；返修产生新轮次，不覆盖历史。
--    progress 是维修记录子状态，不增加工单主状态。
--    finished_at 为提交维修结果时间，不含待验收时间。
-- -----------------------------------------------------------------------------
CREATE TABLE repair_record (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    order_id     BIGINT       NOT NULL                COMMENT '工单 repair_order.id，跨模块逻辑外键',
    repair_round INT          NOT NULL                COMMENT '维修轮次，首次分配为1，重派/返修递增',
    worker_id    BIGINT       NOT NULL                COMMENT '维修人员 worker_profile.id，不是用户ID',
    progress     VARCHAR(20)  NOT NULL DEFAULT 'INSPECTING'
                                                      COMMENT '维修子状态：INSPECTING/WAITING_MATERIAL/PROCESSING',
    diagnosis    VARCHAR(500) NULL                    COMMENT '故障原因/诊断',
    measures     TEXT         NULL                    COMMENT '维修措施',
    started_at   DATETIME(3)  NOT NULL                COMMENT '本轮接单时间',
    finished_at  DATETIME(3)  NULL                    COMMENT '提交维修结果时间；未提交为空',
    created_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，统一 UTC',
    updated_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                              ON UPDATE CURRENT_TIMESTAMP(3)         COMMENT '更新时间，统一 UTC',
    PRIMARY KEY (id),
    UNIQUE KEY uk_repair_record_order_round (order_id, repair_round),
    KEY idx_repair_record_worker_started (worker_id, started_at),
    KEY idx_repair_record_order (order_id),
    CONSTRAINT chk_repair_record_round CHECK (repair_round >= 1),
    CONSTRAINT chk_repair_record_progress CHECK (progress IN ('INSPECTING', 'WAITING_MATERIAL', 'PROCESSING', 'COMPLETED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '维修记录（按工单轮次唯一）';

-- -----------------------------------------------------------------------------
-- 2. 物料领用单
--    状态：PENDING → APPROVED → ISSUED；审批仅许可，确认出库才扣库存。
--    部分/全部退库后状态仍为 ISSUED，以明细 returned_qty 反映退库数量。
-- -----------------------------------------------------------------------------
CREATE TABLE material_request (
    id               BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    repair_record_id BIGINT      NOT NULL                COMMENT '维修记录 repair_record.id',
    requester_id     BIGINT      NOT NULL                COMMENT '申请人 sys_user.id，跨模块逻辑外键',
    status           VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                                                         COMMENT '状态：PENDING/APPROVED/ISSUED/REJECTED/CANCELLED',
    approver_id      BIGINT      NULL                    COMMENT '审批人 sys_user.id；未审批为空',
    approved_at      DATETIME(3) NULL                    COMMENT '审批通过时间；驳回时为空',
    issued_at        DATETIME(3) NULL                    COMMENT '确认出库时间；未出库为空',
    created_at       DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，统一 UTC',
    updated_at       DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                 ON UPDATE CURRENT_TIMESTAMP(3)         COMMENT '更新时间，统一 UTC',
    PRIMARY KEY (id),
    KEY idx_material_request_record_status (repair_record_id, status),
    KEY idx_material_request_requester_created (requester_id, created_at),
    CONSTRAINT fk_material_request_record FOREIGN KEY (repair_record_id)
        REFERENCES repair_record (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_material_request_status CHECK (
        status IN ('PENDING', 'APPROVED', 'ISSUED', 'REJECTED', 'CANCELLED')
    )
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '物料领用单';

-- -----------------------------------------------------------------------------
-- 3. 物料领用明细
--    quantity        申请领用数量
--    returned_qty    已退库数量，0 ≤ returned_qty ≤ quantity
--    consumed_qty    净消耗数量 = quantity - returned_qty；出库时写入，退库后更新
--    issue_unit_price 出库时点单价快照；未出库为空，退库成本沿用该历史单价
-- -----------------------------------------------------------------------------
CREATE TABLE material_request_detail (
    id               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    request_id       BIGINT        NOT NULL                COMMENT '领用单 material_request.id',
    material_id      BIGINT        NOT NULL                COMMENT '物料 material.id',
    quantity         DECIMAL(12,2) NOT NULL                COMMENT '申请领用数量，必须大于0',
    returned_qty     DECIMAL(12,2) NOT NULL DEFAULT 0.00   COMMENT '已退库数量',
    consumed_qty     DECIMAL(12,2) NOT NULL DEFAULT 0.00   COMMENT '净消耗数量 = quantity - returned_qty',
    issue_unit_price DECIMAL(12,2) NULL                    COMMENT '出库时点单价快照（元），未出库为空',
    created_at       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，统一 UTC',
    updated_at       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                   ON UPDATE CURRENT_TIMESTAMP(3)         COMMENT '更新时间，统一 UTC',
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
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '物料领用明细';
