-- DHU-FIX M1-B4 WORKER test-data precheck
-- READ ONLY: this file performs SELECT statements only.
-- Run against the dedicated B4 test database, never the production database.
-- Do not assume that the selected database is safe: inspect the first result before continuing.

SELECT
    DATABASE() AS current_database,
    @@hostname AS mysql_host,
    @@port AS mysql_port,
    @@server_uuid AS mysql_server_uuid,
    VERSION() AS mysql_version;

-- Required tables and whether they exist in the currently selected database.
SELECT
    required.table_name,
    CASE WHEN actual.table_name IS NULL THEN 'MISSING' ELSE 'PRESENT' END AS table_status
FROM (
    SELECT 'sys_user' AS table_name UNION ALL
    SELECT 'sys_role' UNION ALL
    SELECT 'sys_user_role' UNION ALL
    SELECT 'campus_location' UNION ALL
    SELECT 'fault_category' UNION ALL
    SELECT 'worker_profile' UNION ALL
    SELECT 'worker_skill' UNION ALL
    SELECT 'worker_area'
) required
LEFT JOIN information_schema.tables actual
    ON actual.table_schema = DATABASE()
   AND actual.table_name = required.table_name
ORDER BY required.table_name;

-- Existing administrator: inspect only; do not create or alter this account.
SELECT id, username, display_name, status
FROM sys_user
WHERE username = 'dhu_admin';

-- Required role records: inspect only; migration 01_system.sql seeds these role codes.
SELECT id, role_code, role_name
FROM sys_role
WHERE role_code IN ('SYS_ADMIN', 'WORKER', 'REPORTER')
ORDER BY role_code;

-- Current M1-B4 test-marker data. These queries are read-only.
SELECT id, username, display_name, status
FROM sys_user
WHERE username LIKE 'm1b4_worker_%'
   OR username LIKE 'm1b4_reporter_%'
ORDER BY id;

SELECT
    w.id AS worker_id,
    w.user_id,
    u.username,
    u.display_name,
    u.status AS account_status,
    w.on_duty,
    w.capacity,
    w.active_count,
    w.base_location_id
FROM worker_profile w
JOIN sys_user u ON u.id = w.user_id
WHERE u.username LIKE 'm1b4_worker_%'
ORDER BY w.id;

SELECT id, parent_id, level, name, status
FROM campus_location
WHERE name LIKE 'M1-B4-%'
ORDER BY level, parent_id, id;

SELECT id, name, status
FROM fault_category
WHERE name LIKE 'M1-B4-%'
ORDER BY id;
