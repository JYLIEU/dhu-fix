-- ============================================================================
-- DHU Fix｜M4 MySQL 8 黄金实验种子数据脚本（EXP-M4-04 8单完整闭环数据集）
-- 文件：docs/experiments/M4/mysql8/01_seed_m4_golden_data.sql
-- 前置：已执行 00_init_m4_mysql8_env.sql 与 sql/migrations/04_quality.sql
-- ============================================================================

USE dhu_fix_m4_test;

SET NAMES utf8mb4;
SET time_zone = '+00:00';
START TRANSACTION;
-- Run 02_verify_m4_mysql8_queries.sql on this connection, then ROLLBACK.

-- 按依赖逆序清理，保证脚本可重复执行
DELETE FROM stock_record;
DELETE FROM material_request_detail;
DELETE FROM material_request;
DELETE FROM repair_record;
DELETE FROM repair_evaluation;
DELETE FROM repair_acceptance;
DELETE FROM dispatch_record;
DELETE FROM order_flow;
DELETE FROM repair_order;
DELETE FROM material;
DELETE FROM material_category;
DELETE FROM fault_category;
DELETE FROM campus_location;
DELETE FROM worker_profile;
DELETE FROM sla_rule WHERE version > 1;
UPDATE sla_rule SET enabled = 1 WHERE version = 1;

-- 1. 三级校区层级：校区A(1)->教学楼1(11)->101室(101)；校区B(2)；校区C(3)
INSERT INTO campus_location (id, parent_id, level, name) VALUES
    (1,   NULL, 1, '校区A'),
    (11,  1,    2, '教学楼1'),
    (101, 11,   3, '101室'),
    (2,   NULL, 1, '校区B'),
    (3,   NULL, 1, '校区C');

-- 2. 故障分类与维修档案
INSERT INTO fault_category (id, name) VALUES
    (1, '水电'),
    (2, '空调'),
    (3, '网络');

INSERT INTO worker_profile (id, user_id, on_duty) VALUES
    (101, 3001, 1),
    (102, 3002, 1);

-- 3. 物料主数据（含危险 '=' 公式前缀物料用于测试 CSV 公式注入防护）
INSERT INTO material_category (id, name, status) VALUES (1, '五金', 1);
INSERT INTO material (id, sku, category_id, name, unit, unit_price, stock_quantity, safe_stock, status) VALUES
    (1, 'SKU-1', 1, '阀门', '个', 50.00, 98.00, 5.00, 1),
    (2, 'SKU-2', 1, '=公式测试', '米', 25.00, 97.00, 5.00, 1);

-- 4. 黄金种子工单 O1 ~ O8（全部位于 2026-12-01 ~ 2026-12-07）
INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, campus_id, location_id, title, priority, status, version, repair_round, sla_rule_version, created_at) VALUES
    (1, 'O1', 2001, 101,  1, 1, 101, 'O1-教学楼漏水',   'HIGH',   'COMPLETED',  5, 1, 1, '2026-12-01 02:00:00.000'),
    (2, 'O2', 2001, 101,  1, 1, 1,   'O2-管网渗漏返修', 'HIGH',   'COMPLETED',  8, 2, 1, '2026-12-02 02:00:00.000'),
    (3, 'O3', 2001, 102,  2, 1, 1,   'O3-空调不制冷',   'NORMAL', 'COMPLETED',  4, 1, 1, '2026-12-03 02:00:00.000'),
    (4, 'O4', 2001, 102,  2, 1, 1,   'O4-空调异响',     'HIGH',   'PROCESSING', 3, 1, 1, '2026-12-04 02:00:00.000'),
    (5, 'O5', 2001, NULL, 1, 1, 1,   'O5-报修撤回',     'NORMAL', 'CANCELLED',  2, 1, 1, '2026-12-04 03:00:00.000'),
    (6, 'O6', 2001, NULL, 3, 1, 1,   'O6-无效报修驳回', 'NORMAL', 'REJECTED',   2, 1, 1, '2026-12-05 02:00:00.000'),
    (7, 'O7', 2001, NULL, 2, 2, 2,   'O7-校区B待派单',  'NORMAL', 'TO_ASSIGN',  2, 1, 1, '2026-12-06 02:00:00.000'),
    (8, 'O8', 2001, 101,  1, 2, 2,   'O8-校区B紧急抢修', 'URGENT', 'COMPLETED',  5, 1, 1, '2026-12-07 02:00:00.000');

-- 5. 调度记录（R1 重试去重，R1..R6 共 6 次 AUTO，R3M 为 MANUAL）
INSERT INTO dispatch_record (order_id, request_id, worker_id, dispatch_mode, outcome) VALUES
    (1, 'R1',  101,  'AUTO',   'NO_CANDIDATE'),
    (1, 'R1',  101,  'AUTO',   'ASSIGNED'),
    (2, 'R2',  101,  'AUTO',   'ASSIGNED'),
    (2, 'R3',  101,  'AUTO',   'ASSIGNED'),
    (3, 'R3M', 102,  'MANUAL', 'ASSIGNED'),
    (4, 'R4',  102,  'AUTO',   'ASSIGNED'),
    (7, 'R5',  NULL, 'AUTO',   'NO_CANDIDATE'),
    (8, 'R6',  101,  'AUTO',   'ASSIGNED');

-- 6. 接单耗时流转 (O1:10m, O2-r1:20m, O2-r2:40m, O3:30m, O4:90m超时, O8:15m压线)
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, actor_user_id, occurred_at) VALUES
    (1, 1,  1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED',   9001, '2026-12-01 02:00:00.000'),
    (1, 2,  1, 'ACCEPT', 'ASSIGNED',  'PROCESSING', 3001, '2026-12-01 02:10:00.000'),
    (2, 10, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED',   9001, '2026-12-02 02:00:00.000'),
    (2, 11, 1, 'ACCEPT', 'ASSIGNED',  'PROCESSING', 3001, '2026-12-02 02:20:00.000'),
    (2, 20, 2, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED',   9001, '2026-12-02 05:00:00.000'),
    (2, 21, 2, 'ACCEPT', 'ASSIGNED',  'PROCESSING', 3001, '2026-12-02 05:40:00.000'),
    (3, 30, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED',   9001, '2026-12-03 02:00:00.000'),
    (3, 31, 1, 'ACCEPT', 'ASSIGNED',  'PROCESSING', 3002, '2026-12-03 02:30:00.000'),
    (4, 40, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED',   9001, '2026-12-04 02:00:00.000'),
    (4, 41, 1, 'ACCEPT', 'ASSIGNED',  'PROCESSING', 3002, '2026-12-04 03:30:00.000'),
    (8, 50, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED',   9002, '2026-12-07 02:00:00.000'),
    (8, 51, 1, 'ACCEPT', 'ASSIGNED',  'PROCESSING', 3001, '2026-12-07 02:15:00.000');

-- 7. 维修记录 (O1:120m, O2-r1:60m, O2-r2:180m, O3:100m, O4:未完工, O8:300m超时)
INSERT INTO repair_record (id, order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at) VALUES
    (1, 1, 1, 101, 'PROCESSING', '阀门老化',   '更换阀门',       '2026-12-01 02:10:00.000', '2026-12-01 04:10:00.000'),
    (2, 2, 1, 101, 'PROCESSING', '管线松动',   '初修加固',       '2026-12-02 02:20:00.000', '2026-12-02 03:20:00.000'),
    (3, 2, 2, 101, 'PROCESSING', '垫片破损',   '更换密封并试压', '2026-12-02 05:40:00.000', '2026-12-02 08:40:00.000'),
    (4, 3, 1, 102, 'PROCESSING', '滤网堵塞',   '清洗滤网并复检', '2026-12-03 02:30:00.000', '2026-12-03 04:10:00.000'),
    (5, 4, 1, 102, 'PROCESSING', '风机轴承响', '拆机排查中',     '2026-12-04 03:30:00.000', NULL),
    (6, 8, 1, 101, 'PROCESSING', '主闸跳闸',   '更换空开并复测', '2026-12-07 02:15:00.000', '2026-12-07 07:15:00.000');

-- 8. 物料领用与库存流水（O1 净成本 100.00，O2 净成本 75.00）
INSERT INTO material_request (id, repair_record_id, requester_id, status, approver_id, approved_at, issued_at) VALUES
    (1, 1, 3001, 'ISSUED', 9001, '2026-12-01 02:20:00.000', '2026-12-01 02:30:00.000'),
    (2, 2, 3001, 'ISSUED', 9001, '2026-12-02 02:30:00.000', '2026-12-02 02:40:00.000');

INSERT INTO material_request_detail (id, request_id, material_id, quantity, returned_qty, consumed_qty, issue_unit_price) VALUES
    (1, 1, 1, 2.00, 0.00, 2.00, 50.00),
    (2, 2, 2, 4.00, 1.00, 3.00, 25.00);

INSERT INTO stock_record (material_id, request_detail_id, movement_type, quantity_delta, unit_price, operation_key, operator_id, balance_after, created_at) VALUES
    (1, NULL, 'INBOUND',  100.00, 50.00, 'seed-in-1',  9001, 100.00, '2026-12-01 01:00:00.000'),
    (2, NULL, 'INBOUND',  100.00, 25.00, 'seed-in-2',  9001, 100.00, '2026-12-01 01:00:00.000'),
    (1, 1,    'OUTBOUND',  -2.00, 50.00, 'seed-out-1', 9001,  98.00, '2026-12-01 02:30:00.000'),
    (2, 2,    'OUTBOUND',  -4.00, 25.00, 'seed-out-2', 9001,  96.00, '2026-12-02 02:40:00.000'),
    (2, 2,    'RETURN',     1.00, 25.00, 'seed-ret-2', 9001,  97.00, '2026-12-02 03:10:00.000');

-- 9. 验收记录与服务评价（O3 未评不阻塞关闭）
INSERT INTO repair_acceptance (order_id, repair_round, reporter_id, passed, reason, created_at, updated_at) VALUES
    (1, 1, 2001, 1, '已修复',     '2026-12-01 04:20:00.000', '2026-12-01 04:20:00.000'),
    (2, 1, 2001, 0, '接口仍渗水', '2026-12-02 03:40:00.000', '2026-12-02 03:40:00.000'),
    (2, 2, 2001, 1, '复测无渗水', '2026-12-02 09:00:00.000', '2026-12-02 09:00:00.000'),
    (3, 1, 2001, 1, '制冷恢复',   '2026-12-03 04:20:00.000', '2026-12-03 04:20:00.000'),
    (8, 1, 2001, 1, '供电恢复',   '2026-12-07 07:30:00.000', '2026-12-07 07:30:00.000');

INSERT INTO repair_evaluation (order_id, reporter_id, worker_id, speed_score, attitude_score, quality_score, content, created_at, updated_at) VALUES
    (1, 2001, 101, 5, 5, 5, '响应迅速，一次修好', '2026-12-01 04:30:00.000', '2026-12-01 04:30:00.000'),
    (2, 2001, 101, 4, 4, 4, '返修后处理妥当',   '2026-12-02 09:10:00.000', '2026-12-02 09:10:00.000'),
    (8, 2001, 101, 3, 3, 3, '紧急处理耗时略长', '2026-12-07 07:45:00.000', '2026-12-07 07:45:00.000');
