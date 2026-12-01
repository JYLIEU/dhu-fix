-- ============================================================================
-- DHU Fix｜东华校园智能报修与工单协同管理系统
-- 模块：成员四（M4：验收评价与自动化运维）数据库建表 SQL 草案
-- 文件：sql/migrations/04_quality.sql
-- 版本：v1.1-g1.1-draft（Phase G1.1 审查修订版，待 G1 小组评审冻结后并入 sql/schema.sql）
--
-- 设计规范约定：
--   1. 存储引擎与字符集：MySQL 8.x, InnoDB, utf8mb4 / utf8mb4_0900_ai_ci
--   2. 时间规范：所有 DATETIME(3) 字段统一存储 UTC 时间；由后端 Clock 生成，前端转为 Asia/Shanghai 展示
--   3. 标识规范：
--      - worker_id 一律引用 M1 worker_profile.id（非 sys_user.id）
--      - reporter_id / receiver_id / actor_user_id 一律引用 M1 sys_user.id
--   4. 删除规范：关键业务与审计记录禁止物理删除；operation_log 仅允许追加（Append-Only）
--   5. 待 G1 小组评审确认事项（详见 docs/m4-development-guide.md 第 9 章）：
--      - 主键策略暂定 BIGINT AUTO_INCREMENT，若全组统一 Snowflake ID 则移除 AUTO_INCREMENT
--      - 跨模块表关联暂不添加物理 FOREIGN KEY（避免建表顺序耦合），由应用层与合并后 schema.sql 统一决策
--      - operation_log.target_id 暂定 VARCHAR(64) 以兼容订单号/复合键，待与全组确认是否统一 BIGINT
-- ============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 1. 维修验收记录表 (repair_acceptance)
--    说明：每工单每维修轮次仅允许验收一次；passed = 0 时应用层强制要求填写 reason，
--          并在同一 MySQL 事务中通过 M2 WorkOrderService.transition() 触发 REWORK。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS repair_acceptance (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    order_id      BIGINT       NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id）',
    repair_round  INT          NOT NULL COMMENT '维修轮次（与 repair_order.repair_round 对应，初次为1）',
    reporter_id   BIGINT       NOT NULL COMMENT '验收人用户ID（逻辑关联 sys_user.id，仅限原报修人）',
    passed        TINYINT(1)   NOT NULL COMMENT '验收是否通过：1-通过，0-不通过（触发返修）',
    reason        VARCHAR(500)     NULL COMMENT '验收说明或失败原因（passed=0 时必填）',
    created_at    DATETIME(3)  NOT NULL COMMENT '创建时间（UTC）',
    updated_at    DATETIME(3)  NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_acceptance_order_round (order_id, repair_round),
    KEY idx_acceptance_reporter_time (reporter_id, created_at),
    CONSTRAINT chk_acceptance_round CHECK (repair_round >= 1),
    CONSTRAINT chk_acceptance_passed CHECK (passed IN (0, 1)),
    CONSTRAINT chk_acceptance_reason_required CHECK (passed = 1 OR (reason IS NOT NULL AND CHAR_LENGTH(TRIM(reason)) > 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M4-工单维修验收记录表';

-- ----------------------------------------------------------------------------
-- 2. 维修服务评价表 (repair_evaluation)
--    说明：仅允许在工单 COMPLETED 后由报修人提交一次；评价不阻塞工单关闭与容量释放。
--          对外质量分换算口径：round(avg((speed + attitude + quality)/3.0) * 20)，
--          无有效评价时 M4 对外按规则返回空（M2 兜底 80 分）并同时返回有效评价样本数。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS repair_evaluation (
    id              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    order_id        BIGINT        NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id，每单仅评价一次）',
    reporter_id     BIGINT        NOT NULL COMMENT '评价人用户ID（逻辑关联 sys_user.id，仅限原报修人）',
    worker_id       BIGINT        NOT NULL COMMENT '维修人员档案ID（必须引用 worker_profile.id，严禁填 user_id）',
    speed_score     TINYINT       NOT NULL COMMENT '响应与维修速度评分（1-5星）',
    attitude_score  TINYINT       NOT NULL COMMENT '服务态度评分（1-5星）',
    quality_score   TINYINT       NOT NULL COMMENT '维修质量评分（1-5星）',
    content         VARCHAR(1000)     NULL COMMENT '文字评价内容（可选）',
    created_at      DATETIME(3)   NOT NULL COMMENT '创建时间（UTC）',
    updated_at      DATETIME(3)   NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_evaluation_order (order_id),
    KEY idx_evaluation_worker_time (worker_id, created_at),
    KEY idx_evaluation_reporter_time (reporter_id, created_at),
    CONSTRAINT chk_eval_speed CHECK (speed_score BETWEEN 1 AND 5),
    CONSTRAINT chk_eval_attitude CHECK (attitude_score BETWEEN 1 AND 5),
    CONSTRAINT chk_eval_quality CHECK (quality_score BETWEEN 1 AND 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M4-工单服务质量评价表';

-- ----------------------------------------------------------------------------
-- 3. 站内通知表 (notification)
--    说明：业务提交后（AFTER_COMMIT）与 order_flow 水位线补扫使用完全一致的 event_key，
--          联合唯一键 (event_key, receiver_id) 保证实时推送与停机补偿均不重复创建消息。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS notification (
    id           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    receiver_id  BIGINT        NOT NULL COMMENT '接收人用户ID（逻辑关联 sys_user.id）',
    order_id     BIGINT            NULL COMMENT '关联工单ID（逻辑关联 repair_order.id，系统通知可空）',
    event_key    VARCHAR(128)  NOT NULL COMMENT '全系统统一幂等事件键：order:{orderId}:v{orderVersion}:{action} / sla:{subType}:{slaEventKey} / urge:{orderId}:{windowBucket} / sys:{bizType}:{bizId}',
    type         VARCHAR(32)   NOT NULL COMMENT '通知类型：ORDER_PROGRESS / URGE / SLA_ALERT / SYSTEM',
    content      VARCHAR(1000) NOT NULL COMMENT '通知正文（经脱敏的安全文本）',
    read_at      DATETIME(3)       NULL COMMENT '已读时间（UTC，NULL 表示未读）',
    created_at   DATETIME(3)   NOT NULL COMMENT '创建时间（UTC）',
    updated_at   DATETIME(3)   NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_notification_event_receiver (event_key, receiver_id),
    KEY idx_notification_receiver_read_time (receiver_id, read_at, created_at),
    KEY idx_notification_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M4-站内消息通知表';

-- ----------------------------------------------------------------------------
-- 4. SLA 时限规则配置表 (sla_rule)
--    说明：按优先级维护版本化时限；修改规则仅插入递增 version 并禁用旧版或按最高启用版生效，
--          绝不追溯修改历史已创建工单的 deadline 快照。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sla_rule (
    id              BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    priority        VARCHAR(16) NOT NULL COMMENT '工单优先级：URGENT / HIGH / NORMAL',
    version         INT         NOT NULL COMMENT '规则版本号（同优先级递增，从1开始）',
    accept_minutes  INT         NOT NULL COMMENT '接单时限（分钟，自本轮派单起算）',
    repair_minutes  INT         NOT NULL COMMENT '维修时限（分钟，自本轮接单起算）',
    enabled         TINYINT(1)  NOT NULL DEFAULT 1 COMMENT '是否启用：1-启用，0-停用',
    created_at      DATETIME(3) NOT NULL COMMENT '创建时间（UTC）',
    updated_at      DATETIME(3) NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sla_rule_priority_version (priority, version),
    KEY idx_sla_rule_priority_enabled (priority, enabled),
    CONSTRAINT chk_sla_accept_minutes CHECK (accept_minutes > 0),
    CONSTRAINT chk_sla_repair_minutes CHECK (repair_minutes > 0),
    CONSTRAINT chk_sla_version CHECK (version >= 1),
    CONSTRAINT chk_sla_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M4-SLA时限规则版本表';

-- ----------------------------------------------------------------------------
-- 5. SLA 超时与提醒事件表 (sla_event)
--    说明：event_key = orderId:repairRound:phaseVersion:eventType 唯一索引保证扫描幂等。
--          phase_version 在接单/维修超时时对应 repair_order.version，
--          在周期提醒时对应提醒窗口序号（如 TO_ASSIGN_REMIND / TO_ACCEPT_REMIND）。
--          状态机：PENDING -> PROCESSING -> NOTIFIED/REASSIGNED/SKIPPED_CONFLICT/ESCALATED
--                  瞬时故障转 RETRY_WAIT（最多3次指数退避），耗尽转 FAILED 并兜底告警。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sla_event (
    id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    order_id       BIGINT       NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id）',
    repair_round   INT          NOT NULL COMMENT '触发事件时的维修轮次（与 repair_order.repair_round 对应）',
    event_key      VARCHAR(128) NOT NULL COMMENT '幂等事件键：orderId:repairRound:phaseVersion:eventType',
    phase_version  BIGINT       NOT NULL COMMENT '触发事件时的工单阶段版本（或提醒窗口序号）',
    event_type     VARCHAR(32)  NOT NULL COMMENT '事件类型：ACCEPT_TIMEOUT / REPAIR_TIMEOUT / TO_ASSIGN_REMIND / TO_ACCEPT_REMIND',
    status         VARCHAR(32)  NOT NULL COMMENT '事件状态机：PENDING / PROCESSING / RETRY_WAIT / NOTIFIED / REASSIGNED / SKIPPED_CONFLICT / ESCALATED / FAILED',
    retry_count    INT          NOT NULL DEFAULT 0 COMMENT '事件执行重试次数（仅统计瞬时故障重试，上限3次；与业务接单超时自动重派上限2次解耦）',
    next_retry_at  DATETIME(3)      NULL COMMENT '下一次可重试执行时间（UTC，仅 PENDING/RETRY_WAIT 有效）',
    last_error     VARCHAR(255)     NULL COMMENT '最近一次执行失败异常摘要（便于排查）',
    deadline       DATETIME(3)  NOT NULL COMMENT '触发该事件时的阶段截止时间快照（UTC；周期提醒类存计算出的触发阈值 phase_started_at + 4h*n / 24h*n）',
    detected_at    DATETIME(3)  NOT NULL COMMENT '定时任务首次扫描发现时间（UTC）',
    created_at     DATETIME(3)  NOT NULL COMMENT '创建时间（UTC）',
    updated_at     DATETIME(3)  NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sla_event_key (event_key),
    KEY idx_sla_event_order_round_type (order_id, event_type, status, repair_round),
    KEY idx_sla_event_status_detected (status, detected_at),
    KEY idx_sla_event_retry_scan (status, next_retry_at),
    CONSTRAINT chk_sla_event_round CHECK (repair_round >= 1),
    CONSTRAINT chk_sla_retry_count CHECK (retry_count >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M4-SLA超时监控与幂等事件表';

-- ----------------------------------------------------------------------------
-- 6. 系统操作审计日志表 (operation_log)
--    说明：Spring AOP @OperationLog 写入；仅允许追加（Append-Only），禁止修改或物理删除。
--          严禁存储密码、JWT、签名图片URL、手机号、身份证号等敏感字段；
--          outcome 严格区分 SUCCESS / FAILED / ROLLED_BACK（由 REQUIRES_NEW 独立事务写入）。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS operation_log (
    id             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    actor_user_id  BIGINT            NULL COMMENT '操作人用户ID（匿名登录或系统定时任务可空）',
    action         VARCHAR(64)   NOT NULL COMMENT '操作动作标识（如 ORDER_ACCEPT / INVENTORY_OUTBOUND）',
    target_type    VARCHAR(32)   NOT NULL COMMENT '目标资源类型（如 REPAIR_ORDER / MATERIAL_REQUEST / SLA_RULE）',
    target_id      VARCHAR(64)       NULL COMMENT '目标资源ID（待 G1 确认是否统一 BIGINT）',
    outcome        VARCHAR(24)   NOT NULL COMMENT '执行结果：SUCCESS / FAILED / ROLLED_BACK',
    duration_ms    BIGINT        NOT NULL COMMENT '方法执行耗时（毫秒）',
    trace_id       VARCHAR(64)   NOT NULL COMMENT '链路追踪ID（与错误响应体 traceId 对齐）',
    error_type     VARCHAR(128)      NULL COMMENT '异常类名或错误码（成功时为NULL）',
    summary        VARCHAR(1000)     NULL COMMENT '脱敏后的参数/结果摘要（严禁含密钥、Token与个人隐私）',
    occurred_at    DATETIME(3)   NOT NULL COMMENT '操作发生时间（UTC）',
    PRIMARY KEY (id),
    KEY idx_oplog_actor_occurred (actor_user_id, occurred_at),
    KEY idx_oplog_trace (trace_id),
    KEY idx_oplog_action_occurred (action, occurred_at),
    CONSTRAINT chk_oplog_duration CHECK (duration_ms >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M4-Spring AOP操作审计日志表（仅追加）';

-- ----------------------------------------------------------------------------
-- 7. 模拟课程配置初始种子数据：sla_rule v1
--    声明：以下数值为课程开发与实验用的模拟配置（非东华大学实际后勤规定），待 G1 评审确认。
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO sla_rule (priority, version, accept_minutes, repair_minutes, enabled, created_at, updated_at)
VALUES
    ('URGENT', 1,  15,  120, 1, UTC_TIMESTAMP(3), UTC_TIMESTAMP(3)),
    ('HIGH',   1,  60,  480, 1, UTC_TIMESTAMP(3), UTC_TIMESTAMP(3)),
    ('NORMAL', 1, 240, 2880, 1, UTC_TIMESTAMP(3), UTC_TIMESTAMP(3));
