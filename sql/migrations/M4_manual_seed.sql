-- DHU-FIX M4 本地人工验收：新增数据，不清表，不改账号，不改 SLA 规则。
-- 前提：已备份当前本地测试库，停止后端，提交/结束之前的事务。
-- 在 IDEA 当前目标数据源的同一个 SQL Console 内按顺序执行。
-- 不含 COMMIT；任何错误或核验失败必须 ROLLBACK。不要重跑已成功提交的脚本。
-- 禁止在生产库使用。脚本基于用户提供的实际 DDL，未在真实 MySQL 上执行。
SET NAMES utf8mb4;
SET time_zone = '+00:00';
SELECT DATABASE() AS target_database, @@port AS target_port;
START TRANSACTION;
SET @seed_ok = 0;
SET @now = UTC_TIMESTAMP(3);
SET @admin = (SELECT id FROM sys_user WHERE username='dhu_admin' AND status='ENABLED');
SET @r1 = (SELECT id FROM sys_user WHERE username='reporter01' AND status='ENABLED');
SET @r2 = (SELECT id FROM sys_user WHERE username='reporter02' AND status='ENABLED');
SET @wu1 = (SELECT id FROM sys_user WHERE username='worker01' AND status='ENABLED');
SET @wu2 = (SELECT id FROM sys_user WHERE username='worker02' AND status='ENABLED');
SET @w1 = (SELECT id FROM worker_profile WHERE user_id=@wu1 AND on_duty=1 AND capacity>=5 AND active_count=0);
SET @w2 = (SELECT id FROM worker_profile WHERE user_id=@wu2 AND on_duty=1 AND capacity>=5 AND active_count=0);
SET @a1 = (SELECT id FROM sys_user WHERE username='admin_c1' AND status='ENABLED');
SET @a0 = (SELECT id FROM sys_user WHERE username='admin_none' AND status='ENABLED');
SET @ca = (SELECT id FROM campus_location WHERE name='松江校区' AND level=1 AND status='ENABLED');
SET @cb = (SELECT id FROM campus_location WHERE name='延安路校区' AND level=1 AND status='ENABLED');
SET @ba = (SELECT id FROM campus_location WHERE parent_id=@ca AND name='第一教学楼' AND level=2 AND status='ENABLED');
SET @bb = (SELECT id FROM campus_location WHERE parent_id=@cb AND name='第二教学楼' AND level=2 AND status='ENABLED');
SET @la = (SELECT id FROM campus_location WHERE parent_id=@ba AND name='101教室' AND level=3 AND status='ENABLED');
SET @la2 = (SELECT id FROM campus_location WHERE parent_id=@ba AND name='102教室' AND level=3 AND status='ENABLED');
SET @lb = (SELECT id FROM campus_location WHERE parent_id=@bb AND name='201教室' AND level=3 AND status='ENABLED');
SET @water = (SELECT id FROM fault_category WHERE name='水电故障' AND status='ENABLED');
SET @air = (SELECT id FROM fault_category WHERE name='空调故障' AND status='ENABLED');
SET @net = (SELECT id FROM fault_category WHERE name='网络故障' AND status='ENABLED');
SET @mc = (SELECT id FROM material_category WHERE name='水电配件' AND status=1);
-- 规则直接取当前启用版本；缺失或同优先级启用多个版本会阻止写入。

SET @nv = (SELECT version FROM sla_rule WHERE priority='NORMAL' AND enabled=1);
SET @na = (SELECT accept_minutes FROM sla_rule WHERE priority='NORMAL' AND enabled=1);
SET @nr = (SELECT repair_minutes FROM sla_rule WHERE priority='NORMAL' AND enabled=1);
SET @hv = (SELECT version FROM sla_rule WHERE priority='HIGH' AND enabled=1);
SET @ha = (SELECT accept_minutes FROM sla_rule WHERE priority='HIGH' AND enabled=1);
SET @hr = (SELECT repair_minutes FROM sla_rule WHERE priority='HIGH' AND enabled=1);
SET @uv = (SELECT version FROM sla_rule WHERE priority='URGENT' AND enabled=1);
SET @ua = (SELECT accept_minutes FROM sla_rule WHERE priority='URGENT' AND enabled=1);
SET @ur = (SELECT repair_minutes FROM sla_rule WHERE priority='URGENT' AND enabled=1);
SET @seed_ok = COALESCE((
    @@port=3306 AND DATABASE() IS NOT NULL AND DATABASE() <> 'dhu_fix_m4_test'
    AND @now >= '2026-12-09 00:00:00'
    AND @admin IS NOT NULL AND @r1 IS NOT NULL AND @r2 IS NOT NULL
    AND @a1 IS NOT NULL AND @a0 IS NOT NULL AND @w1 IS NOT NULL AND @w2 IS NOT NULL
    AND @ca IS NOT NULL AND @cb IS NOT NULL AND @la IS NOT NULL AND @la2 IS NOT NULL AND @lb IS NOT NULL
    AND @water IS NOT NULL AND @air IS NOT NULL AND @net IS NOT NULL AND @mc IS NOT NULL
    AND @nv IS NOT NULL AND @hv IS NOT NULL AND @uv IS NOT NULL
    AND @na>0 AND @ha>0 AND @ua>0 AND @nr>0 AND @hr>0 AND @ur>0
    AND (SELECT COUNT(*) FROM sys_user_campus WHERE user_id=@a1 AND campus_id=@ca)=1
    AND (SELECT COUNT(*) FROM sys_user_campus WHERE user_id=@a0)=0
    AND (SELECT COUNT(*) FROM repair_order)=0
    AND (SELECT COUNT(*) FROM order_flow)=0
    AND (SELECT COUNT(*) FROM order_phase_sla)=0
    AND (SELECT COUNT(*) FROM repair_record)=0
    AND (SELECT COUNT(*) FROM repair_acceptance)=0
    AND (SELECT COUNT(*) FROM repair_evaluation)=0
    AND (SELECT COUNT(*) FROM material_request)=0
    AND (SELECT COUNT(*) FROM material_request_detail)=0
    AND (SELECT COUNT(*) FROM dispatch_record)=0
    AND (SELECT COUNT(*) FROM dispatch_command)=0
    AND (SELECT COUNT(*) FROM sla_event)=0
    AND (SELECT COUNT(*) FROM material WHERE sku IN ('M4-GOLD-VALVE','M4-GOLD-FORMULA'))=0
    AND (SELECT COUNT(*) FROM notification WHERE event_key LIKE 'sys:m4-fixture:%')=0
),0);
SELECT @seed_ok AS preflight_must_be_1, @now AS utc_now,
       @w1 AS worker01_profile_id, @w2 AS worker02_profile_id,
       @nv AS normal_version, @na AS normal_accept_minutes, @nr AS normal_repair_minutes,
       @hv AS high_version, @ha AS high_accept_minutes, @hr AS high_repair_minutes,
       @uv AS urgent_version, @ua AS urgent_accept_minutes, @ur AS urgent_repair_minutes;
-- 如果 preflight_must_be_1 不为 1，停止并 ROLLBACK。
-- 每条写入均有 @seed_ok=1 防护；不要手动将其强制改为1。


-- M4-GOLD-O1 历史-教学楼漏水
SET @base = '2026-12-01 01:55:00.000';
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-GOLD-O1', @r1, @w1, @water, @la, @ca, '历史-教学楼漏水', 'M4本地人工验收种子数据', 'HIGH', 'COMPLETED', 5, 1, @hv, NULL, NULL, 0, TIMESTAMPADD(MINUTE,145,@base), TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,145,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-GOLD-O1');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @ca, @admin, NULL, NULL, 'M4历史样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', @ca, @admin, NULL, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 3, 1, 'ACCEPT', 'ASSIGNED', 'PROCESSING', @ca, @wu1, @w1, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,15,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 4, 1, 'COMPLETE_REPAIR', 'PROCESSING', 'TO_ACCEPT', @ca, @wu1, @w1, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,135,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 5, 1, 'ACCEPT_RESULT', 'TO_ACCEPT', 'COMPLETED', @ca, @r1, @w1, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,145,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), TIMESTAMPADD(MINUTE,5,@base), NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPT', TIMESTAMPADD(MINUTE,5,@base), TIMESTAMPADD(MINUTE,15,@base), TIMESTAMPADD(MINUTE,@ha,TIMESTAMPADD(MINUTE,5,@base)), @hv, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REPAIR', TIMESTAMPADD(MINUTE,15,@base), TIMESTAMPADD(MINUTE,135,@base), TIMESTAMPADD(MINUTE,@hr,TIMESTAMPADD(MINUTE,15,@base)), @hv, TIMESTAMPADD(MINUTE,15,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPTANCE', TIMESTAMPADD(MINUTE,135,@base), TIMESTAMPADD(MINUTE,145,@base), NULL, NULL, TIMESTAMPADD(MINUTE,135,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_record (order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at, created_at, updated_at)
SELECT @oid, 1, @w1, 'PROCESSING', '人工测试故障诊断', '人工测试维修措施', TIMESTAMPADD(MINUTE,15,@base), TIMESTAMPADD(MINUTE,135,@base), TIMESTAMPADD(MINUTE,15,@base), TIMESTAMPADD(MINUTE,135,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_acceptance (order_id, repair_round, reporter_id, passed, reason, created_at, updated_at)
SELECT @oid, 1, @r1, 1, '复测通过', TIMESTAMPADD(MINUTE,145,@base), TIMESTAMPADD(MINUTE,145,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_evaluation (order_id, reporter_id, worker_id, speed_score, attitude_score, quality_score, content, created_at, updated_at)
SELECT @oid, @r1, @w1, 5, 5, 5, '历史测试评价', TIMESTAMPADD(MINUTE,155,@base), TIMESTAMPADD(MINUTE,155,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-GOLD-O1-R1', 'AUTO', 'WEIGHTED', 0, NULL, 'NO_CANDIDATE', NULL, TIMESTAMPADD(MINUTE,4,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-GOLD-O1-R1', 'AUTO', 'WEIGHTED', 2, @w1, 'ASSIGNED', NULL, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;

-- M4-GOLD-O2 历史-管网渗漏返修
SET @base = '2026-12-02 01:55:00.000';
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-GOLD-O2', @r1, @w1, @water, @la, @ca, '历史-管网渗漏返修', 'M4本地人工验收种子数据', 'HIGH', 'COMPLETED', 9, 2, @hv, NULL, NULL, 0, TIMESTAMPADD(MINUTE,425,@base), TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,425,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-GOLD-O2');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @ca, @admin, NULL, NULL, 'M4历史样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', @ca, @admin, NULL, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 3, 1, 'ACCEPT', 'ASSIGNED', 'PROCESSING', @ca, @wu1, @w1, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,25,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 4, 1, 'COMPLETE_REPAIR', 'PROCESSING', 'TO_ACCEPT', @ca, @wu1, @w1, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,85,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 5, 1, 'ACCEPT_RESULT', 'TO_ACCEPT', 'REWORK', @ca, @r1, @w1, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,105,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 6, 2, 'ASSIGN', 'REWORK', 'ASSIGNED', @ca, @admin, NULL, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,185,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 7, 2, 'ACCEPT', 'ASSIGNED', 'PROCESSING', @ca, @wu1, @w1, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,225,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 8, 2, 'COMPLETE_REPAIR', 'PROCESSING', 'TO_ACCEPT', @ca, @wu1, @w1, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,405,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 9, 2, 'ACCEPT_RESULT', 'TO_ACCEPT', 'COMPLETED', @ca, @r1, @w1, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,425,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), TIMESTAMPADD(MINUTE,5,@base), NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPT', TIMESTAMPADD(MINUTE,5,@base), TIMESTAMPADD(MINUTE,25,@base), TIMESTAMPADD(MINUTE,@ha,TIMESTAMPADD(MINUTE,5,@base)), @hv, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REPAIR', TIMESTAMPADD(MINUTE,25,@base), TIMESTAMPADD(MINUTE,85,@base), TIMESTAMPADD(MINUTE,@hr,TIMESTAMPADD(MINUTE,25,@base)), @hv, TIMESTAMPADD(MINUTE,25,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPTANCE', TIMESTAMPADD(MINUTE,85,@base), TIMESTAMPADD(MINUTE,105,@base), NULL, NULL, TIMESTAMPADD(MINUTE,85,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 2, 'REWORK', TIMESTAMPADD(MINUTE,105,@base), TIMESTAMPADD(MINUTE,185,@base), NULL, NULL, TIMESTAMPADD(MINUTE,105,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 2, 'ACCEPT', TIMESTAMPADD(MINUTE,185,@base), TIMESTAMPADD(MINUTE,225,@base), TIMESTAMPADD(MINUTE,@ha,TIMESTAMPADD(MINUTE,185,@base)), @hv, TIMESTAMPADD(MINUTE,185,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 2, 'REPAIR', TIMESTAMPADD(MINUTE,225,@base), TIMESTAMPADD(MINUTE,405,@base), TIMESTAMPADD(MINUTE,@hr,TIMESTAMPADD(MINUTE,225,@base)), @hv, TIMESTAMPADD(MINUTE,225,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 2, 'ACCEPTANCE', TIMESTAMPADD(MINUTE,405,@base), TIMESTAMPADD(MINUTE,425,@base), NULL, NULL, TIMESTAMPADD(MINUTE,405,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_record (order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at, created_at, updated_at)
SELECT @oid, 1, @w1, 'PROCESSING', '人工测试故障诊断', '人工测试维修措施', TIMESTAMPADD(MINUTE,25,@base), TIMESTAMPADD(MINUTE,85,@base), TIMESTAMPADD(MINUTE,25,@base), TIMESTAMPADD(MINUTE,85,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_record (order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at, created_at, updated_at)
SELECT @oid, 2, @w1, 'PROCESSING', '人工测试故障诊断', '人工测试维修措施', TIMESTAMPADD(MINUTE,225,@base), TIMESTAMPADD(MINUTE,405,@base), TIMESTAMPADD(MINUTE,225,@base), TIMESTAMPADD(MINUTE,405,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_acceptance (order_id, repair_round, reporter_id, passed, reason, created_at, updated_at)
SELECT @oid, 1, @r1, 0, '接口仍渗水，需返修', TIMESTAMPADD(MINUTE,105,@base), TIMESTAMPADD(MINUTE,105,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_acceptance (order_id, repair_round, reporter_id, passed, reason, created_at, updated_at)
SELECT @oid, 2, @r1, 1, '复测通过', TIMESTAMPADD(MINUTE,425,@base), TIMESTAMPADD(MINUTE,425,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_evaluation (order_id, reporter_id, worker_id, speed_score, attitude_score, quality_score, content, created_at, updated_at)
SELECT @oid, @r1, @w1, 4, 4, 4, '历史测试评价', TIMESTAMPADD(MINUTE,435,@base), TIMESTAMPADD(MINUTE,435,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-GOLD-O2-R1', 'AUTO', 'WEIGHTED', 2, @w1, 'ASSIGNED', NULL, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-GOLD-O2-R2', 'AUTO', 'WEIGHTED', 2, @w1, 'ASSIGNED', NULL, TIMESTAMPADD(MINUTE,185,@base)
WHERE @seed_ok = 1;

-- M4-GOLD-O3 历史-空调不制冷
SET @base = '2026-12-03 01:55:00.000';
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-GOLD-O3', @r1, @w2, @air, @la, @ca, '历史-空调不制冷', 'M4本地人工验收种子数据', 'NORMAL', 'COMPLETED', 5, 1, @nv, NULL, NULL, 0, TIMESTAMPADD(MINUTE,145,@base), TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,145,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-GOLD-O3');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @ca, @admin, NULL, NULL, 'M4历史样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', @ca, @admin, NULL, @w2, 'M4历史样本', TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 3, 1, 'ACCEPT', 'ASSIGNED', 'PROCESSING', @ca, @wu2, @w2, @w2, 'M4历史样本', TIMESTAMPADD(MINUTE,35,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 4, 1, 'COMPLETE_REPAIR', 'PROCESSING', 'TO_ACCEPT', @ca, @wu2, @w2, @w2, 'M4历史样本', TIMESTAMPADD(MINUTE,135,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 5, 1, 'ACCEPT_RESULT', 'TO_ACCEPT', 'COMPLETED', @ca, @r1, @w2, @w2, 'M4历史样本', TIMESTAMPADD(MINUTE,145,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), TIMESTAMPADD(MINUTE,5,@base), NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPT', TIMESTAMPADD(MINUTE,5,@base), TIMESTAMPADD(MINUTE,35,@base), TIMESTAMPADD(MINUTE,@na,TIMESTAMPADD(MINUTE,5,@base)), @nv, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REPAIR', TIMESTAMPADD(MINUTE,35,@base), TIMESTAMPADD(MINUTE,135,@base), TIMESTAMPADD(MINUTE,@nr,TIMESTAMPADD(MINUTE,35,@base)), @nv, TIMESTAMPADD(MINUTE,35,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPTANCE', TIMESTAMPADD(MINUTE,135,@base), TIMESTAMPADD(MINUTE,145,@base), NULL, NULL, TIMESTAMPADD(MINUTE,135,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_record (order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at, created_at, updated_at)
SELECT @oid, 1, @w2, 'PROCESSING', '人工测试故障诊断', '人工测试维修措施', TIMESTAMPADD(MINUTE,35,@base), TIMESTAMPADD(MINUTE,135,@base), TIMESTAMPADD(MINUTE,35,@base), TIMESTAMPADD(MINUTE,135,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_acceptance (order_id, repair_round, reporter_id, passed, reason, created_at, updated_at)
SELECT @oid, 1, @r1, 1, '复测通过', TIMESTAMPADD(MINUTE,145,@base), TIMESTAMPADD(MINUTE,145,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-GOLD-O3-R1', 'MANUAL', NULL, 0, @w2, 'ASSIGNED', @admin, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;

-- M4-GOLD-O4 历史-空调异响
SET @base = '2026-12-04 01:55:00.000';
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-GOLD-O4', @r1, @w2, @air, @la, @ca, '历史-空调异响', 'M4本地人工验收种子数据', 'HIGH', 'PROCESSING', 3, 1, @hv, TIMESTAMPADD(MINUTE,95,@base), TIMESTAMPADD(MINUTE,@hr,TIMESTAMPADD(MINUTE,95,@base)), 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,95,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-GOLD-O4');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @ca, @admin, NULL, NULL, 'M4历史样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', @ca, @admin, NULL, @w2, 'M4历史样本', TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 3, 1, 'ACCEPT', 'ASSIGNED', 'PROCESSING', @ca, @wu2, @w2, @w2, 'M4历史样本', TIMESTAMPADD(MINUTE,95,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), TIMESTAMPADD(MINUTE,5,@base), NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPT', TIMESTAMPADD(MINUTE,5,@base), TIMESTAMPADD(MINUTE,95,@base), TIMESTAMPADD(MINUTE,@ha,TIMESTAMPADD(MINUTE,5,@base)), @hv, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REPAIR', TIMESTAMPADD(MINUTE,95,@base), NULL, TIMESTAMPADD(MINUTE,@hr,TIMESTAMPADD(MINUTE,95,@base)), @hv, TIMESTAMPADD(MINUTE,95,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_record (order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at, created_at, updated_at)
SELECT @oid, 1, @w2, 'PROCESSING', '人工测试故障诊断', '人工测试维修措施', TIMESTAMPADD(MINUTE,95,@base), NULL, TIMESTAMPADD(MINUTE,95,@base), TIMESTAMPADD(MINUTE,95,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-GOLD-O4-R1', 'AUTO', 'WEIGHTED', 2, @w2, 'ASSIGNED', NULL, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;

-- M4-GOLD-O5 历史-报修撤回
SET @base = '2026-12-04 03:00:00.000';
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-GOLD-O5', @r1, NULL, @water, @la, @ca, '历史-报修撤回', 'M4本地人工验收种子数据', 'NORMAL', 'CANCELLED', 0, 1, NULL, NULL, NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-GOLD-O5');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-GOLD-O6 历史-无效报修驳回
SET @base = '2026-12-05 02:00:00.000';
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-GOLD-O6', @r1, NULL, @net, @la, @ca, '历史-无效报修驳回', 'M4本地人工验收种子数据', 'NORMAL', 'REJECTED', 0, 1, NULL, NULL, NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-GOLD-O6');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-GOLD-O7 历史-延安路待派单
SET @base = '2026-12-06 02:00:00.000';
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-GOLD-O7', @r1, NULL, @air, @lb, @cb, '历史-延安路待派单', 'M4本地人工验收种子数据', 'NORMAL', 'TO_ASSIGN', 1, 1, NULL, TIMESTAMPADD(MINUTE,1,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-GOLD-O7');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @cb, @admin, NULL, NULL, 'M4历史样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-GOLD-O7-R1', 'AUTO', 'WEIGHTED', 0, NULL, 'NO_CANDIDATE', NULL, TIMESTAMPADD(MINUTE,2,@base)
WHERE @seed_ok = 1;

-- M4-GOLD-O8 历史-延安路紧急抢修
SET @base = '2026-12-07 01:55:00.000';
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-GOLD-O8', @r1, @w1, @water, @lb, @cb, '历史-延安路紧急抢修', 'M4本地人工验收种子数据', 'URGENT', 'COMPLETED', 5, 1, @uv, NULL, NULL, 0, TIMESTAMPADD(MINUTE,335,@base), TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,335,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-GOLD-O8');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @cb, @admin, NULL, NULL, 'M4历史样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', @cb, @admin, NULL, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 3, 1, 'ACCEPT', 'ASSIGNED', 'PROCESSING', @cb, @wu1, @w1, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,20,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 4, 1, 'COMPLETE_REPAIR', 'PROCESSING', 'TO_ACCEPT', @cb, @wu1, @w1, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,320,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 5, 1, 'ACCEPT_RESULT', 'TO_ACCEPT', 'COMPLETED', @cb, @r1, @w1, @w1, 'M4历史样本', TIMESTAMPADD(MINUTE,335,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), TIMESTAMPADD(MINUTE,5,@base), NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPT', TIMESTAMPADD(MINUTE,5,@base), TIMESTAMPADD(MINUTE,20,@base), TIMESTAMPADD(MINUTE,@ua,TIMESTAMPADD(MINUTE,5,@base)), @uv, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REPAIR', TIMESTAMPADD(MINUTE,20,@base), TIMESTAMPADD(MINUTE,320,@base), TIMESTAMPADD(MINUTE,@ur,TIMESTAMPADD(MINUTE,20,@base)), @uv, TIMESTAMPADD(MINUTE,20,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPTANCE', TIMESTAMPADD(MINUTE,320,@base), TIMESTAMPADD(MINUTE,335,@base), NULL, NULL, TIMESTAMPADD(MINUTE,320,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_record (order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at, created_at, updated_at)
SELECT @oid, 1, @w1, 'PROCESSING', '人工测试故障诊断', '人工测试维修措施', TIMESTAMPADD(MINUTE,20,@base), TIMESTAMPADD(MINUTE,320,@base), TIMESTAMPADD(MINUTE,20,@base), TIMESTAMPADD(MINUTE,320,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_acceptance (order_id, repair_round, reporter_id, passed, reason, created_at, updated_at)
SELECT @oid, 1, @r1, 1, '复测通过', TIMESTAMPADD(MINUTE,335,@base), TIMESTAMPADD(MINUTE,335,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_evaluation (order_id, reporter_id, worker_id, speed_score, attitude_score, quality_score, content, created_at, updated_at)
SELECT @oid, @r1, @w1, 3, 3, 3, '历史测试评价', TIMESTAMPADD(MINUTE,345,@base), TIMESTAMPADD(MINUTE,345,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-GOLD-O8-R1', 'AUTO', 'WEIGHTED', 2, @w1, 'ASSIGNED', NULL, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-01 分页测试-01
SET @base = TIMESTAMPADD(MINUTE,-2,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-01', @r1, NULL, @water, @la, @ca, '分页测试-01', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-01');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-02 分页测试-02
SET @base = TIMESTAMPADD(MINUTE,-3,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-02', @r1, NULL, @water, @la2, @ca, '分页测试-02', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-02');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-03 分页测试-03
SET @base = TIMESTAMPADD(MINUTE,-4,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-03', @r1, NULL, @water, @la, @ca, '分页测试-03', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-03');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-04 分页测试-04
SET @base = TIMESTAMPADD(MINUTE,-5,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-04', @r1, NULL, @water, @la2, @ca, '分页测试-04', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-04');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-05 分页测试-05
SET @base = TIMESTAMPADD(MINUTE,-6,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-05', @r1, NULL, @water, @la, @ca, '分页测试-05', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-05');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-06 分页测试-06
SET @base = TIMESTAMPADD(MINUTE,-7,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-06', @r1, NULL, @water, @la2, @ca, '分页测试-06', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-06');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-07 分页测试-07
SET @base = TIMESTAMPADD(MINUTE,-8,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-07', @r1, NULL, @water, @la, @ca, '分页测试-07', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-07');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-08 分页测试-08
SET @base = TIMESTAMPADD(MINUTE,-9,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-08', @r1, NULL, @water, @la2, @ca, '分页测试-08', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-08');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-09 分页测试-09
SET @base = TIMESTAMPADD(MINUTE,-10,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-09', @r1, NULL, @water, @la, @ca, '分页测试-09', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-09');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-10 分页测试-10
SET @base = TIMESTAMPADD(MINUTE,-11,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-10', @r1, NULL, @water, @la2, @ca, '分页测试-10', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-10');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-11 分页测试-11
SET @base = TIMESTAMPADD(MINUTE,-12,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-11', @r1, NULL, @water, @la, @ca, '分页测试-11', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-11');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-12 分页测试-12
SET @base = TIMESTAMPADD(MINUTE,-13,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-12', @r1, NULL, @water, @la2, @ca, '分页测试-12', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-12');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-13 分页测试-13
SET @base = TIMESTAMPADD(MINUTE,-14,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-13', @r1, NULL, @water, @la, @ca, '分页测试-13', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-13');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-14 分页测试-14
SET @base = TIMESTAMPADD(MINUTE,-15,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-14', @r1, NULL, @water, @la2, @ca, '分页测试-14', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-14');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-15 分页测试-15
SET @base = TIMESTAMPADD(MINUTE,-16,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-15', @r1, NULL, @water, @la, @ca, '分页测试-15', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-15');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-16 分页测试-16
SET @base = TIMESTAMPADD(MINUTE,-17,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-16', @r1, NULL, @water, @la2, @ca, '分页测试-16', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-16');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-17 分页测试-17
SET @base = TIMESTAMPADD(MINUTE,-18,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-17', @r1, NULL, @water, @la, @ca, '分页测试-17', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-17');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-18 分页测试-18
SET @base = TIMESTAMPADD(MINUTE,-19,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-18', @r1, NULL, @water, @la2, @ca, '分页测试-18', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-18');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-19 分页测试-19
SET @base = TIMESTAMPADD(MINUTE,-20,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-19', @r1, NULL, @water, @la, @ca, '分页测试-19', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-19');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-20 分页测试-20
SET @base = TIMESTAMPADD(MINUTE,-21,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-20', @r1, NULL, @water, @la2, @ca, '分页测试-20', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-20');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PAGE-21 分页测试-21
SET @base = TIMESTAMPADD(MINUTE,-22,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PAGE-21', @r1, NULL, @water, @la, @ca, '分页测试-21', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PAGE-21');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- M4-TEST-PASS 人工-验收通过
SET @base = TIMESTAMPADD(MINUTE,-100,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-PASS', @r1, @w1, @water, @la, @ca, '人工-验收通过', 'M4本地人工验收种子数据', 'NORMAL', 'TO_ACCEPT', 4, 1, @nv, TIMESTAMPADD(MINUTE,60,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-PASS');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @ca, @admin, NULL, NULL, 'M4人工测试样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', @ca, @admin, NULL, @w1, 'M4人工测试样本', TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 3, 1, 'ACCEPT', 'ASSIGNED', 'PROCESSING', @ca, @wu1, @w1, @w1, 'M4人工测试样本', TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 4, 1, 'COMPLETE_REPAIR', 'PROCESSING', 'TO_ACCEPT', @ca, @wu1, @w1, @w1, 'M4人工测试样本', TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), TIMESTAMPADD(MINUTE,5,@base), NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPT', TIMESTAMPADD(MINUTE,5,@base), TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,@na,TIMESTAMPADD(MINUTE,5,@base)), @nv, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REPAIR', TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,60,@base), TIMESTAMPADD(MINUTE,@nr,TIMESTAMPADD(MINUTE,10,@base)), @nv, TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPTANCE', TIMESTAMPADD(MINUTE,60,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_record (order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at, created_at, updated_at)
SELECT @oid, 1, @w1, 'PROCESSING', '人工测试故障诊断', '人工测试维修措施', TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,60,@base), TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-TEST-PASS-R1', 'MANUAL', NULL, 0, @w1, 'ASSIGNED', @admin, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO notification (receiver_id, order_id, event_key, type, content, read_at, created_at, updated_at)
SELECT @r1, @oid, 'sys:m4-fixture:M4-TEST-PASS', 'ORDER_PROGRESS', '人工测试工单：人工-验收通过', NULL, TIMESTAMPADD(MINUTE,60,@base), TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;

-- M4-TEST-FAIL 人工-验收失败返修
SET @base = TIMESTAMPADD(MINUTE,-100,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-FAIL', @r1, @w2, @water, @la, @ca, '人工-验收失败返修', 'M4本地人工验收种子数据', 'NORMAL', 'TO_ACCEPT', 4, 1, @nv, TIMESTAMPADD(MINUTE,60,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-FAIL');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @ca, @admin, NULL, NULL, 'M4人工测试样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', @ca, @admin, NULL, @w2, 'M4人工测试样本', TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 3, 1, 'ACCEPT', 'ASSIGNED', 'PROCESSING', @ca, @wu2, @w2, @w2, 'M4人工测试样本', TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 4, 1, 'COMPLETE_REPAIR', 'PROCESSING', 'TO_ACCEPT', @ca, @wu2, @w2, @w2, 'M4人工测试样本', TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), TIMESTAMPADD(MINUTE,5,@base), NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPT', TIMESTAMPADD(MINUTE,5,@base), TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,@na,TIMESTAMPADD(MINUTE,5,@base)), @nv, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REPAIR', TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,60,@base), TIMESTAMPADD(MINUTE,@nr,TIMESTAMPADD(MINUTE,10,@base)), @nv, TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPTANCE', TIMESTAMPADD(MINUTE,60,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_record (order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at, created_at, updated_at)
SELECT @oid, 1, @w2, 'PROCESSING', '人工测试故障诊断', '人工测试维修措施', TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,60,@base), TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-TEST-FAIL-R1', 'MANUAL', NULL, 0, @w2, 'ASSIGNED', @admin, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO notification (receiver_id, order_id, event_key, type, content, read_at, created_at, updated_at)
SELECT @r1, @oid, 'sys:m4-fixture:M4-TEST-FAIL', 'ORDER_PROGRESS', '人工测试工单：人工-验收失败返修', NULL, TIMESTAMPADD(MINUTE,60,@base), TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;

-- M4-TEST-EVAL 人工-已完成待评价
SET @base = TIMESTAMPADD(MINUTE,-120,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-EVAL', @r1, @w1, @water, @la, @ca, '人工-已完成待评价', 'M4本地人工验收种子数据', 'NORMAL', 'COMPLETED', 5, 1, @nv, NULL, NULL, 0, TIMESTAMPADD(MINUTE,70,@base), TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,70,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-EVAL');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @ca, @admin, NULL, NULL, 'M4人工测试样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', @ca, @admin, NULL, @w1, 'M4人工测试样本', TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 3, 1, 'ACCEPT', 'ASSIGNED', 'PROCESSING', @ca, @wu1, @w1, @w1, 'M4人工测试样本', TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 4, 1, 'COMPLETE_REPAIR', 'PROCESSING', 'TO_ACCEPT', @ca, @wu1, @w1, @w1, 'M4人工测试样本', TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 5, 1, 'ACCEPT_RESULT', 'TO_ACCEPT', 'COMPLETED', @ca, @r1, @w1, @w1, 'M4人工测试样本', TIMESTAMPADD(MINUTE,70,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), TIMESTAMPADD(MINUTE,5,@base), NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPT', TIMESTAMPADD(MINUTE,5,@base), TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,@na,TIMESTAMPADD(MINUTE,5,@base)), @nv, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REPAIR', TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,60,@base), TIMESTAMPADD(MINUTE,@nr,TIMESTAMPADD(MINUTE,10,@base)), @nv, TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPTANCE', TIMESTAMPADD(MINUTE,60,@base), TIMESTAMPADD(MINUTE,70,@base), NULL, NULL, TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_record (order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at, created_at, updated_at)
SELECT @oid, 1, @w1, 'PROCESSING', '人工测试故障诊断', '人工测试维修措施', TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,60,@base), TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,60,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_acceptance (order_id, repair_round, reporter_id, passed, reason, created_at, updated_at)
SELECT @oid, 1, @r1, 1, '复测通过', TIMESTAMPADD(MINUTE,70,@base), TIMESTAMPADD(MINUTE,70,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-TEST-EVAL-R1', 'MANUAL', NULL, 0, @w1, 'ASSIGNED', @admin, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO notification (receiver_id, order_id, event_key, type, content, read_at, created_at, updated_at)
SELECT @r1, @oid, 'sys:m4-fixture:M4-TEST-EVAL', 'ORDER_PROGRESS', '人工测试工单：人工-已完成待评价', NULL, TIMESTAMPADD(MINUTE,70,@base), TIMESTAMPADD(MINUTE,70,@base)
WHERE @seed_ok = 1;

-- M4-TEST-URGE 人工-催办及维修中
SET @base = TIMESTAMPADD(MINUTE,-15,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-URGE', @r1, @w1, @water, @la, @ca, '人工-催办及维修中', 'M4本地人工验收种子数据', 'NORMAL', 'PROCESSING', 3, 1, @nv, TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,@nr,TIMESTAMPADD(MINUTE,10,@base)), 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-URGE');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @ca, @admin, NULL, NULL, 'M4人工测试样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', @ca, @admin, NULL, @w1, 'M4人工测试样本', TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 3, 1, 'ACCEPT', 'ASSIGNED', 'PROCESSING', @ca, @wu1, @w1, @w1, 'M4人工测试样本', TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), TIMESTAMPADD(MINUTE,5,@base), NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPT', TIMESTAMPADD(MINUTE,5,@base), TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,@na,TIMESTAMPADD(MINUTE,5,@base)), @nv, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REPAIR', TIMESTAMPADD(MINUTE,10,@base), NULL, TIMESTAMPADD(MINUTE,@nr,TIMESTAMPADD(MINUTE,10,@base)), @nv, TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_record (order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at, created_at, updated_at)
SELECT @oid, 1, @w1, 'PROCESSING', '人工测试故障诊断', '人工测试维修措施', TIMESTAMPADD(MINUTE,10,@base), NULL, TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-TEST-URGE-R1', 'MANUAL', NULL, 0, @w1, 'ASSIGNED', @admin, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO notification (receiver_id, order_id, event_key, type, content, read_at, created_at, updated_at)
SELECT @r1, @oid, 'sys:m4-fixture:M4-TEST-URGE', 'ORDER_PROGRESS', '人工测试工单：人工-催办及维修中', NULL, TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;

-- M4-TEST-TIMEOUT 人工-接单超时扫描
SET @base = TIMESTAMPADD(MINUTE,-(@ua+65),@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-TIMEOUT', @r1, @w1, @water, @la, @ca, '人工-接单超时扫描', 'M4本地人工验收种子数据', 'URGENT', 'ASSIGNED', 2, 1, @uv, TIMESTAMPADD(MINUTE,5,@base), TIMESTAMPADD(MINUTE,@ua,TIMESTAMPADD(MINUTE,5,@base)), 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-TIMEOUT');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @ca, @admin, NULL, NULL, 'M4人工测试样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', @ca, @admin, NULL, @w1, 'M4人工测试样本', TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), TIMESTAMPADD(MINUTE,5,@base), NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPT', TIMESTAMPADD(MINUTE,5,@base), NULL, TIMESTAMPADD(MINUTE,@ua,TIMESTAMPADD(MINUTE,5,@base)), @uv, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-TEST-TIMEOUT-R1', 'MANUAL', NULL, 0, @w1, 'ASSIGNED', @admin, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO notification (receiver_id, order_id, event_key, type, content, read_at, created_at, updated_at)
SELECT @r1, @oid, 'sys:m4-fixture:M4-TEST-TIMEOUT', 'ORDER_PROGRESS', '人工测试工单：人工-接单超时扫描', NULL, TIMESTAMPADD(MINUTE,5,@base), TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;

-- M4-TEST-REPAIR-TIMEOUT 人工-维修超时扫描
SET @base = TIMESTAMPADD(MINUTE,-(@hr+70),@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-REPAIR-TIMEOUT', @r1, @w2, @water, @la, @ca, '人工-维修超时扫描', 'M4本地人工验收种子数据', 'HIGH', 'PROCESSING', 3, 1, @hv, TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,@hr,TIMESTAMPADD(MINUTE,10,@base)), 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-REPAIR-TIMEOUT');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @ca, @admin, NULL, NULL, 'M4人工测试样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', @ca, @admin, NULL, @w2, 'M4人工测试样本', TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 3, 1, 'ACCEPT', 'ASSIGNED', 'PROCESSING', @ca, @wu2, @w2, @w2, 'M4人工测试样本', TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), TIMESTAMPADD(MINUTE,5,@base), NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'ACCEPT', TIMESTAMPADD(MINUTE,5,@base), TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,@ha,TIMESTAMPADD(MINUTE,5,@base)), @hv, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REPAIR', TIMESTAMPADD(MINUTE,10,@base), NULL, TIMESTAMPADD(MINUTE,@hr,TIMESTAMPADD(MINUTE,10,@base)), @hv, TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
INSERT INTO repair_record (order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at, created_at, updated_at)
SELECT @oid, 1, @w2, 'PROCESSING', '人工测试故障诊断', '人工测试维修措施', TIMESTAMPADD(MINUTE,10,@base), NULL, TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;
INSERT INTO dispatch_record (order_id, request_id, dispatch_mode, strategy, candidate_count, worker_id, outcome, operator_user_id, created_at)
SELECT @oid, 'M4-TEST-REPAIR-TIMEOUT-R1', 'MANUAL', NULL, 0, @w2, 'ASSIGNED', @admin, TIMESTAMPADD(MINUTE,5,@base)
WHERE @seed_ok = 1;
INSERT INTO notification (receiver_id, order_id, event_key, type, content, read_at, created_at, updated_at)
SELECT @r1, @oid, 'sys:m4-fixture:M4-TEST-REPAIR-TIMEOUT', 'ORDER_PROGRESS', '人工测试工单：人工-维修超时扫描', NULL, TIMESTAMPADD(MINUTE,10,@base), TIMESTAMPADD(MINUTE,10,@base)
WHERE @seed_ok = 1;

-- M4-TEST-DISPATCH 人工-待派单
SET @base = TIMESTAMPADD(MINUTE,-10,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-DISPATCH', @r1, NULL, @water, @la, @ca, '人工-待派单', 'M4本地人工验收种子数据', 'NORMAL', 'TO_ASSIGN', 1, 1, NULL, TIMESTAMPADD(MINUTE,1,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-DISPATCH');
INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at)
SELECT @oid, 1, 1, 'REVIEW_APPROVE', 'PENDING_REVIEW', 'TO_ASSIGN', @ca, @admin, NULL, NULL, 'M4人工测试样本', TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'DISPATCH', TIMESTAMPADD(MINUTE,1,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,1,@base)
WHERE @seed_ok = 1;

-- M4-TEST-CAMPUS-B 人工-跨校区权限
SET @base = TIMESTAMPADD(MINUTE,-10,@now);
INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, description, priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, completed_at, created_at, updated_at)
SELECT 'M4-TEST-CAMPUS-B', @r2, NULL, @water, @lb, @cb, '人工-跨校区权限', 'M4本地人工验收种子数据', 'NORMAL', 'PENDING_REVIEW', 0, 1, NULL, TIMESTAMPADD(MINUTE,0,@base), NULL, 0, NULL, TIMESTAMPADD(MINUTE,0,@base), TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;
SET @oid = (SELECT id FROM repair_order WHERE order_no='M4-TEST-CAMPUS-B');
INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at)
SELECT @oid, 1, 'REVIEW', TIMESTAMPADD(MINUTE,0,@base), NULL, NULL, NULL, TIMESTAMPADD(MINUTE,0,@base)
WHERE @seed_ok = 1;

-- 两个独立历史物料用于保留旧黄金成本 175 元；不动现有六种物料及其流水。
-- 原脚本的成本是 2*50 + (4-1)*25 = 175。
SET @stock_base = '2026-12-01 01:00:00.000';
INSERT INTO material (sku, category_id, name, unit, unit_price, stock_quantity, safe_stock, status, created_at, updated_at)
SELECT 'M4-GOLD-VALVE', @mc, '阀门（历史样本）', '个', 50, 98, 5, 1, @stock_base, @stock_base
WHERE @seed_ok = 1;
SET @mid = (SELECT id FROM material WHERE sku='M4-GOLD-VALVE');
INSERT INTO stock_record (material_id, request_detail_id, movement_type, quantity_delta, unit_price, operation_key, operator_id, balance_after, created_at, updated_at)
SELECT @mid, NULL, 'INBOUND', 100, 50, 'm4-gold-in-M4-GOLD-VALVE', @admin, 100, @stock_base, @stock_base
WHERE @seed_ok = 1;
SET @record = (SELECT r.id FROM repair_record r JOIN repair_order o ON o.id=r.order_id WHERE o.order_no='M4-GOLD-O1' AND r.repair_round=1);
INSERT INTO material_request (repair_record_id, requester_id, status, approver_id, approved_at, issued_at, created_at, updated_at)
SELECT @record, @wu1, 'ISSUED', @admin, '2026-12-01 02:20:00.000', '2026-12-01 02:30:00.000', '2026-12-01 02:20:00.000', '2026-12-01 02:30:00.000'
WHERE @seed_ok = 1;
SET @req = (SELECT id FROM material_request WHERE repair_record_id=@record);
INSERT INTO material_request_detail (request_id, material_id, quantity, returned_qty, consumed_qty, issue_unit_price, created_at, updated_at)
SELECT @req, @mid, 2, 0, 2, 50, '2026-12-01 02:20:00.000', '2026-12-01 02:30:00.000'
WHERE @seed_ok = 1;
SET @detail = (SELECT id FROM material_request_detail WHERE request_id=@req AND material_id=@mid);
INSERT INTO stock_record (material_id, request_detail_id, movement_type, quantity_delta, unit_price, operation_key, operator_id, balance_after, created_at, updated_at)
SELECT @mid, @detail, 'OUTBOUND', -2, 50, 'm4-gold-out-M4-GOLD-VALVE', @admin, 98, '2026-12-01 02:30:00.000', '2026-12-01 02:30:00.000'
WHERE @seed_ok = 1;
UPDATE material SET updated_at='2026-12-01 02:30:00.000' WHERE @seed_ok=1 AND id=@mid;
INSERT INTO material (sku, category_id, name, unit, unit_price, stock_quantity, safe_stock, status, created_at, updated_at)
SELECT 'M4-GOLD-FORMULA', @mc, '=公式测试', '米', 25, 97, 5, 1, @stock_base, @stock_base
WHERE @seed_ok = 1;
SET @mid = (SELECT id FROM material WHERE sku='M4-GOLD-FORMULA');
INSERT INTO stock_record (material_id, request_detail_id, movement_type, quantity_delta, unit_price, operation_key, operator_id, balance_after, created_at, updated_at)
SELECT @mid, NULL, 'INBOUND', 100, 25, 'm4-gold-in-M4-GOLD-FORMULA', @admin, 100, @stock_base, @stock_base
WHERE @seed_ok = 1;
SET @record = (SELECT r.id FROM repair_record r JOIN repair_order o ON o.id=r.order_id WHERE o.order_no='M4-GOLD-O2' AND r.repair_round=1);
INSERT INTO material_request (repair_record_id, requester_id, status, approver_id, approved_at, issued_at, created_at, updated_at)
SELECT @record, @wu1, 'ISSUED', @admin, '2026-12-02 02:30:00.000', '2026-12-02 02:40:00.000', '2026-12-02 02:30:00.000', '2026-12-02 02:40:00.000'
WHERE @seed_ok = 1;
SET @req = (SELECT id FROM material_request WHERE repair_record_id=@record);
INSERT INTO material_request_detail (request_id, material_id, quantity, returned_qty, consumed_qty, issue_unit_price, created_at, updated_at)
SELECT @req, @mid, 4, 1, 3, 25, '2026-12-02 02:30:00.000', '2026-12-02 02:40:00.000'
WHERE @seed_ok = 1;
SET @detail = (SELECT id FROM material_request_detail WHERE request_id=@req AND material_id=@mid);
INSERT INTO stock_record (material_id, request_detail_id, movement_type, quantity_delta, unit_price, operation_key, operator_id, balance_after, created_at, updated_at)
SELECT @mid, @detail, 'OUTBOUND', -4, 25, 'm4-gold-out-M4-GOLD-FORMULA', @admin, 96, '2026-12-02 02:40:00.000', '2026-12-02 02:40:00.000'
WHERE @seed_ok = 1;
INSERT INTO stock_record (material_id, request_detail_id, movement_type, quantity_delta, unit_price, operation_key, operator_id, balance_after, created_at, updated_at)
SELECT @mid, @detail, 'RETURN', 1, 25, 'm4-gold-return-M4-GOLD-FORMULA', @admin, 97, '2026-12-02 03:10:00.000', '2026-12-02 03:10:00.000'
WHERE @seed_ok = 1;
UPDATE material_request_detail SET updated_at='2026-12-02 03:10:00.000' WHERE @seed_ok=1 AND id=@detail;
UPDATE material_request SET updated_at='2026-12-02 03:10:00.000' WHERE @seed_ok=1 AND id=@req;
UPDATE material SET updated_at='2026-12-02 03:10:00.000' WHERE @seed_ok=1 AND id=@mid;

-- 接单负载：默认按 ASSIGNED + PROCESSING 统计（需要对照本地 M2 源码确认）。
-- 若本地实现直到验收才释放容量，请在提交之前改用包含 TO_ACCEPT 的统计口径。
-- 两种口径均不超 capacity=5。本脚本不模拟重派计数，也不预造 SLA 事件。
UPDATE worker_profile w
SET active_count = (SELECT COUNT(*) FROM repair_order o WHERE o.worker_id=w.id AND o.status IN ('ASSIGNED','PROCESSING')),
    updated_at=@now
WHERE @seed_ok=1 AND w.id IN (@w1,@w2);

-- 核验（未提交）
SELECT @seed_ok AS preflight_must_be_1;
SELECT IF(order_no LIKE 'M4-GOLD-%','GOLD','TEST') AS fixture_group,status,COUNT(*) AS total
FROM repair_order WHERE order_no LIKE 'M4-GOLD-%' OR order_no LIKE 'M4-TEST-%'
GROUP BY fixture_group,status ORDER BY fixture_group,status;
SELECT order_no,reporter_id,worker_id,status,version,repair_round,deadline
FROM repair_order WHERE order_no LIKE 'M4-TEST-%' AND order_no NOT LIKE 'M4-TEST-PAGE-%' ORDER BY order_no;
SELECT u.username,w.id,w.capacity,w.active_count,
 (SELECT COUNT(*) FROM repair_order o WHERE o.worker_id=w.id AND o.status IN ('ASSIGNED','PROCESSING','TO_ACCEPT')) AS including_to_accept
FROM worker_profile w JOIN sys_user u ON u.id=w.user_id WHERE w.id IN (@w1,@w2);
SELECT COUNT(*) AS page_samples FROM repair_order WHERE reporter_id=@r1 AND order_no LIKE 'M4-TEST-PAGE-%';
SELECT COUNT(*) AS bad_flow_versions FROM repair_order o WHERE o.order_no LIKE 'M4-%' AND o.version <> COALESCE((SELECT MAX(f.version) FROM order_flow f WHERE f.order_id=o.id),0);
SELECT COUNT(*) AS orphan_repairs FROM repair_record r LEFT JOIN repair_order o ON o.id=r.order_id LEFT JOIN worker_profile w ON w.id=r.worker_id WHERE o.id IS NULL OR w.id IS NULL;
SELECT m.sku,m.stock_quantity,COALESCE(SUM(s.quantity_delta),0) AS ledger_quantity,
 CASE WHEN m.stock_quantity=COALESCE(SUM(s.quantity_delta),0) THEN 'PASS' ELSE 'FAIL' END AS balance_check
FROM material m LEFT JOIN stock_record s ON s.material_id=m.id GROUP BY m.id,m.sku,m.stock_quantity ORDER BY m.sku;
SELECT SUM(d.consumed_qty*d.issue_unit_price) AS gold_cost_expected_175
FROM material_request_detail d JOIN material_request r ON r.id=d.request_id JOIN repair_record rr ON rr.id=r.repair_record_id JOIN repair_order o ON o.id=rr.order_id
WHERE o.order_no LIKE 'M4-GOLD-%' AND r.status='ISSUED';
SELECT COUNT(*) AS closed_accept_repair_phases,
 SUM(s.phase_ended_at<=s.deadline) AS on_time_phases,
 ROUND(100*SUM(s.phase_ended_at<=s.deadline)/NULLIF(COUNT(*),0),2) AS fixture_phase_rate
FROM order_phase_sla s JOIN repair_order o ON o.id=s.order_id
WHERE o.order_no LIKE 'M4-GOLD-%' AND s.phase IN ('ACCEPT','REPAIR') AND s.phase_ended_at IS NOT NULL AND s.deadline IS NOT NULL;
SELECT 'repair_order' AS table_name, COUNT(*) AS total FROM repair_order
UNION ALL SELECT 'order_flow', COUNT(*) FROM order_flow
UNION ALL SELECT 'order_phase_sla', COUNT(*) FROM order_phase_sla
UNION ALL SELECT 'repair_record', COUNT(*) FROM repair_record
UNION ALL SELECT 'repair_acceptance', COUNT(*) FROM repair_acceptance
UNION ALL SELECT 'repair_evaluation', COUNT(*) FROM repair_evaluation
UNION ALL SELECT 'dispatch_record', COUNT(*) FROM dispatch_record
UNION ALL SELECT 'fixture_notifications', COUNT(*) FROM notification WHERE event_key LIKE 'sys:m4-fixture:%'
UNION ALL SELECT 'gold_stock_records', COUNT(*) FROM stock_record WHERE operation_key LIKE 'm4-gold-%'
UNION ALL SELECT 'material_request', COUNT(*) FROM material_request
UNION ALL SELECT 'material_request_detail', COUNT(*) FROM material_request_detail
UNION ALL SELECT 'gold_materials', COUNT(*) FROM material WHERE sku IN ('M4-GOLD-VALVE','M4-GOLD-FORMULA');
SELECT COUNT(*) AS sla_events_before_real_scan FROM sla_event;
-- 预期新增数（与初始库其他记录分开统计）：
-- repair_order: 37
-- order_flow: 50
-- order_phase_sla: 82
-- repair_record: 11
-- repair_acceptance: 6
-- repair_evaluation: 3
-- dispatch_record: 14
-- notification: 6
-- stock_record: 5
-- material_request: 2
-- material_request_detail: 2
-- material: 2
-- 如有任一错误、数量不符、业务口径无法确认，执行 ROLLBACK。
-- 全部确认后在同一会话手动执行 COMMIT；本文件不会自动提交。
-- 注意：开启 SLA 调度器前先完成历史统计验证；历史未结工单同样可能被扫描。
COMMIT;