-- DHU-FIX M1-B4 dictionary fixtures for the isolated MySQL acceptance database.
-- SAFETY: explicitly selects the dedicated test database; never change this to dhu_fix.
USE dhu_fix_m1_concurrency_test;

SET NAMES utf8mb4;
START TRANSACTION;

-- A marked campus/building/leaf hierarchy. Inserts are idempotent by marker name
-- and parent relationship. No existing rows are deleted or updated.
INSERT INTO campus_location
    (parent_id, level, name, x_meter, y_meter, status, created_at, updated_at)
SELECT NULL, 1, 'M1-B4-测试校区', NULL, NULL, 'ENABLED', UTC_TIMESTAMP(3), UTC_TIMESTAMP(3)
WHERE NOT EXISTS (
    SELECT 1 FROM campus_location
    WHERE level = 1 AND parent_id IS NULL AND name = 'M1-B4-测试校区'
);

SET @m1b4_campus_id := (
    SELECT id FROM campus_location
    WHERE level = 1 AND parent_id IS NULL AND name = 'M1-B4-测试校区'
    ORDER BY id LIMIT 1
);

INSERT INTO campus_location
    (parent_id, level, name, x_meter, y_meter, status, created_at, updated_at)
SELECT @m1b4_campus_id, 2, 'M1-B4-测试楼栋', NULL, NULL, 'ENABLED', UTC_TIMESTAMP(3), UTC_TIMESTAMP(3)
WHERE @m1b4_campus_id IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM campus_location
    WHERE level = 2 AND parent_id = @m1b4_campus_id AND name = 'M1-B4-测试楼栋'
);

SET @m1b4_building_id := (
    SELECT id FROM campus_location
    WHERE level = 2 AND parent_id = @m1b4_campus_id AND name = 'M1-B4-测试楼栋'
    ORDER BY id LIMIT 1
);

INSERT INTO campus_location
    (parent_id, level, name, x_meter, y_meter, status, created_at, updated_at)
SELECT @m1b4_building_id, 3, 'M1-B4-测试房间', NULL, NULL, 'ENABLED', UTC_TIMESTAMP(3), UTC_TIMESTAMP(3)
WHERE @m1b4_building_id IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM campus_location
    WHERE level = 3 AND parent_id = @m1b4_building_id AND name = 'M1-B4-测试房间'
);

INSERT INTO fault_category (name, status, created_at, updated_at)
SELECT 'M1-B4-测试故障类别', 'ENABLED', UTC_TIMESTAMP(3), UTC_TIMESTAMP(3)
WHERE NOT EXISTS (
    SELECT 1 FROM fault_category WHERE name = 'M1-B4-测试故障类别'
);

COMMIT;
