-- =============================================================================
-- DHU-Fix M3 物料与库存基础表（草案 v2）
-- 状态：待 G1 评审，不是已冻结的数据库契约；评审通过前不得视为最终版本。
-- 适用：MySQL 8.0.16+（CHECK 约束自 8.0.16 起实际生效；更低版本会解析但忽略）
-- 责任：M3（维修执行与物料库存）
-- 迁移：追加式管理；本文件已合并后不得修改，任何变更新增后续迁移文件。
-- 范围：仅 material_category / material / stock_record。
--       material_request、material_request_detail、repair_record 属后续阶段，
--       本文件不创建；stock_record.request_detail_id 暂为逻辑外键。
-- =============================================================================

-- =============================================================================
-- 库存成本计价（未冻结，待 G1 确认；当前阶段仅入库，不计算出库成本）
--
-- 方案 A：先进先出（FIFO）
--   入库形成批次层（批次数量、批次单价）；出库按最早未耗尽的批次依次取价。
--   出库 unit_price 由实际消耗批次的加权结果确定；入库调价只影响新批次，
--   不改变已入库批次的成本，因此对后续出库成本的影响是“按批次顺序逐步体现”。
--   缺点：需要批次层数据（通常新增批次表或按流水回放），当前三表范围无法完整表达；
--         并发出库时需要锁定批次层，复杂度较高。
--
-- 方案 B：移动加权平均（Moving Weighted Average）
--   每次入库后重算平均成本：
--     新平均成本 = (原库存数量 × 原平均成本 + 入库数量 × 入库单价)
--                  / (原库存数量 + 入库数量)
--   出库时 unit_price 取“出库时点的当前平均成本”快照。
--   入库调价会改变当前平均成本，从而影响之后所有出库；已出库流水不回算。
--   缺点：需要维护一个平均成本字段（本草案未添加，需 G1 确认后才能进入 material
--         或独立成本表）；并发入库必须锁定同一物料行后再重算。
--
-- 建议（仅建议，不代表已批准）：
--   若必须在现有三表内完成 P0，可暂按“入库时记录参考单价快照、出库成本口径延后”
--   实施；在 M3-04 出库前由 G1 在 FIFO 与移动加权平均之间选定。若优先实现简单、
--   可解释且无需新增业务表，移动加权平均更易落地；若课程要求严格批次成本追溯，
--   则 FIFO 更合适，但需增加批次层数据结构。
--
-- 当前草案的取值口径：
--   material.unit_price        当前参考单价，仅作新建入库的默认值，不参与历史成本反算。
--   stock_record.unit_price    本次变动发生时的单价快照；本阶段入库即记录该快照。
--   出库/退库 unit_price 的确定规则尚未实现、尚未冻结。
-- =============================================================================

-- =============================================================================
-- 库存并发与流水一致性（阶段四由 Service 保证，DDL 无法单独强制）
--   1. 库存更新与 stock_record 插入必须在同一个 @Transactional 事务中。
--   2. 采用行锁或原子条件更新，例如：
--        UPDATE material
--           SET stock_quantity = stock_quantity + #{delta}
--         WHERE id = #{materialId}
--           AND stock_quantity + #{delta} >= 0;
--      并校验受影响行数为 1；为 0 表示库存不足或并发冲突。
--   3. balance_after 必须取同一事务内、上述 UPDATE 之后重新读取的库存余额；
--      由于 UPDATE 已持有行锁，事务提交前其他事务无法修改同一行。
--   4. 任一步失败（库存不足、流水写入失败、约束冲突）整体回滚，库存与流水同时撤销。
--   5. 统一锁顺序遵循设计文档：工单 → 维修记录/领用单 → 物料（按 ID 升序）。
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. 物料分类
-- -----------------------------------------------------------------------------
CREATE TABLE material_category (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键，雪花/自增由全局规范确定',
    name        VARCHAR(64)  NOT NULL                COMMENT '分类名称，唯一',
    status      TINYINT      NOT NULL DEFAULT 1      COMMENT '状态：1启用，0停用；停用不影响历史引用',
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，统一 UTC',
    updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                             ON UPDATE CURRENT_TIMESTAMP(3)         COMMENT '更新时间，统一 UTC',
    PRIMARY KEY (id),
    UNIQUE KEY uk_material_category_name (name),
    KEY idx_material_category_status (status),
    CONSTRAINT chk_material_category_status CHECK (status IN (0, 1))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '物料分类';

-- -----------------------------------------------------------------------------
-- 2. 物料
--    unit_price 是物料的“当前参考单价”，只用于新建单据时的默认取值；
--    历史成本必须读取 stock_record.unit_price，禁止用本字段反算。
--    stock_quantity 只能由库存服务在事务内变更，普通物料编辑接口不得写入。
--
--    索引说明：
--      idx_material_category_id_status (category_id, status)
--          用于“按分类 + 状态”筛选，字段顺序与查询条件一致。
--      idx_material_status (status)
--          用于仅按状态筛选；因复合索引最左列是 category_id，无法覆盖该查询，
--          故单独保留，二者不是重复索引。
-- -----------------------------------------------------------------------------
CREATE TABLE material (
    id              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    sku             VARCHAR(64)   NOT NULL                COMMENT '物料编码，全局唯一',
    category_id     BIGINT        NOT NULL                COMMENT '所属分类，外键 material_category.id',
    name            VARCHAR(128)  NOT NULL                COMMENT '物料名称',
    specification   VARCHAR(128)  NULL                    COMMENT '规格型号，可为空',
    unit            VARCHAR(16)   NOT NULL                COMMENT '计量单位，如 个/米/包',
    unit_price      DECIMAL(12,2) NOT NULL DEFAULT 0.00   COMMENT '当前参考单价（元），不得用于重算历史成本',
    stock_quantity  DECIMAL(12,2) NOT NULL DEFAULT 0.00   COMMENT '当前库存数量，只能经库存事务变更，不得为负',
    safe_stock      DECIMAL(12,2) NOT NULL DEFAULT 0.00   COMMENT '安全库存阈值，用于低库存预警',
    status          TINYINT       NOT NULL DEFAULT 1      COMMENT '状态：1启用，0停用；停用后不得用于新领料',
    created_at      DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，统一 UTC',
    updated_at      DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                  ON UPDATE CURRENT_TIMESTAMP(3)      COMMENT '更新时间，统一 UTC',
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
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '物料基础信息与当前库存余额';

-- -----------------------------------------------------------------------------
-- 3. 库存流水
--    追加式账本：只允许 INSERT，不允许 UPDATE/DELETE 业务数据。
--    unit_price 是本次变动发生时的历史单价快照。
--    quantity_delta 带符号：入库为正、出库为负、退库为正（符号口径待 G1 确认）。
--    balance_after 记录变动后的库存余额，便于逐笔核对。
--
--    幂等键设计（推荐方案，待评审）：
--      设计文档 §7.2 要求 (request_detail_id, movement_type, operation_key) 唯一。
--      MySQL 复合唯一索引对 NULL 不去重：普通入库 request_detail_id 为 NULL 时，
--      重复入库不会被该唯一键拦截。因此增加生成列 request_detail_key，
--      将 NULL 归一化为 0，再对该列建立复合唯一索引，保持原设计语义且补齐 NULL 漏洞。
--      备选方案是 operation_key 全局唯一（实现更简单），但不支持同一出库命令
--      按键复用于多条明细；当前草案不采用全局唯一，改为普通索引供查询。
-- -----------------------------------------------------------------------------
CREATE TABLE stock_record (
    id                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    material_id         BIGINT        NOT NULL                COMMENT '物料，外键 material.id',
    request_detail_id   BIGINT        NULL                    COMMENT '领用明细逻辑外键；普通入库为空，待后续迁移补 FK',
    request_detail_key  BIGINT        GENERATED ALWAYS AS (COALESCE(request_detail_id, 0)) STORED
                                                                COMMENT '领用明细归一化键：NULL 记为 0，仅供唯一约束使用',
    movement_type       VARCHAR(20)   NOT NULL                COMMENT '变动类型草案：INBOUND/OUTBOUND/RETURN，待 G1 确认',
    quantity_delta      DECIMAL(12,2) NOT NULL                COMMENT '变动数量：入库正、出库负、退库正，不得为 0',
    unit_price          DECIMAL(12,2) NOT NULL                COMMENT '本次变动历史单价快照（元）',
    operation_key       VARCHAR(128)  NOT NULL                COMMENT '幂等键；按明细/命令生成，语义待评审',
    operator_id         BIGINT        NOT NULL                COMMENT '操作者 sys_user.id，跨模块逻辑外键，不建物理 FK',
    balance_after       DECIMAL(12,2) NOT NULL                COMMENT '本次变动后的库存余额，不得为负',
    created_at          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '记账时间，统一 UTC',
    updated_at          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                       ON UPDATE CURRENT_TIMESTAMP(3)      COMMENT '仅保持表结构统一；流水写入后业务上禁止更新',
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
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '库存变动流水（追加式账本）';
