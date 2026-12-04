-- ============================================================================
-- DHU Fix｜东华校园智能报修与工单协同管理系统
-- 模块：成员二（M2：报修工单与智能调度）数据库建表 SQL
-- 文件：sql/migrations/02_workorder.sql
--
-- 设计规范约定（与 03_inventory.sql / 04_quality.sql 保持一致）：
--   1. 存储引擎与字符集：MySQL 8.x, InnoDB, utf8mb4 / utf8mb4_0900_ai_ci
--   2. 时间规范：所有 DATETIME(3) 字段统一存储 UTC 时间；由后端 Clock 生成
--   3. 标识规范：
--      - repair_order.worker_id 引用 M1 worker_profile.id（非 sys_user.id）
--      - reporter_id / actor_user_id 引用 M1 sys_user.id
--      - category_id / location_id 引用 M1 字典表
--   4. 删除规范：工单与流转记录禁止物理删除，仅通过状态机流转
--   5. 待 G1 小组评审确认事项：
--      - 主键策略暂定 BIGINT AUTO_INCREMENT；若全组统一 Snowflake ID 则移除 AUTO_INCREMENT
--      - 跨模块表关联不添加物理 FOREIGN KEY（避免建表顺序耦合）
-- ============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 1. 报修工单主表 (repair_order)
--    说明：状态机的唯一权威存储。任何状态写入必须经 M2 WorkOrderService，
--          M3/M4 不得直接 UPDATE 本表。version 用于乐观锁并发控制。
--          幂等键 (reporter_id, request_key) 保证重复提交不产生重复工单。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS repair_order (
    id                            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    order_no                      VARCHAR(64)  NOT NULL COMMENT '工单号 WX + yyyyMMdd + 全局唯一ID',
    reporter_id                   BIGINT       NOT NULL COMMENT '报修人用户ID（逻辑关联 sys_user.id）',
    worker_id                     BIGINT           NULL COMMENT '受理维修人员档案ID（逻辑关联 worker_profile.id）',
    category_id                   BIGINT       NOT NULL COMMENT '故障类别ID（逻辑关联 M1 字典）',
    location_id                   BIGINT       NOT NULL COMMENT '报修位置ID（逻辑关联 M1 字典）',
    campus_id                     BIGINT           NULL COMMENT '冗余根校区ID（创建时由 M1 校区树解析快照，供统计与通知隔离）',
    title                         VARCHAR(255) NOT NULL COMMENT '工单标题',
    description                   TEXT             NULL COMMENT '故障详细描述',
    priority                      VARCHAR(20)  NOT NULL DEFAULT 'NORMAL' COMMENT '优先级：LOW/NORMAL/HIGH/URGENT',
    status                        VARCHAR(32)  NOT NULL COMMENT '主状态：PENDING_REVIEW/NEED_INFO/REJECTED/TO_ASSIGN/ASSIGNED/PROCESSING/TO_ACCEPT/REWORK/COMPLETED/CANCELLED',
    version                       BIGINT       NOT NULL DEFAULT 0 COMMENT '乐观锁版本号，每次主状态变更 +1',
    repair_round                  INT          NOT NULL DEFAULT 1 COMMENT '维修轮次，首次为1，返修递增',
    sla_rule_version              BIGINT           NULL COMMENT '派单时所依据的 SLA 规则版本快照（G1 方案B预留，供统计口径关联）',
    phase_started_at              DATETIME(3)      NULL COMMENT '当前阶段开始时间（UTC），用于 SLA 计算',
    deadline                      DATETIME(3)      NULL COMMENT '当前阶段截止时间（UTC），派单/接单时按 SLA 规则快照',
    consecutive_timeout_reassigns INT          NOT NULL DEFAULT 0 COMMENT '跨轮连续超时重派次数，返修后清零',
    request_key                   VARCHAR(64)      NULL COMMENT '客户端幂等键（Idempotency-Key）',
    review_reason                 VARCHAR(500)     NULL COMMENT '审核驳回/补充资料原因',
    cancel_reason                 VARCHAR(500)     NULL COMMENT '撤销原因',
    completed_at                  DATETIME(3)      NULL COMMENT '完成时间（UTC）',
    created_at                    DATETIME(3)  NOT NULL COMMENT '创建时间（UTC）',
    updated_at                    DATETIME(3)  NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_no (order_no),
    UNIQUE KEY uk_order_reporter_request (reporter_id, request_key),
    KEY idx_order_status_deadline (status, deadline),
    KEY idx_order_reporter_time (reporter_id, created_at),
    KEY idx_order_worker_status (worker_id, status),
    KEY idx_order_status_phase (status, phase_started_at),
    CONSTRAINT chk_order_version CHECK (version >= 0),
    CONSTRAINT chk_order_round CHECK (repair_round >= 1),
    CONSTRAINT chk_order_reassign CHECK (consecutive_timeout_reassigns >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-报修工单主表';

-- ----------------------------------------------------------------------------
-- 2. 工单流转记录表 (order_flow)
--    说明：每次主状态变更在同一事务内追加一条，Append-Only。
--          id 自增单调，作为 M4 通知补扫的水位线游标（M2-B 契约）。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS order_flow (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID，同时作为补扫游标',
    order_id      BIGINT       NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id）',
    version       BIGINT       NOT NULL COMMENT '流转后工单版本号',
    repair_round  INT          NOT NULL COMMENT '流转时所在维修轮次',
    action        VARCHAR(32)  NOT NULL COMMENT '状态机动作：REVIEW_APPROVE/ASSIGN/ACCEPT/COMPLETE_REPAIR/ACCEPT_RESULT/...',
    from_status   VARCHAR(32)      NULL COMMENT '变更前状态（历史外部导入可空）',
    to_status     VARCHAR(32)      NULL COMMENT '变更后状态（历史外部导入可空）',
    campus_id     BIGINT           NULL COMMENT '冗余根校区ID，供 M4 按校区隔离补扫通知',
    actor_user_id BIGINT           NULL COMMENT '操作人用户ID（系统任务可为空）',
    old_worker_id BIGINT           NULL COMMENT '变更前维修人员档案ID',
    new_worker_id BIGINT           NULL COMMENT '变更后维修人员档案ID',
    reason        VARCHAR(500)     NULL COMMENT '附带说明/原因',
    occurred_at   DATETIME(3)  NOT NULL COMMENT '发生时间（UTC）',
    PRIMARY KEY (id),
    KEY idx_flow_order_id (order_id, id),
    KEY idx_flow_occurred (occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-工单状态流转记录表';

-- ----------------------------------------------------------------------------
-- 3. 工单附件关联表 (order_attachment)
--    说明：M1 只负责文件元数据与对象存储；本表由 M2 维护文件与工单/维修轮次的关系。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS order_attachment (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    order_id     BIGINT       NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id）',
    file_id      BIGINT       NOT NULL COMMENT '文件ID（逻辑关联 M1 文件元数据表）',
    repair_round INT          NOT NULL DEFAULT 1 COMMENT '所属维修轮次',
    type         VARCHAR(32)  NOT NULL DEFAULT 'REPORT' COMMENT '附件类型：REPORT-报修照片 / REPAIR_BEFORE-维修前 / REPAIR_AFTER-维修后 / RESULT-处理结果',
    created_at   DATETIME(3)  NOT NULL COMMENT '创建时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_attachment_order_file_type (order_id, file_id, type),
    KEY idx_attachment_order_round (order_id, repair_round)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-工单附件关联表';

-- ----------------------------------------------------------------------------
-- 4. 调度派单记录表 (dispatch_record)
--    说明：保留候选数量、评分明细、策略与权重版本，支撑调度对比实验（M2-06）。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS dispatch_record (
    id                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    order_id            BIGINT        NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id）',
    request_id          VARCHAR(128)      NULL COMMENT '派单请求标识，用于自动派单成功率去重（对应调度命令 commandId）',
    dispatch_mode       VARCHAR(16)   NOT NULL DEFAULT 'AUTO' COMMENT '派单方式：AUTO-自动 / MANUAL-人工 / CLAIM-抢单 / REASSIGN-超时重派 / TRANSFER-转派',
    strategy            VARCHAR(32)       NULL COMMENT '派单策略：ROUND_ROBIN/LEAST_LOAD/WEIGHTED（历史人工补录可空）',
    weights_version     VARCHAR(32)       NULL COMMENT '权重配置版本标识',
    candidate_count     INT           NOT NULL DEFAULT 0 COMMENT '通过硬约束的候选人数',
    worker_id           BIGINT            NULL COMMENT '最终选中的维修人员档案ID',
    score_detail        TEXT              NULL COMMENT '评分明细文本（各候选得分与分项）',
    outcome             VARCHAR(32)   NOT NULL COMMENT '结果：ASSIGNED/NO_CANDIDATE/CONFLICT/MANUAL/CLAIM',
    operator_user_id    BIGINT            NULL COMMENT '操作人用户ID（自动派单为空）',
    created_at          DATETIME(3)   NOT NULL COMMENT '创建时间（UTC）',
    PRIMARY KEY (id),
    KEY idx_dispatch_order (order_id, id),
    KEY idx_dispatch_strategy_time (strategy, created_at),
    KEY idx_dispatch_mode_time (dispatch_mode, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-调度派单记录表';

-- ----------------------------------------------------------------------------
-- 5. 调度策略配置表 (dispatch_config)
--    说明：权重是待实验的初始配置，不是实测最优值；策略与权重均可切换与留痕。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS dispatch_config (
    id              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    strategy        VARCHAR(32)   NOT NULL COMMENT '当前策略：ROUND_ROBIN/LEAST_LOAD/WEIGHTED',
    weight_distance DECIMAL(5,4)  NOT NULL DEFAULT 0.3000 COMMENT '普通工单距离权重',
    weight_load     DECIMAL(5,4)  NOT NULL DEFAULT 0.4000 COMMENT '普通工单负载权重',
    weight_skill    DECIMAL(5,4)  NOT NULL DEFAULT 0.2000 COMMENT '普通工单技能权重',
    weight_quality  DECIMAL(5,4)  NOT NULL DEFAULT 0.1000 COMMENT '普通工单历史质量权重',
    urgent_weight_distance DECIMAL(5,4) NOT NULL DEFAULT 0.6000 COMMENT '紧急/特急距离权重',
    urgent_weight_load     DECIMAL(5,4) NOT NULL DEFAULT 0.2000 COMMENT '紧急/特急负载权重',
    urgent_weight_skill    DECIMAL(5,4) NOT NULL DEFAULT 0.1500 COMMENT '紧急/特急技能权重',
    urgent_weight_quality  DECIMAL(5,4) NOT NULL DEFAULT 0.0500 COMMENT '紧急/特急质量权重',
    version         BIGINT        NOT NULL DEFAULT 1 COMMENT '配置版本号，每次修改 +1',
    updated_at      DATETIME(3)   NOT NULL COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT chk_config_strategy CHECK (strategy IN ('ROUND_ROBIN', 'LEAST_LOAD', 'WEIGHTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-调度策略配置表';

INSERT INTO dispatch_config (strategy, updated_at)
SELECT 'WEIGHTED', UTC_TIMESTAMP(3)
WHERE NOT EXISTS (SELECT 1 FROM dispatch_config);

-- ----------------------------------------------------------------------------
-- 6. 调度命令幂等表 (dispatch_command)
--    说明：M4 SLA 超时重派（M2-C）携带稳定 commandId，重复投递直接返回首次结果，
--          避免定时任务重试导致同一工单被重复重派。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS dispatch_command (
    command_id     VARCHAR(128) NOT NULL COMMENT '调用方提供的稳定命令标识',
    order_id       BIGINT       NOT NULL COMMENT '工单ID',
    outcome        VARCHAR(32)  NOT NULL COMMENT '首次执行结果：ASSIGNED/CONFLICT/ALREADY_ACCEPTED/MAX_RETRY_EXCEEDED/NO_CANDIDATE',
    result_worker_id BIGINT         NULL COMMENT '首次执行结果的维修人员档案ID',
    result_version BIGINT           NULL COMMENT '首次执行结果的工单版本号',
    created_at     DATETIME(3)  NOT NULL COMMENT '创建时间（UTC）',
    PRIMARY KEY (command_id),
    KEY idx_dispatch_command_order (order_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-调度命令幂等重放表';

-- ----------------------------------------------------------------------------
-- 7. 维修人员档案表 (worker_profile)
--    说明：M1 人员目录落地前的共享档案表，M2 候选筛选/容量抢占与 M3 任务列表均依赖；
--          正式实现移交 M1 后本表由 M1 迁移脚本接管维护。
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS worker_profile (
    id               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '维修人员档案ID（对外暴露的 workerId）',
    user_id          BIGINT       NOT NULL COMMENT '关联登录账号ID（M1 用户表）',
    on_duty          TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否在岗：1 在岗，0 停接单',
    category_id      BIGINT       NULL COMMENT '主修故障类别ID',
    location_id      BIGINT       NULL COMMENT '服务区域位置ID',
    capacity         INT          NOT NULL DEFAULT 5 COMMENT '最大并行工单容量',
    active_count     INT          NOT NULL DEFAULT 0 COMMENT '当前在办工单数（派单+1，完结-1）',
    proficiency      INT          NOT NULL DEFAULT 80 COMMENT '技能等级 0-100',
    last_assigned_at TIMESTAMP(3) NULL COMMENT '最近一次被派单时间（轮询游标）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_worker_user (user_id),
    KEY idx_worker_eligible (on_duty, category_id, location_id, active_count)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-维修人员档案表';

-- 本地联调种子数据：3 名在岗维修人员，覆盖类别 1，位置 1/2；
-- user_id 2/3/4 对应 DEV_ACTOR_USER_ID 可切换身份体验接单。
INSERT INTO worker_profile (user_id, on_duty, category_id, location_id, capacity, active_count, proficiency)
SELECT seed.user_id, 1, 1, seed.location_id, 5, 0, seed.proficiency
FROM (
    SELECT 2 AS user_id, 1 AS location_id, 90 AS proficiency
    UNION ALL SELECT 3, 2, 80
    UNION ALL SELECT 4, 1, 70
) AS seed
WHERE NOT EXISTS (SELECT 1 FROM worker_profile);
