-- DHU-FIX M1-B4 WORKER test-data verification
-- READ ONLY: this file performs SELECT statements only.
-- Run only after the test data has been prepared in the dedicated B4 test database.

-- 1. Test WORKER accounts must be created through POST /api/admin/workers/accounts.
SELECT
    u.id AS user_id,
    u.username,
    u.display_name,
    u.status,
    GROUP_CONCAT(DISTINCT r.role_code ORDER BY r.role_code) AS role_codes
FROM sys_user u
LEFT JOIN sys_user_role ur ON ur.user_id = u.id
LEFT JOIN sys_role r ON r.id = ur.role_id
WHERE u.username LIKE 'm1b4_worker_%'
GROUP BY u.id, u.username, u.display_name, u.status
ORDER BY u.id;

-- 2. Profiles must be created separately through POST /api/admin/workers.
SELECT
    w.id AS worker_id,
    w.user_id,
    u.username,
    u.display_name,
    u.status AS account_status,
    w.base_location_id,
    b.name AS base_location_name,
    c.name AS campus_name,
    w.on_duty,
    w.capacity,
    w.active_count,
    w.last_assigned_at
FROM worker_profile w
JOIN sys_user u ON u.id = w.user_id
LEFT JOIN campus_location b ON b.id = w.base_location_id AND b.level = 2
LEFT JOIN campus_location c ON c.id = b.parent_id AND c.level = 1
WHERE u.username LIKE 'm1b4_worker_%'
ORDER BY w.id;

-- 3. Skill associations; these must be added through the existing worker-management API.
SELECT
    u.username,
    w.id AS worker_id,
    fc.id AS category_id,
    fc.name AS category_name,
    fc.status AS category_status,
    ws.proficiency
FROM worker_skill ws
JOIN worker_profile w ON w.id = ws.worker_id
JOIN sys_user u ON u.id = w.user_id
LEFT JOIN fault_category fc ON fc.id = ws.category_id
WHERE u.username LIKE 'm1b4_worker_%'
ORDER BY u.username, fc.id;

-- 4. Area associations; these must be added through the existing worker-management API.
SELECT
    u.username,
    w.id AS worker_id,
    ca.id AS location_id,
    ca.name AS location_name,
    ca.level,
    ca.parent_id,
    ca.status
FROM worker_area wa
JOIN worker_profile w ON w.id = wa.worker_id
JOIN sys_user u ON u.id = w.user_id
LEFT JOIN campus_location ca ON ca.id = wa.location_id
WHERE u.username LIKE 'm1b4_worker_%'
ORDER BY u.username, ca.id;

-- 5. Dictionary fixtures created for this test package.
SELECT id, parent_id, level, name, status
FROM campus_location
WHERE name LIKE 'M1-B4-%'
ORDER BY level, parent_id, id;

SELECT id, name, status
FROM fault_category
WHERE name LIKE 'M1-B4-%'
ORDER BY id;

-- 6. Detect test WORKER accounts that do not yet have a profile.
-- This is expected immediately after account creation and before profile creation.
SELECT
    u.id AS user_id,
    u.username,
    u.display_name
FROM sys_user u
JOIN sys_user_role ur ON ur.user_id = u.id
JOIN sys_role r ON r.id = ur.role_id AND r.role_code = 'WORKER'
LEFT JOIN worker_profile w ON w.user_id = u.id
WHERE u.status = 'ENABLED'
  AND u.username LIKE 'm1b4_worker_%'
  AND w.id IS NULL
ORDER BY u.id;
