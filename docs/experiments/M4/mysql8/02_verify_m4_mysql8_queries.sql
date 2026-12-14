-- ============================================================================
-- DHU Fix｜M4 MySQL 8 黄金数据集直接 SQL 核对脚本（EXP-M4-04）
-- 文件：docs/experiments/M4/mysql8/02_verify_m4_mysql8_queries.sql
-- ============================================================================

USE dhu_fix_m4_test;

SET NAMES utf8mb4;
SET time_zone = '+00:00';

SELECT DATABASE() AS test_schema, VERSION() AS mysql_version, @@time_zone AS session_tz, @@sql_mode AS sql_mode;

SHOW TABLES;

SELECT priority, version, accept_minutes, repair_minutes, enabled
FROM sla_rule
ORDER BY priority, version;

-- 1. 全局概览基础聚合（预期：total=8, completed=4, valid=6, accepted=4, rework=1, star=4.00, eval=3）
SELECT
    COUNT(o.id) AS total_orders,
    COALESCE(SUM(CASE WHEN o.status IN ('SUBMITTED', 'UNDER_REVIEW', 'TO_ASSIGN', 'ASSIGNED') THEN 1 ELSE 0 END), 0) AS pending_orders,
    COALESCE(SUM(CASE WHEN o.status = 'PROCESSING' THEN 1 ELSE 0 END), 0) AS processing_orders,
    COALESCE(SUM(CASE WHEN o.status = 'TO_ACCEPT' THEN 1 ELSE 0 END), 0) AS to_accept_orders,
    COALESCE(SUM(CASE WHEN o.status = 'REWORK' THEN 1 ELSE 0 END), 0) AS rework_orders,
    COALESCE(SUM(CASE WHEN o.status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completed_orders,
    COALESCE(SUM(CASE WHEN o.status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelled_orders,
    COALESCE(SUM(CASE WHEN o.status = 'REJECTED' THEN 1 ELSE 0 END), 0) AS rejected_orders,
    COALESCE(SUM(CASE WHEN o.status NOT IN ('CANCELLED', 'REJECTED') THEN 1 ELSE 0 END), 0) AS valid_orders,
    ROUND(COALESCE(SUM(CASE WHEN o.status = 'COMPLETED' THEN 1 ELSE 0 END), 0) * 100.0 /
          NULLIF(COALESCE(SUM(CASE WHEN o.status NOT IN ('CANCELLED', 'REJECTED') THEN 1 ELSE 0 END), 0), 0), 2) AS completion_rate,
    COUNT(DISTINCT acc_agg.order_id) AS accepted_order_count,
    COUNT(DISTINCT CASE WHEN acc_agg.has_rework = 1 THEN acc_agg.order_id END) AS rework_order_count,
    ROUND(COUNT(DISTINCT CASE WHEN acc_agg.has_rework = 1 THEN acc_agg.order_id END) * 100.0 /
          NULLIF(COUNT(DISTINCT acc_agg.order_id), 0), 2) AS rework_rate,
    ROUND(AVG(ev_agg.order_star), 2) AS avg_satisfaction_star,
    COUNT(ev_agg.order_id) AS evaluation_count
FROM repair_order o
LEFT JOIN (
    SELECT ra.order_id, MAX(CASE WHEN ra.passed = 0 THEN 1 ELSE 0 END) AS has_rework
    FROM repair_acceptance ra
    GROUP BY ra.order_id
) acc_agg ON acc_agg.order_id = o.id
LEFT JOIN (
    SELECT re.order_id, (re.speed_score + re.attitude_score + re.quality_score) / 3.0 AS order_star
    FROM repair_evaluation re
) ev_agg ON ev_agg.order_id = o.id
WHERE o.created_at >= '2026-11-30 16:00:00.000'
  AND o.created_at < '2026-12-07 16:00:00.000';

-- 2. 自动派单成功率（预期：total=6, success=5, rate=83.33）
SELECT
    COUNT(DISTINCT dr.request_id) AS total_requests,
    COUNT(DISTINCT CASE WHEN dr.outcome = 'ASSIGNED' THEN dr.request_id END) AS success_requests,
    ROUND(COUNT(DISTINCT CASE WHEN dr.outcome = 'ASSIGNED' THEN dr.request_id END) * 100.0 /
          NULLIF(COUNT(DISTINCT dr.request_id), 0), 2) AS auto_dispatch_success_rate
FROM dispatch_record dr
INNER JOIN repair_order o ON o.id = dr.order_id
WHERE dr.dispatch_mode = 'AUTO';

-- 3. 接单耗时 & 维修耗时 & 汇总 SLA 达标率（预期：accept=34.17m (5/6), repair=152.00m (4/5), sla=81.82% (9/11)）
SELECT
    acc.finished_phase_count AS accept_phases,
    ROUND(acc.avg_duration_seconds / 60.0, 2) AS avg_accept_minutes,
    acc.compliant_phase_count AS accept_compliant,
    rep.finished_phase_count AS repair_phases,
    ROUND(rep.avg_duration_seconds / 60.0, 2) AS avg_repair_minutes,
    rep.compliant_phase_count AS repair_compliant,
    ROUND((acc.compliant_phase_count + rep.compliant_phase_count) * 100.0 /
          NULLIF(acc.finished_phase_count + rep.finished_phase_count, 0), 2) AS sla_compliance_rate
FROM (
    SELECT
        COUNT(accept_phase.order_id) AS finished_phase_count,
        AVG(accept_phase.duration_sec) AS avg_duration_seconds,
        COALESCE(SUM(CASE WHEN accept_phase.duration_sec <= (sr.accept_minutes * 60) THEN 1 ELSE 0 END), 0) AS compliant_phase_count
    FROM (
        SELECT
            f_assign.order_id,
            f_assign.repair_round,
            TIMESTAMPDIFF(SECOND, MAX(f_assign.occurred_at), MIN(f_accept.occurred_at)) AS duration_sec
        FROM order_flow f_assign
        INNER JOIN order_flow f_accept
            ON f_accept.order_id = f_assign.order_id
           AND f_accept.repair_round = f_assign.repair_round
           AND f_accept.action = 'ACCEPT'
        WHERE f_assign.action IN ('ASSIGN', 'CLAIM')
          AND f_accept.occurred_at >= f_assign.occurred_at
        GROUP BY f_assign.order_id, f_assign.repair_round
    ) accept_phase
    INNER JOIN repair_order o ON o.id = accept_phase.order_id
    INNER JOIN sla_rule sr ON sr.priority = o.priority AND sr.version = o.sla_rule_version
) acc
CROSS JOIN (
    SELECT
        COUNT(rr.id) AS finished_phase_count,
        AVG(TIMESTAMPDIFF(SECOND, rr.started_at, rr.finished_at)) AS avg_duration_seconds,
        COALESCE(SUM(CASE WHEN TIMESTAMPDIFF(SECOND, rr.started_at, rr.finished_at) <= (sr.repair_minutes * 60) THEN 1 ELSE 0 END), 0) AS compliant_phase_count
    FROM repair_record rr
    INNER JOIN repair_order o ON o.id = rr.order_id
    INNER JOIN sla_rule sr ON sr.priority = o.priority AND sr.version = o.sla_rule_version
    WHERE rr.finished_at IS NOT NULL
) rep;

-- 4. 净材料成本与 M3 流水净额对照（预期：175.00）
SELECT
    COALESCE(SUM((mrd.quantity - mrd.returned_qty) * mrd.issue_unit_price), 0.00) AS analytics_net_cost,
    (SELECT COALESCE(SUM(-sr.quantity_delta * sr.unit_price), 0.00)
     FROM stock_record sr
     WHERE sr.movement_type IN ('OUTBOUND', 'RETURN')) AS stock_ledger_net_cost
FROM material_request_detail mrd
INNER JOIN material_request mr ON mr.id = mrd.request_id
WHERE mr.status = 'ISSUED'
  AND mrd.issue_unit_price IS NOT NULL;

-- 5. 故障类型分布（预期：水电=4 (50.00%), 空调=3 (37.50%), 网络=1 (12.50%)）
SELECT
    fc.id AS category_id,
    fc.name AS category_name,
    COUNT(o.id) AS order_count,
    ROUND(COUNT(o.id) * 100.0 / 8, 2) AS ratio_percent
FROM repair_order o
INNER JOIN fault_category fc ON fc.id = o.category_id
GROUP BY fc.id, fc.name
ORDER BY order_count DESC, fc.id ASC;

-- 6. 校区 A 子集（严格按工单保存的 campus_id 快照统计）与校区 C 零分母边界
SELECT
    campus.id AS root_campus_id,
    COUNT(o.id) AS total_orders,
    COALESCE(SUM(CASE WHEN o.status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completed_orders,
    COALESCE(SUM(CASE WHEN o.status NOT IN ('CANCELLED', 'REJECTED') THEN 1 ELSE 0 END), 0) AS valid_orders,
    ROUND(COALESCE(SUM(CASE WHEN o.status = 'COMPLETED' THEN 1 ELSE 0 END), 0) * 100.0 /
          NULLIF(COALESCE(SUM(CASE WHEN o.status NOT IN ('CANCELLED', 'REJECTED') THEN 1 ELSE 0 END), 0), 0), 2) AS completion_rate
FROM campus_location campus
LEFT JOIN repair_order o ON o.campus_id = campus.id
WHERE campus.id IN (1, 3)
GROUP BY campus.id
ORDER BY root_campus_id;
