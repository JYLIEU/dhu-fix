-- ============================================================================
-- DHU Fix｜M2 工单阶段 SLA 快照（M4-05-D2 / M2-D）
-- 文件：sql/migrations/05_order_phase_sla.sql
-- 执行顺序：01 → 01b → 01c → 01d → 01e → 02 → 03 → 03b → 04 → 05 → 06
--
-- 背景：repair_order.deadline 只保存“当前阶段”的时限，阶段切换后旧值被覆盖，
--      无法回算历史阶段是否达标；发布新 SLA 规则后更无法证明当时依据的规则版本。
-- 处理：每次状态流转在同一事务内关闭上一阶段快照并写入新阶段快照
--      （工单ID、维修轮次、阶段、阶段开始/结束时间、阶段 deadline、规则版本）。
--      本表只追加与关闭，不物理删除，供历史 SLA 达标率统计使用。
-- ============================================================================

SET NAMES utf8mb4;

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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-工单阶段 SLA 快照表';
