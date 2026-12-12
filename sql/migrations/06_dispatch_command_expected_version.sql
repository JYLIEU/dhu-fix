-- ============================================================================
-- DHU Fix｜调度命令幂等表补充期望版本（M4-05-D3 / M2-E）
-- 文件：sql/migrations/06_dispatch_command_expected_version.sql
-- 执行顺序：01 → 01b → 01c → 01d → 01e → 02 → 03 → 03b → 04 → 05 → 06
--
-- 背景：dispatch_command 只记录 commandId → 结果，无法判断“同一命令标识、不同参数”
--      的非法重放（例如不同工单或不同期望版本复用同一个 commandId）。
-- 处理：追加 expected_version，重放时与调用参数比对，不一致直接拒绝（409）。
-- ============================================================================

SET NAMES utf8mb4;

ALTER TABLE dispatch_command
    ADD COLUMN expected_version BIGINT NULL COMMENT '首次执行时调用方传入的期望版本' AFTER order_id;
