-- 维修子状态新增 COMPLETED 终态：维修员提交完工时写入，用于区分"施工中"与"已完工"。
-- 可重复执行：先按条件删除旧约束，再重建含 COMPLETED 的约束。

SET @constraint_exists := (
    SELECT COUNT(*)
    FROM information_schema.table_constraints
    WHERE table_schema = DATABASE()
      AND table_name = 'repair_record'
      AND constraint_name = 'chk_repair_record_progress'
      AND constraint_type = 'CHECK'
);
SET @drop_sql := IF(@constraint_exists > 0,
    'ALTER TABLE repair_record DROP CHECK chk_repair_record_progress',
    'DO 0');
PREPARE drop_stmt FROM @drop_sql;
EXECUTE drop_stmt;
DEALLOCATE PREPARE drop_stmt;

ALTER TABLE repair_record
    ADD CONSTRAINT chk_repair_record_progress
        CHECK (progress IN ('INSPECTING', 'WAITING_MATERIAL', 'PROCESSING', 'COMPLETED'));

commit;