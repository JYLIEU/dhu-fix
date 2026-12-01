# DHU Fix｜成员四（M4：验收评价与自动化运维）详细开发指南

> 版本：v1.1-g1.1-draft · 适用阶段：Phase G1.1 设计定稿与后续四周迭代开发
>
> 关联文件：
> - 数据库迁移草案：[04_quality.sql](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/sql/migrations/04_quality.sql)
> - 独立技术实验手册：[README.md](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/experiments/M4/README.md)
>
> **阅读说明**：本文档面向**成员四（M4）**，严格对齐《DHU Fix 系统设计与四人开发实施计划》。当前仓库尚未生成业务源码，文中涉及跨模块（M1/M2/M3）的未冻结细节已统一收口至**第 9 章：G1 小组评审待确认清单**，不假定他人模块已实现。

---

## 目录

1. [模块定位、边界红线与任务全景](#1-模块定位边界红线与任务全景)
2. [工程目录结构与前后端文件清单](#2-工程目录结构与前后端文件清单)
3. [数据库详细设计](#3-数据库详细设计)
4. [跨模块 Java 契约与 REST API 详细规范](#4-跨模块-java-契约与-rest-api-详细规范)
5. [五大核心子模块详细设计与关键代码实现](#5-五大核心子模块详细设计与关键代码实现)
6. [产品交互设计与用户操作流程（UX & UAT 规范）](#6-产品交互设计与用户操作流程ux--uat-规范)
7. [四周开发排期与任务级 TDD 实施蓝图](#7-四周开发排期与任务级-tdd-实施蓝图)
8. [自动化测试策略与端到端验收矩阵](#8-自动化测试策略与端到端验收矩阵)
9. [G1 小组评审待确认清单与开发就绪度评估](#9-g1-小组评审待确认清单与开发就绪度评估)
10. [高频坑点避坑清单与期末答辩素材归档](#10-高频坑点避坑清单与期末答辩素材归档)

---

## 1. 模块定位、边界红线与任务全景

### 1.1 角色定位与绝对职责红线

成员四负责整个报修闭环的**后半程质量控制与自动化运维支撑**，涵盖 5 个后端子模块（`evaluation`、`notification`、`sla`、`analytics`、`audit`）、4 个前端视图域（`quality`、`notification`、`analytics`、`audit`）以及 6 张 MySQL 核心表。

```mermaid
flowchart LR
    subgraph M4["M4：验收评价与自动化运维"]
        EV["evaluation<br/>验收 / 返修 / 评价"]
        NT["notification<br/>站内消息 / 催办 / 补扫"]
        SLA["sla<br/>规则快照 / 定时扫描 / 超时重派"]
        AN["analytics<br/>多维度统计 / ECharts"]
        AU["audit<br/>@OperationLog / @PerformanceMonitor"]
    end

    M1["M1 安全与基础<br/>IdentityService / @RateLimit"]
    M2["M2 工单与调度<br/>WorkOrderService / DispatchService / order_flow"]
    M3["M3 维修与库存<br/>MaintenanceQueryService / InventoryQueryService"]

    EV -->|"lockForBusiness + transition(共享事务)"| M2
    EV -->|"requireActor"| M1
    EV -.->|"EvaluationQueryService.workerQuality()"| M2

    SLA -->|"DispatchService.reassignExpired()"| M2
    SLA -.->|"SlaRuleService.resolve()"| M2
    SLA -->|"NotificationService.publish()"| NT

    NT -->|"补扫 order_flow"| M2
    NT -->|"催办限流 @RateLimit"| M1
    M1 & M2 & M3 -.->|"publish() 提交后事件"| NT

    AN -->|"只读聚合统计 / InventoryQueryService.cost()"| M2 & M3
    AU -.->|"Spring AOP 织入关键业务方法"| M1 & M2 & M3 & M4
```

开发过程中必须死守以下 **6 条架构红线**：

1. **绝不直接修改其他模块表**：M4 禁止对 `repair_order`、`worker_profile`、`repair_record`、`material*` 等表执行 `INSERT/UPDATE/DELETE`。工单验收通过/返修流转、接单超时重派，**必须**调用 M2 的 `WorkOrderService` 和 `DispatchService`。
2. **只读跨表聚合原则**：`AnalyticsMapper` 允许对 M2（`repair_order`、`dispatch_record`）与 M3（`repair_record`、`material_request_detail`、`stock_record`）执行**只读**关联与聚合查询，严禁加 `FOR UPDATE` 行锁或执行任何写操作。
3. **标识严格区分**：`worker_id` 一律引用 M1 的 `worker_profile.id`；`reporter_id` / `receiver_id` / `actor_user_id` 一律引用 `sys_user.id`，严禁混用。
4. **评价不阻塞关闭**：工单在验收通过时即进入终态 `COMPLETED` 并由 M2 释放维修人员 `active_count`；服务评价是 `COMPLETED` 后的独立动作，用户不评价不得影响工单闭环。
5. **审计不替代业务流转**：`operation_log`（M4）记录方法级安全审计与耗时，不能替代 `order_flow`（M2）的状态流转事实；业务事务回滚时，`operation_log` 绝不能被记录为 `SUCCESS`。
6. **不越界侵入**：M4 不修改 M1 的 JWT/Security 过滤器链逻辑，也不介入 M3 的库存扣减与领用事务逻辑。

### 1.2 任务清单、优先级与工时规划（共 85h）

| 任务编号 | 优先级 | 核心交付范围 | 规划工时 | 对应课程知识 | 企业级创新点 | 验收标准摘要 |
|---|---|---|---:|---|---|---|
| **M4-01** | **P0** | 验收（通过/返修）、返修历史查看、星级评价与质量分计算 | 16h | Spring `@Transactional`、IoC/DI、MyBatis 基础映射 | 跨模块共享事务与严格锁序、质量分样本量口径 | 仅报修人可验收；同轮次仅验收一次；与 M2 状态原子提交；评价不阻塞关闭 |
| **M4-02** | **P0** | Spring AOP `@OperationLog` 与 `@PerformanceMonitor` 切面、日志查询 | 14h | Spring AOP（`@Aspect`、`@Pointcut`、`@Around`、动态代理） | 事务感知审计（`TransactionSynchronization` 防回滚误记）、敏感数据脱敏 | 标注方法自动记录人/动作/对象/耗时/结果；回滚不记成功；不泄漏密钥隐私 |
| **M4-03** | **P0** | 基础统计 SQL（总量/完成率/类型分布）与 ECharts 基础看板 | 14h | MyBatis `Mapper.xml`、`resultMap`、动态 SQL（`<if>/<where>/<choose>`） | 粒度预聚合防多表 JOIN 计数翻倍、分母防零处理 | 看板数字与 SQL 手算 100% 一致；分母为 0 正常提示无数据 |
| **M4-04** | **P1** | 站内通知、未读角标轮询、催办限流、统一事件键与停机水位线补扫 | 13h | Spring 事件模型、`@TransactionalEventListener` | 统一 `event_key` 消重 + 单调 `flow_id` 水位线补扫（停机可恢复） | 实时+补扫仅插 1 条；停机恢复 0 漏发；催办 30 分钟限流生效 |
| **M4-05** | **P1** | SLA 规则版本化、事件状态机、指数退避恢复、跨轮重派上限 | 14h | Spring IoC（可注入 `Clock`）、`@Scheduled` 任务调度 | `PENDING/RETRY_WAIT` 退避恢复、跨轮连续重派计数与并发接单竞态安全处理 | 固定 `Clock` 扫描 3 次重复提醒为 0；跨轮连续重派 2 次升级；瞬时异常可恢复 |
| **M4-06** | **P1** | 9 大质量/成本/效率/调度指标全量报表 + M4 独立技术实验（5 项） | 10h | MyBatis 复杂聚合 XML、JUnit 5 集成测试 | Fail-Closed 校区隔离、只读多粒度聚合分析、可复现科学对照实验 | 支持日期/校区过滤；5 项独立实验数据与报告真实可复现 |
| **M4-07** | **P2** | CSV 报表导出（防公式注入）、高级性能看板、多级超时升级 | 4h | 安全编码、流式响应 | CSV 公式注入转义（`=+-\t\r`） | 仅导出授权校区范围；不影响 P0/P1 交付进度 |

> 注：以上工时合计 85h（与总计划第 12.2 节对齐）；P2 仅在 G3（P0 + P1 + 五项实验）全部验收通过且时间充裕时实施。

### 1.3 老师 PPT 知识点精确映射（期末报告与答辩依据）

| 课件章节 | 课程核心知识点 | M4 具体代码落点 |
|---|---|---|
| **Week 10–11**：MyBatis 核心配置 | `Mapper` 接口与 XML 绑定、`resultMap` 自定义映射、`<sql>/<include>` 复用字段 | `AnalyticsMapper.xml`、`OperationLogMapper.xml`、`SlaEventMapper.xml` |
| **Week 12**：动态 SQL（第 4 页） | `<where>`、`<if>`、`<choose>/<when>/<otherwise>`、`<foreach>` | `AnalyticsMapper.xml` 按日期区间/校区/状态动态过滤；`NotificationMapper.xml` 批量标记已读 |
| **Week 13**：Spring 框架（第 4–8 页） | IoC/DI（构造器注入、`Clock` Bean 注入）、声明式 `@Transactional` 传播行为 | `REQUIRES_NEW` 独立审计写入 vs `REQUIRED` 验收共享事务 |
| **Week 14**：Spring AOP（第 5–6、24 页） | `@Aspect`、`@Pointcut`、`@Around`、`@AfterThrowing`、JDK/CGLIB 动态代理与自调用失效原理 | `OperationLogAspect` 环绕通知采集耗时与异常；通过独立 `OperationLogWriter` Bean 规避代理自调用失效 |
| **Week 15**：SSM 框架整合（第 4–5 页） | Controller–Service–Mapper 三层调用规范与显式接口解耦 | `EvaluationController` → `EvaluationService` → `RepairEvaluationMapper` + 跨模块 Service 接口注入 |

---

## 2. 工程目录结构与前后端文件清单

### 2.1 后端目录结构（Java 17 / Spring Boot 3.x）

统一根包：`com.dhu.fix`。M4 仅在以下目录新增或修改文件（公共 `ClockConfig` 归属待 G1 确认）：

```text
backend/src/
├── main/
│   ├── java/com/dhu/fix/
│   │   ├── config/
│   │   │   └── TimeClockConfig.java              # 提供全局 UTC Clock Bean（测试可替换）
│   │   └── modules/
│   │       ├── evaluation/                       # 【M4】验收、返修申请与服务评价
│   │       │   ├── contracts/
│   │       │   │   ├── EvaluationQueryService.java
│   │       │   │   └── WorkerQualitySummary.java
│   │       │   ├── controller/
│   │       │   │   └── EvaluationController.java
│   │       │   ├── dto/
│   │       │   │   ├── InspectionSubmitRequest.java
│   │       │   │   └── EvaluationSubmitRequest.java
│   │       │   ├── vo/
│   │       │   │   ├── AcceptanceRecordVO.java
│   │       │   │   └── EvaluationVO.java
│   │       │   ├── entity/
│   │       │   │   ├── RepairAcceptance.java
│   │       │   │   └── RepairEvaluation.java
│   │       │   ├── mapper/
│   │       │   │   ├── RepairAcceptanceMapper.java
│   │       │   │   └── RepairEvaluationMapper.java
│   │       │   └── service/
│   │       │       ├── AcceptanceService.java
│   │       │       ├── EvaluationService.java
│   │       │       └── impl/
│   │       │           ├── AcceptanceServiceImpl.java
│   │       │           ├── EvaluationServiceImpl.java
│   │       │           └── EvaluationQueryServiceImpl.java
│   │       ├── notification/                     # 【M4】站内消息、催办与事件补扫
│   │       │   ├── contracts/
│   │       │   │   ├── NotificationService.java
│   │       │   │   └── NotificationCommand.java
│   │       │   ├── controller/
│   │       │   │   └── NotificationController.java
│   │       │   ├── dto/
│   │       │   │   └── NotificationQuery.java
│   │       │   ├── vo/
│   │       │   │   └── NotificationVO.java
│   │       │   ├── entity/
│   │       │   │   └── Notification.java
│   │       │   ├── event/
│   │       │   │   └── OrderNotificationDomainEvent.java
│   │       │   ├── mapper/
│   │       │   │   └── NotificationMapper.java
│   │       │   ├── task/
│   │       │   │   └── OrderFlowNotificationCompensator.java
│   │       │   └── service/
│   │       │       ├── UrgeService.java
│   │       │       └── impl/
│   │       │           ├── NotificationServiceImpl.java
│   │       │           └── UrgeServiceImpl.java
│   │       ├── sla/                              # 【M4】SLA 规则快照与定时扫描
│   │       │   ├── contracts/
│   │       │   │   ├── SlaRuleService.java
│   │       │   │   └── SlaDeadline.java
│   │       │   ├── controller/
│   │       │   │   └── SlaAdminController.java
│   │       │   ├── dto/
│   │       │   │   ├── SlaRuleUpdateRequest.java
│   │       │   │   └── SlaEventQuery.java
│   │       │   ├── vo/
│   │       │   │   ├── SlaRuleVO.java
│   │       │   │   └── SlaEventVO.java
│   │       │   ├── enums/
│   │       │   │   ├── SlaPhase.java
│   │       │   │   ├── SlaEventType.java
│   │       │   │   └── SlaEventStatus.java
│   │       │   ├── entity/
│   │       │   │   ├── SlaRule.java
│   │       │   │   └── SlaEvent.java
│   │       │   ├── mapper/
│   │       │   │   ├── SlaRuleMapper.java
│   │       │   │   └── SlaEventMapper.java
│   │       │   ├── task/
│   │       │   │   └── SlaScanTask.java
│   │       │   └── service/
│   │       │       ├── SlaEventService.java
│   │       │       └── impl/
│   │       │           ├── SlaRuleServiceImpl.java
│   │       │           └── SlaEventServiceImpl.java
│   │       ├── analytics/                        # 【M4】多维度统计分析
│   │       │   ├── controller/
│   │       │   │   └── AnalyticsController.java
│   │       │   ├── dto/
│   │       │   │   └── StatisticsQuery.java
│   │       │   ├── vo/
│   │       │   │   ├── OverviewStatisticsVO.java
│   │       │   │   ├── FaultCategoryStatVO.java
│   │       │   │   ├── TrendPointVO.java
│   │       │   │   ├── WorkerEfficiencyVO.java
│   │       │   │   └── MaterialCostStatVO.java
│   │       │   ├── mapper/
│   │       │   │   └── AnalyticsMapper.java
│   │       │   ├── util/
│   │       │   │   └── CsvFormulaSanitizer.java  # P2：CSV 公式注入防护
│   │       │   └── service/
│   │       │       ├── AnalyticsService.java
│   │       │       └── impl/AnalyticsServiceImpl.java
│   │       └── audit/                            # 【M4】Spring AOP 审计与性能监控
│   │           ├── annotation/
│   │           │   ├── OperationLog.java
│   │           │   └── PerformanceMonitor.java
│   │           ├── aspect/
│   │           │   └── OperationLogAspect.java   # @Order(LOWEST_PRECEDENCE - 10) 包在事务外层
│   │           ├── controller/
│   │           │   └── OperationLogController.java
│   │           ├── dto/
│   │           │   └── OperationLogQuery.java
│   │           ├── vo/
│   │           │   └── OperationLogVO.java
│   │           ├── entity/
│   │           │   └── OperationLogEntity.java
│   │           ├── mapper/
│   │           │   └── OperationLogMapper.java
│   │           ├── util/
│   │           │   └── SensitiveDataMasker.java
│   │           └── service/
│   │               ├── OperationLogQueryService.java
│   │               ├── OperationLogWriter.java   # 独立 Bean，REQUIRES_NEW 隔离持久化
│   │               └── impl/OperationLogQueryServiceImpl.java
│   └── resources/mapper/
│       ├── evaluation/
│       │   ├── RepairAcceptanceMapper.xml
│       │   └── RepairEvaluationMapper.xml
│       ├── notification/
│       │   └── NotificationMapper.xml
│       ├── sla/
│       │   ├── SlaRuleMapper.xml
│       │   └── SlaEventMapper.xml
│       ├── analytics/
│       │   └── AnalyticsMapper.xml               # 重点：9 大指标 + 故障分布只读动态 SQL
│       └── audit/
│           └── OperationLogMapper.xml
└── test/java/com/dhu/fix/modules/
    ├── stub/                                     # 仅限 test：M1/M2/M3 接口测试替身
    ├── evaluation/AcceptanceTransactionIT.java
    ├── sla/SlaIdempotencyIT.java
    ├── notification/NotificationCompensationIT.java
    ├── audit/AuditTransactionIT.java
    └── analytics/AnalyticsMapperIT.java
```

### 2.2 前端目录结构（Vue 3 + TypeScript + Element Plus + ECharts）

```text
frontend/src/
├── api/
│   ├── evaluation.ts          # 验收、返修历史、评价接口
│   ├── notification.ts        # 消息分页、未读数、已读标记、催办接口
│   ├── sla.ts                 # SLA 规则查询/更新、超时事件查询
│   ├── analytics.ts           # 概览、趋势、人员效率、材料成本统计接口
│   └── audit.ts               # 操作日志分页查询
├── router/modules/
│   └── m4-quality.ts          # 独立路由模块，由主路由 router/index.ts 导入
└── views/
    ├── quality/
    │   ├── InspectionModal.vue        # 报修人验收弹窗（通过 / 驳回返修必填原因）
    │   ├── EvaluationModal.vue        # 三维五星评价弹窗
    │   └── ReworkTimeline.vue         # 多轮返修与验收历史时间线组件
    ├── notification/
    │   ├── NotificationCenter.vue     # 站内消息中心（类型筛选、标记已读、跳转工单）
    │   └── NotificationBell.vue       # 顶栏未读角标轮询组件（无 WebSocket）
    ├── analytics/
    │   ├── OverviewDashboard.vue      # ECharts 综合看板（日期/校区过滤、零分母占位）
    │   ├── WorkerEfficiencyView.vue   # 维修人员效率与满意度排行
    │   ├── MaterialCostView.vue       # 物料净成本分析视图
    │   ├── SlaRuleConfigView.vue      # SLA 规则版本管理（SYS_ADMIN / LOGISTICS_ADMIN）
    │   └── SlaEventListView.vue       # 超时事件追踪与重派状态视图
    └── audit/
        └── OperationLogView.vue       # 操作审计日志检索与耗时高亮视图
```

### 2.3 Git 协作与交叉评审规范

- **工作分支**：主开发分支为 `feature/m4-quality`，建议按子任务拆分子分支（如 `feature/m4-01-evaluation`、`feature/m4-02-audit`），自测通过后合并入 `feature/m4-quality`，再发起向 `develop` 的 PR。
- **Commit 规范**：严格按功能/测试小步提交，例如：
  - `test(evaluation): add failing integration test for acceptance rework transaction`
  - `feat(audit): implement transaction-aware OperationLogAspect with masking`
  - `feat(sla): add idempotent SlaScanTask with injectable Clock`
- **交叉评审矩阵**：**M3 评审 M4**（重点审查统计口径、物料成本引用、事务回滚与锁顺序）；**M4 评审 M1**（重点审查安全审计切面接入、`@RateLimit` 注解与敏感数据脱敏）。

---

## 3. 数据库详细设计

> 完整可执行建表脚本见：[04_quality.sql](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/sql/migrations/04_quality.sql)。

### 3.1 模块 ER 关系图

```mermaid
erDiagram
    REPAIR_ORDER ||--o{ REPAIR_ACCEPTANCE : "order_id + repair_round 唯一验收"
    REPAIR_ORDER ||--o| REPAIR_EVALUATION : "order_id 唯一评价"
    REPAIR_ORDER ||--o{ SLA_EVENT : "order_id 超时监控"
    REPAIR_ORDER ||--o{ NOTIFICATION : "order_id 关联消息"
    SYS_USER ||--o{ REPAIR_ACCEPTANCE : "reporter_id 发起验收"
    SYS_USER ||--o{ REPAIR_EVALUATION : "reporter_id 提交评价"
    WORKER_PROFILE ||--o{ REPAIR_EVALUATION : "worker_id 被评价档案"
    SYS_USER ||--o{ NOTIFICATION : "receiver_id 接收消息"
    SYS_USER ||--o{ OPERATION_LOG : "actor_user_id 操作人"

    REPAIR_ACCEPTANCE {
        bigint id PK
        bigint order_id
        int repair_round
        bigint reporter_id
        tinyint passed
        varchar reason
        datetime created_at
    }
    REPAIR_EVALUATION {
        bigint id PK
        bigint order_id UK
        bigint reporter_id
        bigint worker_id
        tinyint speed_score
        tinyint attitude_score
        tinyint quality_score
        varchar content
    }
    NOTIFICATION {
        bigint id PK
        bigint receiver_id
        bigint order_id
        varchar event_key
        varchar type
        varchar content
        datetime read_at
    }
    SLA_RULE {
        bigint id PK
        varchar priority
        int version
        int accept_minutes
        int repair_minutes
        tinyint enabled
    }
    SLA_EVENT {
        bigint id PK
        bigint order_id
        int repair_round
        varchar event_key UK
        bigint phase_version
        varchar event_type
        varchar status
        int retry_count
        datetime next_retry_at
        varchar last_error
        datetime deadline
        datetime detected_at
    }
    OPERATION_LOG {
        bigint id PK
        bigint actor_user_id
        varchar action
        varchar target_type
        varchar target_id
        varchar outcome
        bigint duration_ms
        varchar trace_id
        varchar error_type
        varchar summary
        datetime occurred_at
    }
```

### 3.2 表结构与约束详述

以下 DDL 与 [04_quality.sql](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/sql/migrations/04_quality.sql) 保持完全一致：

1. **`repair_acceptance`（维修验收记录表）**
   - 唯一索引：`uk_acceptance_order_round (order_id, repair_round)` —— 数据库层保证同一工单同一维修轮次最多只能验收一次。
   - 约束与业务规则：`CHECK (passed = 1 OR (reason IS NOT NULL AND CHAR_LENGTH(TRIM(reason)) > 0))` 与 DTO 校验保持一致；若并发双提交，第二条触发 `DuplicateKeyException` 并映射为 `409 Conflict`。
2. **`repair_evaluation`（维修服务评价表）**
   - 唯一索引：`uk_evaluation_order (order_id)` —— 每张工单最多评价一次。
   - 评分约束：`CHECK (speed_score BETWEEN 1 AND 5)`、`attitude_score`、`quality_score` 同理。
   - 关键外键语义：`worker_id` 存的是 M2 `OrderSnapshot.workerId()`（即 `worker_profile.id`），**严禁写入 `sys_user.id`**。
3. **`notification`（站内通知表）**
   - 唯一索引：`uk_notification_event_receiver (event_key, receiver_id)` —— 实时 `AFTER_COMMIT` 与 `order_flow` 水位线补扫使用完全一致的 `event_key`，确保同一事件对同一用户最多生成一条通知。
   - 查询索引：`idx_notification_receiver_read_time (receiver_id, read_at, created_at)` —— 支撑个人未读消息角标计数与按时间倒序分页。
4. **`sla_rule`（SLA 时限规则版本表）**
   - 唯一索引：`uk_sla_rule_priority_version (priority, version)`。
   - 初始模拟种子值：`URGENT`（接单 15m / 维修 120m）、`HIGH`（60m / 480m）、`NORMAL`（240m / 2880m），`version = 1`。
   - 版本隔离原则：更新配置时仅 `SYS_ADMIN` 可操作，在事务内停用旧版并插入 `version + 1`，**不回溯更新**已派单/维修中工单的 `deadline` 快照。
5. **`sla_event`（SLA 超时与提醒事件表）**
   - 唯一索引：`uk_sla_event_key (event_key)`，格式固定为 `{orderId}:{repairRound}:{phaseVersion}:{eventType}`。
   - 关键新增字段：`repair_round`（用于区分同周期内连续跨轮重派与返修后重置）、`next_retry_at` 与 `last_error`（用于瞬时异常指数退避恢复）。
   - `retry_count` 严格定义：**仅统计事件自身瞬时故障重试次数（上限 3 次）**，与业务上“单次交付周期内接单超时最多自动重派 2 次”完全解耦。
   - 辅助索引：`idx_sla_event_order_round_type (order_id, event_type, status, repair_round)` 与 `idx_sla_event_retry_scan (status, next_retry_at)`。
6. **`operation_log`（操作审计日志表）**
   - Append-Only（只追加）：无 `updated_at`，不提供删除/修改接口。
   - 索引：`idx_oplog_actor_occurred (actor_user_id, occurred_at)`、`idx_oplog_trace (trace_id)`、`idx_oplog_action_occurred (action, occurred_at)`。
   - 存储约定：所有时间字段均使用 `DATETIME(3)` 存储 **UTC** 时间。

---

## 4. 跨模块 Java 契约与 REST API 详细规范

### 4.1 M4 对外暴露的 Java 契约（`contracts/`）

> 以下接口均由 M4 实现并注册为 Spring Bean，供 M1/M2/M3 通过构造器注入调用。

```java
package com.dhu.fix.modules.evaluation.contracts;

import java.util.OptionalInt;

/**
 * M4 对外暴露的维修人员历史质量查询接口（供 M2 智能派单评分使用）。
 * 注意：M4 只负责计算质量得分，派单算法与权重由 M2 掌控。
 */
public interface EvaluationQueryService {

    /**
     * 获取维修人员历史质量分（0-100 整数）。
     * 口径：round(avg((speed_score + attitude_score + quality_score) / 3.0) * 20)。
     * 当该维修人员尚无有效评价时，返回 OptionalInt.empty()（由 M2 按默认 80 分处理）。
     *
     * @param workerId 维修人员档案ID（worker_profile.id）
     */
    OptionalInt workerQuality(long workerId);

    /**
     * 扩展摘要查询：同时返回有效评价数量，供 G1 评审确认低样本量平滑策略时使用。
     */
    WorkerQualitySummary workerQualitySummary(long workerId);
}
```

```java
package com.dhu.fix.modules.evaluation.contracts;

import java.util.OptionalInt;

public record WorkerQualitySummary(
        OptionalInt qualityScore,
        long validEvaluationCount
) {}
```

```java
package com.dhu.fix.modules.sla.contracts;

import java.time.Instant;

/**
 * M4 对外暴露的 SLA 时限快照计算接口（供 M2 状态流转时计算 deadline）。
 */
public interface SlaRuleService {

    /**
     * 根据工单优先级、目标阶段和阶段开始时间，解析最新启用的 SLA 规则并计算截止时间快照。
     *
     * @param priority 优先级：URGENT / HIGH / NORMAL
     * @param phase    阶段：ACCEPT（接单阶段）/ REPAIR（维修阶段）
     * @param start    阶段开始时间（UTC Instant）
     */
    SlaDeadline resolve(String priority, String phase, Instant start);
}
```

```java
package com.dhu.fix.modules.sla.contracts;

import java.time.Instant;

public record SlaDeadline(
        Instant deadline,
        int ruleVersion
) {}
```

```java
package com.dhu.fix.modules.notification.contracts;

/**
 * M4 对外暴露的站内消息发布接口。
 * 约束：调用方在事务内调用时，通知落库将在事务提交后（AFTER_COMMIT）执行，
 * 并通过 (event_key, receiver_id) 唯一键幂等去重，不回滚主业务事务。
 */
public interface NotificationService {

    void publish(NotificationCommand command);
}
```

```java
package com.dhu.fix.modules.notification.contracts;

public record NotificationCommand(
        String eventKey,
        long receiverId,
        Long orderId,
        String type,
        String content
) {}
```

```java
package com.dhu.fix.modules.audit.annotation;

import java.lang.annotation.*;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface OperationLog {
    /** 操作动作标识，如 ACCEPTANCE_SUBMIT, SLA_RULE_UPDATE */
    String action();
    /** 目标资源类型，如 REPAIR_ORDER, SLA_RULE */
    String targetType();
    /** 提取目标 ID 的 SpEL 表达式，如 "#orderId" 或 "#request.orderId()" */
    String targetIdSpel() default "";
    /** 可选：显式白名单摘要 SpEL 表达式（优先于默认参数遍历，确保无非白名单字段泄密） */
    String summarySpel() default "";
}
```

```java
package com.dhu.fix.modules.audit.annotation;

/**
 * 审计摘要白名单契约：M4 请求 DTO 实现该接口，仅显式输出脱敏安全字段。
 */
public interface AuditSummaryProvider {
    String toAuditSummary();
}
```

```java
package com.dhu.fix.modules.audit.annotation;

import java.lang.annotation.*;

@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface PerformanceMonitor {
    /** 慢方法告警阈值（毫秒），默认 500ms */
    long thresholdMs() default 500L;
}
```

### 4.2 M4 依赖的跨模块接口与并行开发 Test Double 策略

在 G1 契约冻结、但 M1/M2/M3 尚未提交真实实现之前，M4 的业务单元测试与模块集成测试通过 `src/test/java/com/dhu/fix/modules/stub/` 下的 `@TestConfiguration` 替身完成闭环；**严禁将测试替身放入 `src/main`**。

| 提供方 | M4 依赖的接口 / 注解 | M4 调用场景 | G1 前并行 Stub 方案（仅限 `src/test`） |
|---|---|---|---|
| **M1** | `IdentityService.requireActor()` | 获取当前登录人 `Actor(userId, roles, system)` | `TestIdentityStub`：通过 `ThreadLocal<Actor>` 切换报修人/后勤/系统管理员身份 |
| **M1** | `WorkerDirectoryService.findUserIdByWorkerId(long)` *(待 G1 确认)* | 将 `worker_profile.id` 解析为 `sys_user.id` 发送通知 | `TestDirectoryStub`：内存映射 `workerId -> userId` |
| **M1** | `AdminScopeService.listCampusIds(long userId)` *(待 G1 确认)* | 解析 `LOGISTICS_ADMIN` 管辖校区列表与校区管理员清单 | `TestDirectoryStub`：支持测试多校区/空校区集合场景 |
| **M1** | `@RateLimit(...)` | `UrgeServiceImpl` 催办接口每工单 30 分钟限流 1 次 | 测试中校验注解元数据存在；Redis 限流集成在首次联调验证 |
| **M2** | `WorkOrderQueryService.requireVisible(id, actor)` | 查询验收/评价/催办前置信息与权限校验 | `InMemoryWorkOrderStub`：内存维护可配置状态与归属关系的 `OrderSnapshot` |
| **M2** | `WorkOrderQueryService.findSlaCandidates(...)` & `listFlowsAfter(...)` *(待 G1 确认)* | `SlaScanTask` 读取待监控工单；`OrderFlowNotificationCompensator` 按 `flowId` 水位线补扫 | `InMemoryWorkOrderStub`：返回测试工单快照与模拟 `order_flow` 列表 |
| **M2** | `WorkOrderService.lockForBusiness(orderId, actor)` | 验收事务内锁定工单并校验状态与归属 | `InMemoryWorkOrderStub`：校验 `status == TO_ACCEPT` 与 `reporterId` |
| **M2** | `WorkOrderService.transition(cmd, actor)` | 验收通过（`ACCEPT_RESULT`）或返修（`REQUEST_REWORK`） | `InMemoryWorkOrderStub`：更新内存状态与 `version + 1` 并记录流转 |
| **M2** | `DispatchService.reassignExpired(id, expectedVersion, actor)` | `SlaScanTask` 接单超时自动重派（带系统 `Actor`） | `InMemoryWorkOrderStub`：支持模拟成功、`CONFLICT`、`NO_CANDIDATE`、`MAX_RETRY_EXCEEDED` |
| **M3** | `InventoryQueryService.cost(orderId, actor)` | 看板交叉核对单工单维修净成本 | `StubInventoryQueryService`：返回固定 `BigDecimal` |

> **需在 G1 会议明确的两个只读查询契约**（详见第 9 章）：
> 1. `SlaScanTask` 如何批量读取待扫描工单快照（建议由 M2 `WorkOrderQueryService` 提供只读方法 `findSlaCandidates(...)`）。
> 2. `OrderFlowNotificationCompensator` 如何按递增 `flowId` 水位线批量扫描 `order_flow`（建议由 M2 提供只读方法 `listFlowsAfter(long lastFlowId, int limit)`）。

### 4.3 REST API 详细定义（统一前缀 `/api`）

统一成功响应包：
```json
{ "code": 200, "message": "操作成功", "data": {} }
```
统一分页 `data`：`{ "records": [], "total": 0, "page": 1, "size": 20 }`（`page` 从 1 起，`size` 最大 100）。

统一错误响应包（与 `traceId` 审计联动，禁止泄漏 SQL、堆栈或 Token）：
```json
{
  "code": 409,
  "message": "工单版本已变更，请刷新后重试",
  "traceId": "4f8d92c1e6a34b21",
  "errors": []
}
```

| 异常场景 | HTTP 状态码 | 触发条件示例 | 前端处理约定 |
|---|---|---|---|
| 参数校验失败 / 非法枚举 | `400` | 评分超出 1–5、返修未填 `reason`、`startDate > endDate` | `errors` 展示字段提示 |
| 未登录 / Token 失效 | `401` | 匿名访问受保护接口 | Axios 拦截器跳转登录页 |
| 角色越权 / 校区越权 | `403` | 非报修人验收、`LOGISTICS_ADMIN` 查非管辖校区或写全局 SLA | 提示“无操作权限” |
| 资源不存在或防越权隐藏 | `404` | 工单不存在、点击他人通知 ID | 提示“资源不存在” |
| 状态冲突 / 并发冲突 / 重复提交 | `409` | 重复验收、重复评价、非 `TO_ACCEPT` 验收、`expectedVersion` 过期 | 提示并引导刷新最新状态 |
| 催办触发限流 | `429` | 同一工单 30 分钟内第 2 次催办 | 提示“催办过于频繁，请稍后再试” |
| 下游依赖不可用 | `503` | Redis 限流器不可用（催办拒绝绕过）或数据库超时 | 提示“服务暂不可用，请重试” |
| 未知系统异常 | `500` | 未预期服务端异常 | 展示通用报错与 `traceId` 复制按钮 |

| 接口路由 | 方法 | 允许角色 | 请求 DTO / 参数 | 响应 VO / 核心约束 |
|---|---|---|---|---|
| `/api/orders/{id}/inspection` | `POST` | `REPORTER`（仅本人） | `InspectionSubmitRequest` | 返回 `AcceptanceRecordVO`；仅 `TO_ACCEPT` 可提交；`passed=false` 时 `reason` 必填；与 M2 状态流转同事务 |
| `/api/orders/{id}/acceptances` | `GET` | 本人 / 相关 `WORKER` / 管理员 | Path `id` | 返回 `List<AcceptanceRecordVO>`（多轮返修历史，按 `repairRound` 升序） |
| `/api/orders/{id}/evaluation` | `POST` | `REPORTER`（仅本人） | `EvaluationSubmitRequest` | 返回 `EvaluationVO`；仅 `COMPLETED` 后允许提交一次；重复提交返回 `409` |
| `/api/orders/{id}/evaluation` | `GET` | 本人 / 被评价 `WORKER` / 管理员 | Path `id` | 固定返回 `200 OK`；已评价返回 `EvaluationVO`，未评价固定返回 `data: null`（无权/无单返回 `403/404`） |
| `/api/orders/{id}/urge` | `POST` | `REPORTER`（仅本人） | Path `id` | 仅未终态可催办；挂 `@RateLimit`（单工单 30 分钟 1 次），超频 `429` |
| `/api/notifications` | `GET` | 已登录任意角色 | `unreadOnly`, `type`, `page`, `size` | 严格返回标准分页 `PageResult<NotificationVO>`（仅 `receiver_id == actor.userId()`） |
| `/api/notifications/unread-count` *(G1 确认扩展)* | `GET` | 已登录任意角色 | 无 | 返回 `{ "unreadCount": 3 }`，专供顶栏每 30 秒轮询，不破坏分页接口契约 |
| `/api/notifications/{id}/read` | `PATCH` | 已登录（仅本人消息） | Path `id` | 幂等更新 `read_at = now(UTC)` 并返回 `NotificationVO`；他人消息返回 `403/404` |
| `/api/admin/sla-rules` | `GET` | `LOGISTICS_ADMIN`, `SYS_ADMIN` | 可选 `priority`, `enabledOnly` | 返回版本化 `List<SlaRuleVO>`（只读查看） |
| `/api/admin/sla-rules` | `PUT` | **`SYS_ADMIN`（仅全局系统管理员）** | `SlaRuleUpdateRequest` | 递增写入新版本 `version + 1` 并停用旧版，不修改历史工单快照；`LOGISTICS_ADMIN` 调用返回 `403` |
| `/api/admin/sla-events` | `GET` | `SYS_ADMIN`（全局）, `LOGISTICS_ADMIN`（仅本校区） | `orderId`, `eventType`, `status`, `campusId`, `page`, `size` | 返回 `PageResult<SlaEventVO>`；后勤管理员强制叠加校区数据过滤 |
| `/api/statistics/overview` | `GET` | `SYS_ADMIN`（全局）, `LOGISTICS_ADMIN`（仅本校区） | `startDate`, `endDate`, `campusId` | 返回 9 项核心概览指标、样本量与故障类型分布 `faultCategoryDistribution` |
| `/api/statistics/trends` | `GET` | `SYS_ADMIN`（全局）, `LOGISTICS_ADMIN`（仅本校区） | `startDate`, `endDate`, `campusId`, `granularity` | 按日/周/月返回报修量、完成率趋势点 |
| `/api/statistics/workers` | `GET` | `SYS_ADMIN`（全局）, `LOGISTICS_ADMIN`（仅本校区） | `startDate`, `endDate`, `campusId` | 按维修人员返回接单耗时、维修耗时、返修率、满意度与评价样本数 |
| `/api/statistics/materials` | `GET` | `SYS_ADMIN`（全局）, `LOGISTICS_ADMIN`（仅本校区） | `startDate`, `endDate`, `campusId` | 返回物料消耗净成本排行与趋势 |
| `/api/statistics/export` *(P2)* | `GET` | `SYS_ADMIN`（全局）, `LOGISTICS_ADMIN`（仅本校区） | 同 `overview` 参数 | 导出 UTF-8 BOM CSV，启用公式注入转义 |
| `/api/admin/operation-logs` | `GET` | **`SYS_ADMIN`（仅全局系统管理员）** | `actorUserId`, `action`, `outcome`, `traceId`, `startTime`, `endTime`, `page`, `size` | 只读分页检索脱敏审计日志（符合总文档 3.1 全局审计边界） |

#### 核心请求 DTO 与响应 VO 定义示例

```java
package com.dhu.fix.common.result;

import java.util.List;

public record ErrorResponse(
        int code,
        String message,
        String traceId,
        List<FieldErrorDetail> errors
) {
    public record FieldErrorDetail(String field, String reason) {}
}
```

```java
package com.dhu.fix.modules.evaluation.vo;

import java.time.Instant;

public record AcceptanceRecordVO(
        long id, long orderId, int repairRound, long reporterId,
        boolean passed, String reason, Instant createdAt
) {
    public static AcceptanceRecordVO from(com.dhu.fix.modules.evaluation.entity.RepairAcceptance e) {
        return new AcceptanceRecordVO(
                e.getId(), e.getOrderId(), e.getRepairRound(), e.getReporterId(),
                Boolean.TRUE.equals(e.getPassed()), e.getReason(), e.getCreatedAt()
        );
    }
}

public record EvaluationVO(
        long id, long orderId, long reporterId, long workerId,
        int speedScore, int attitudeScore, int qualityScore, double avgScore,
        String content, Instant createdAt
) {}
```

```java
package com.dhu.fix.modules.analytics.vo;

import java.math.BigDecimal;
import java.util.List;

public record OverviewStatisticsVO(
        long totalOrders,
        long completedOrders,
        long validOrders,
        BigDecimal completionRate,           // 百分比 0-100，分母为0时 null
        BigDecimal autoDispatchSuccessRate,  // 百分比 0-100，分母为0时 null
        Double avgAcceptMinutes,             // 无数据 null
        Double avgRepairMinutes,             // 无数据 null
        BigDecimal slaComplianceRate,        // 百分比 0-100，分母为0时 null
        BigDecimal reworkRate,               // 百分比 0-100，分母为0时 null
        Double avgSatisfactionStar,          // 无评价 null
        long evaluationCount,
        BigDecimal totalMaterialCost,
        List<FaultCategoryStatVO> faultCategoryDistribution
) {}

public record FaultCategoryStatVO(long categoryId, String categoryName, long orderCount, BigDecimal ratioPercent) {}
```

```java
package com.dhu.fix.modules.evaluation.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record InspectionSubmitRequest(
        @NotNull(message = "expectedVersion 不能为空")
        Long expectedVersion,

        @NotNull(message = "passed 不能为空")
        Boolean passed,

        @Size(max = 500, message = "验收说明不能超过 500 字符")
        String reason
) {}
```

```java
package com.dhu.fix.modules.evaluation.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record EvaluationSubmitRequest(
        @NotNull @Min(1) @Max(5) Integer speedScore,
        @NotNull @Min(1) @Max(5) Integer attitudeScore,
        @NotNull @Min(1) @Max(5) Integer qualityScore,
        @Size(max = 1000, message = "评价内容不能超过 1000 字符") String content
) {}
```

```java
package com.dhu.fix.modules.sla.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record SlaRuleUpdateRequest(
        @NotBlank
        @Pattern(regexp = "URGENT|HIGH|NORMAL", message = "优先级必须为 URGENT/HIGH/NORMAL")
        String priority,

        @NotNull @Min(value = 1, message = "接单时限至少 1 分钟")
        Integer acceptMinutes,

        @NotNull @Min(value = 1, message = "维修时限至少 1 分钟")
        Integer repairMinutes
) {}
```

---

## 5. 五大核心子模块详细设计与关键代码实现

### 5.1 验收、返修与评价（`evaluation`）

#### 5.1.1 时序与事务边界

```mermaid
sequenceDiagram
    actor R as 报修人 (REPORTER)
    participant C as EvaluationController
    participant S as AcceptanceServiceImpl
    participant M2 as WorkOrderService (M2)
    participant DB as MySQL (同一事务)
    participant NT as NotificationService

    R->>C: POST /api/orders/{id}/inspection
    C->>S: submitInspection(orderId, req)
    Note over S,DB: 开启 @Transactional(rollbackFor = Exception.class)
    S->>M2: lockForBusiness(orderId, actor)
    M2->>DB: SELECT ... FROM repair_order FOR UPDATE
    M2-->>S: OrderSnapshot(status=TO_ACCEPT, round=k, version=v)
    S->>S: 校验 reporterId==actor.userId, status==TO_ACCEPT, !passed 时 reason 非空
    S->>DB: INSERT INTO repair_acceptance(order_id, repair_round, ...)
    alt passed == true
        S->>M2: transition(ACCEPT_RESULT, expectedVersion=v)
        M2->>DB: UPDATE repair_order SET status='COMPLETED', version=v+1 ... + INSERT order_flow + 释放容量
    else passed == false
        S->>M2: transition(REQUEST_REWORK, expectedVersion=v, reason=req.reason)
        M2->>DB: UPDATE repair_order SET status='REWORK', version=v+1 ... + INSERT order_flow
    end
    S->>NT: publish(OrderNotificationDomainEvent)
    Note over S,DB: 事务提交后 AFTER_COMMIT 异步/独立事务写入 notification
    S-->>C: AcceptanceRecordVO
```

#### 5.1.2 参考实现代码

```java
package com.dhu.fix.modules.evaluation.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.TransitionCommand;
import com.dhu.fix.common.exception.BusinessConflictException;
import com.dhu.fix.common.exception.ForbiddenException;
import com.dhu.fix.common.exception.ValidationException;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.evaluation.dto.InspectionSubmitRequest;
import com.dhu.fix.modules.evaluation.entity.RepairAcceptance;
import com.dhu.fix.modules.evaluation.mapper.RepairAcceptanceMapper;
import com.dhu.fix.modules.evaluation.service.AcceptanceService;
import com.dhu.fix.modules.evaluation.vo.AcceptanceRecordVO;
import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.contracts.NotificationService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

@Service
public class AcceptanceServiceImpl implements AcceptanceService {

    private final IdentityService identityService;
    private final WorkOrderService workOrderService;
    private final RepairAcceptanceMapper acceptanceMapper;
    private final NotificationService notificationService;
    private final Clock clock;

    public AcceptanceServiceImpl(IdentityService identityService,
                                 WorkOrderService workOrderService,
                                 RepairAcceptanceMapper acceptanceMapper,
                                 NotificationService notificationService,
                                 Clock clock) {
        this.identityService = identityService;
        this.workOrderService = workOrderService;
        this.acceptanceMapper = acceptanceMapper;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    @Override
    @OperationLog(action = "ORDER_INSPECTION", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    @Transactional(rollbackFor = Exception.class)
    public AcceptanceRecordVO submitInspection(long orderId, InspectionSubmitRequest req) {
        Actor actor = identityService.requireActor();
        if (Boolean.FALSE.equals(req.passed()) && !StringUtils.hasText(req.reason())) {
            throw new ValidationException("验收不通过时必须填写返修原因");
        }

        // 1. 严格遵循全局锁顺序：先由 M2 锁住工单行并做基础归属/状态前置检查
        OrderSnapshot snapshot = workOrderService.lockForBusiness(orderId, actor);
        if (!Objects.equals(snapshot.reporterId(), actor.userId())) {
            throw new ForbiddenException("仅原报修人可对该工单执行验收");
        }
        if (!"TO_ACCEPT".equals(snapshot.status())) {
            throw new BusinessConflictException("当前工单状态不允许验收：" + snapshot.status());
        }
        if (!Objects.equals(snapshot.version(), req.expectedVersion())) {
            throw new BusinessConflictException("工单版本已变更，请刷新后重试");
        }

        // 2. 写入验收记录，依赖 uk_acceptance_order_round (order_id, repair_round) 兜底防重
        Instant now = clock.instant();
        RepairAcceptance entity = new RepairAcceptance();
        entity.setOrderId(orderId);
        entity.setRepairRound(snapshot.repairRound());
        entity.setReporterId(actor.userId());
        entity.setPassed(Boolean.TRUE.equals(req.passed()));
        entity.setReason(req.reason() == null ? null : req.reason().trim());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            acceptanceMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessConflictException("当前维修轮次已存在验收记录，请勿重复提交");
        }

        // 3. 调用 M2 统一状态转换服务（与本事务共享同一 MySQL 连接，不直接改 repair_order）
        OrderAction action = Boolean.TRUE.equals(req.passed())
                ? OrderAction.ACCEPT_RESULT
                : OrderAction.REQUEST_REWORK;
        OrderSnapshot updated = workOrderService.transition(
                new TransitionCommand(orderId, snapshot.version(), action, null, entity.getReason()),
                actor
        );

        // 4. 注册提交后站内通知（使用全系统统一 event_key：order:{orderId}:v{orderVersion}:{action}，与补扫严格去重）
        if (snapshot.workerId() != null) {
            String msg = Boolean.TRUE.equals(req.passed())
                    ? "工单 #" + orderId + " 第 " + snapshot.repairRound() + " 轮维修已验收通过。"
                    : "工单 #" + orderId + " 第 " + snapshot.repairRound() + " 轮验收未通过，原因：" + entity.getReason();
            // 注意：接收者 userId 需通过 M1 WorkerDirectoryService.findUserIdByWorkerId 获取，详见 G1 待确认清单
            notificationService.publish(new NotificationCommand(
                    "order:" + orderId + ":v" + updated.version() + ":" + action.name(),
                    resolveWorkerUserId(snapshot.workerId()),
                    orderId,
                    "ORDER_PROGRESS",
                    msg
            ));
        }

        return AcceptanceRecordVO.from(entity);
    }

    private long resolveWorkerUserId(long workerProfileId) {
        // 待 G1 确认：通过 M1 WorkerDirectoryService 或 OrderSnapshot 扩展字段将 worker_profile.id 映射为 sys_user.id
        throw new UnsupportedOperationException("Pending G1 confirmation of workerId -> userId lookup");
    }
}
```

#### 5.1.3 质量评分与样本量计算（`EvaluationQueryServiceImpl`）

```java
package com.dhu.fix.modules.evaluation.service.impl;

import com.dhu.fix.modules.evaluation.contracts.EvaluationQueryService;
import com.dhu.fix.modules.evaluation.contracts.WorkerQualitySummary;
import com.dhu.fix.modules.evaluation.mapper.RepairEvaluationMapper;
import org.springframework.stereotype.Service;

import java.util.OptionalInt;

@Service
public class EvaluationQueryServiceImpl implements EvaluationQueryService {

    private final RepairEvaluationMapper evaluationMapper;

    public EvaluationQueryServiceImpl(RepairEvaluationMapper evaluationMapper) {
        this.evaluationMapper = evaluationMapper;
    }

    @Override
    public OptionalInt workerQuality(long workerId) {
        return workerQualitySummary(workerId).qualityScore();
    }

    @Override
    public WorkerQualitySummary workerQualitySummary(long workerId) {
        // SQL: SELECT COUNT(*) AS cnt, AVG((speed_score + attitude_score + quality_score) / 3.0) AS avg_star
        //      FROM repair_evaluation WHERE worker_id = #{workerId}
        WorkerScoreStats stats = evaluationMapper.selectWorkerScoreStats(workerId);
        if (stats == null || stats.validCount() == 0 || stats.avgStar() == null) {
            // 返回 empty，由 M2 派单默认按 80 分处理（默认值与低样本规则待 G1 确认）
            return new WorkerQualitySummary(OptionalInt.empty(), 0L);
        }
        int score = (int) Math.round(stats.avgStar() * 20.0);
        int bounded = Math.max(0, Math.min(100, score));
        return new WorkerQualitySummary(OptionalInt.of(bounded), stats.validCount());
    }

    public record WorkerScoreStats(long validCount, Double avgStar) {}
}
```

#### 5.1.4 独立服务评价提交（`EvaluationServiceImpl`）

```java
@Service
public class EvaluationServiceImpl implements EvaluationService {

    private final IdentityService identityService;
    private final WorkOrderQueryService workOrderQueryService;
    private final RepairEvaluationMapper evaluationMapper;
    private final Clock clock;

    public EvaluationServiceImpl(IdentityService identityService,
                                 WorkOrderQueryService workOrderQueryService,
                                 RepairEvaluationMapper evaluationMapper,
                                 Clock clock) {
        this.identityService = identityService;
        this.workOrderQueryService = workOrderQueryService;
        this.evaluationMapper = evaluationMapper;
        this.clock = clock;
    }

    @Override
    @OperationLog(action = "ORDER_EVALUATE", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    @Transactional(rollbackFor = Exception.class)
    public EvaluationVO submitEvaluation(long orderId, EvaluationSubmitRequest req) {
        Actor actor = identityService.requireActor();
        OrderSnapshot snapshot = workOrderQueryService.requireVisible(orderId, actor);
        if (!Objects.equals(snapshot.reporterId(), actor.userId())) {
            throw new ForbiddenException("仅原报修人可对该工单评价");
        }
        if (!"COMPLETED".equals(snapshot.status())) {
            throw new BusinessConflictException("仅已完成工单允许评价，当前状态：" + snapshot.status());
        }
        if (snapshot.workerId() == null) {
            throw new BusinessConflictException("工单未关联维修人员档案，无法评价");
        }

        Instant now = clock.instant();
        RepairEvaluation entity = new RepairEvaluation();
        entity.setOrderId(orderId);
        entity.setReporterId(actor.userId());
        entity.setWorkerId(snapshot.workerId()); // 必须为 worker_profile.id
        entity.setSpeedScore(req.speedScore());
        entity.setAttitudeScore(req.attitudeScore());
        entity.setQualityScore(req.qualityScore());
        entity.setContent(req.content() == null ? null : req.content().trim());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            evaluationMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessConflictException("该工单已完成评价，不可重复提交");
        }
        return EvaluationVO.from(entity);
    }
}
```

---

### 5.2 站内消息、催办与可靠投递（`notification`）

#### 5.2.1 事务提交后发布 + 幂等去重

```java
package com.dhu.fix.modules.notification.service.impl;

import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.contracts.NotificationService;
import com.dhu.fix.modules.notification.entity.Notification;
import com.dhu.fix.modules.notification.event.OrderNotificationDomainEvent;
import com.dhu.fix.modules.notification.mapper.NotificationMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;

@Service
public class NotificationServiceImpl implements NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationServiceImpl.class);

    private final ApplicationEventPublisher eventPublisher;
    private final NotificationMapper notificationMapper;
    private final Clock clock;

    public NotificationServiceImpl(ApplicationEventPublisher eventPublisher,
                                   NotificationMapper notificationMapper,
                                   Clock clock) {
        this.eventPublisher = eventPublisher;
        this.notificationMapper = notificationMapper;
        this.clock = clock;
    }

    @Override
    public void publish(NotificationCommand command) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            // 事务中发布 Spring 事件，确保主业务回滚时通知不会发出
            eventPublisher.publishEvent(new OrderNotificationDomainEvent(command));
        } else {
            // 非事务上下文直接幂等落库（例如定时任务独立调用）
            persistIdempotently(command);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void onAfterCommit(OrderNotificationDomainEvent event) {
        try {
            persistIdempotently(event.command());
        } catch (Exception ex) {
            // 提交后通知落库异常绝不影响已提交主业务，后续由 OrderFlowNotificationCompensator 补扫
            log.error("Failed to persist notification after commit, eventKey={}", event.command().eventKey(), ex);
        }
    }

    public void persistIdempotently(NotificationCommand cmd) {
        Instant now = clock.instant();
        Notification entity = new Notification();
        entity.setReceiverId(cmd.receiverId());
        entity.setOrderId(cmd.orderId());
        entity.setEventKey(cmd.eventKey());
        entity.setType(cmd.type());
        entity.setContent(cmd.content());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            notificationMapper.insert(entity);
        } catch (DuplicateKeyException ignored) {
            // 联合唯一键 (event_key, receiver_id) 命中：视为幂等成功，不重复创建
        }
    }
}
```

#### 5.2.2 全系统统一 `event_key` 规范、催办限流与停机水位线补偿

1. **全系统统一 `event_key` 规范（消除实时事件与补扫之间的重复通知）**

   | 通知来源 | 统一 `event_key` 格式 | 幂等保障说明 |
   |---|---|---|
   | **工单流转（实时 `AFTER_COMMIT` 与 `order_flow` 补扫共用）** | `order:{orderId}:v{orderVersion}:{action}` | `order_flow` 存在 `(order_id, version)` 唯一约束，实时通知与补偿扫库拼出**完全相同的字符串**，命中 `(event_key, receiver_id)` 联合唯一索引，0 重复 |
   | **SLA 超时 / 周期提醒** | `sla:{subType}:{slaEventKey}` | `subType` 取 `reassigned` / `escalate` / `no_candidate` / `failed` / `remind`，与 `sla_event.event_key` 严格对应 |
   | **报修人催办** | `urge:{orderId}:{epochSecond / 1800}` | 对齐 30 分钟（1800 秒）冷却窗口桶 |
   | **系统级公告/其他** | `sys:{bizType}:{bizId}` | 业务单据维度唯一 |

2. **催办权限、可催办状态与限流（`UrgeServiceImpl`）**
   - 注解挂载：`@RateLimit(key = "'urge:' + #actor.userId() + ':' + #orderId", windowSeconds = 1800, maxCount = 1)`（具体 `@RateLimit` 属性名待 G1 与 M1 对齐；Redis 不可用时按总设计第 5.2 节要求返回 `503`，不绕过限流）。
   - 校验 `actor.userId().equals(snapshot.reporterId())`。
   - **严格状态过滤**：仅允许在**等待工作人员处理**的状态下催办（`PENDING_REVIEW`、`TO_ASSIGN`、`ASSIGNED`、`PROCESSING`、`REWORK`）；若处于 `NEED_INFO`（待报修人补资料）、`TO_ACCEPT`（待报修人自己验收）或终态（`COMPLETED`、`REJECTED`、`CANCELLED`），统一拒绝并返回 `409 Conflict`。
   - **接收人服务端推导**：`PENDING_REVIEW`、`TO_ASSIGN`、`REWORK` → 通知对应校区后勤管理员；`ASSIGNED`、`PROCESSING` → 通过 `findUserIdByWorkerId` 通知当前指派维修人员（**严禁接受前端传来的 `receiverId`**）。

3. **停机可恢复且防 MVCC 迟提交空洞的 `order_flow` 水位线补偿器（`OrderFlowNotificationCompensator`）**
   - **为什么需要防迟提交窗口？** 在 MySQL InnoDB 中，事务 T1（生成 `flow_id = 1001`）与 T2（生成 `flow_id = 1002`）并发执行时，若 T2 先提交而 T1 迟 1 秒后提交，直接按单调游标把 `lastProcessedFlowId` 推进到 `1002` 会导致 **`1001` 被永久跳过**。
   - **修正方案**：采用**安全提交滞后窗口（仅对 `occurred_at <= now - 30s` 的已稳定流转推进主水位线）+ 重叠回看窗口（每次从 `max(0, cursor - 50)` 起或附带最近 10 分钟流转复扫）**。即使发生并发迟提交或停机数小时重启，也能 100% 追平且因统一 `event_key` 命中 `(event_key, receiver_id)` 唯一键保证 0 重复。

```java
@Component
public class OrderFlowNotificationCompensator {

    private static final int BATCH_SIZE = 200;
    private static final long OVERLAP_LOOKBACK = 50L;
    private static final long SAFE_COMMIT_LAG_SECONDS = 30L;
    private final AtomicLong stableFlowWatermark = new AtomicLong(-1L);

    @Scheduled(fixedDelay = 120_000L)
    public void compensateMissedNotifications() {
        Instant now = clock.instant();
        long watermark = stableFlowWatermark.get();
        if (watermark < 0) {
            watermark = workOrderQueryService.findFlowIdWatermarkSince(now.minus(7, ChronoUnit.DAYS));
        }
        // 从 watermark - OVERLAP_LOOKBACK 起扫，覆盖并治愈短时 MVCC 迟提交空洞
        long scanFrom = Math.max(0L, watermark - OVERLAP_LOOKBACK);
        Instant safeAdvanceBefore = now.minusSeconds(SAFE_COMMIT_LAG_SECONDS);

        List<OrderFlowView> batch = workOrderQueryService.listFlowsAfter(scanFrom, BATCH_SIZE);
        long nextStableWatermark = watermark;
        for (OrderFlowView flow : batch) {
            String unifiedKey = "order:" + flow.orderId() + ":v" + flow.version() + ":" + flow.action();
            for (Long receiverUserId : resolveReceiversForFlow(flow)) {
                notificationService.persistIdempotently(new NotificationCommand(
                        unifiedKey, receiverUserId, flow.orderId(), "ORDER_PROGRESS", buildFlowMessage(flow)
                ));
            }
            // 关键：仅对已超过安全提交滞后窗口（30s）的流转推进主水位线；30s内最新流转留待下轮重叠窗口复核
            if (!flow.occurredAt().isAfter(safeAdvanceBefore) && flow.id() > nextStableWatermark) {
                nextStableWatermark = flow.id();
            }
        }
        stableFlowWatermark.set(nextStableWatermark);
    }
}
```

---

### 5.3 SLA 规则快照与幂等定时调度（`sla`）

#### 5.3.1 SLA 幂等事件状态机与“重派上限 vs 维修轮次”解耦设计

1. **为什么按当前轮次统计重派次数会失效？**
   总设计 9.1 约定 M2 每次重新分配都会递增 `repair_order.repair_round`（如第 1 轮超时重派后变成第 2 轮）。若 M4 仅按 `WHERE repair_round = currentRound` 统计历史重派次数，每次重派后轮次递增、计数永远为 `0`，**将导致无限自动重派**。
   - **修正方案**：严格区分**分配轮次（`repair_round`）**、**连续接单超时自动重派次数（业务上限 2 次）**和**事件瞬时故障重试次数（`sla_event.retry_count`，上限 3 次）**。
   - **M4 连续重派计数口径与命令幂等**：
     - M4 统计该 `order_id` 自**最近一次验收失败（`repair_acceptance` 最大 `repair_round`）之后**的 `ACCEPT_TIMEOUT` 且 `status = 'REASSIGNED'` 记录数（`repair_round > COALESCE(MAX(repair_acceptance.repair_round), 0)`）。第 1→2→3 轮连续未接单重派达到 2 次即触发 `ESCALATED`；若工单经修理并验收返修，进入新一轮交付周期后计数自然重置。
     - 权威拦截与重置归 M2：`DispatchService.reassignExpired(orderId, expectedVersion, SYSTEM_ACTOR)` 在工单行锁内校验乐观锁 `WHERE version = #{expectedVersion}`（保证同阶段命令重试严格幂等）并维护重派上限（并在正常 `ACCEPT`、人工改派或 `REWORK` 后重置连续计数，返回 `MAX_RETRY_EXCEEDED` 列入 G1-5 确认）。

2. **SLA 事件状态机（支持异常恢复与指数退避重试）**

```mermaid
stateDiagram-v2
    [*] --> PENDING: "扫描发现到期且插入 uk_sla_event_key 成功"
    PENDING --> PROCESSING: "条件抢占更新"
    RETRY_WAIT --> PROCESSING: "next_retry_at <= now 条件抢占"
    PROCESSING --> REASSIGNED: "接单超时自动重派成功"
    PROCESSING --> SKIPPED_CONFLICT: "并发接单或版本已变更"
    PROCESSING --> NOTIFIED: "无候选人 / 维修超时 / 周期提醒"
    PROCESSING --> ESCALATED: "连续自动重派达2次上限"
    PROCESSING --> RETRY_WAIT: "瞬时异常且 retry_count + 1 < 3 (退避2^n分钟)"
    PROCESSING --> FAILED: "瞬时异常达3次上限 (兜底告警)"
```

#### 5.3.2 接单超时自动重派 vs 维修人员并发接单竞态处理

```mermaid
sequenceDiagram
    participant T as SlaScanTask (每分钟)
    participant S as SlaEventServiceImpl
    participant M2 as DispatchService (M2)
    participant W as 维修人员并发接单

    par 定时扫描到期
        T->>S: detectAndRegister + processDueEvents
        S->>S: 构造 event_key = orderId:round:version:ACCEPT_TIMEOUT
        S->>S: 插入 sla_event (status=PENDING, repair_round=round)
        alt 命中 uk_sla_event_key 唯一键
            S-->>T: 已登记阶段幂等跳过，重复提醒 = 0
        else 首次登记并条件抢占为 PROCESSING
            S->>S: 统计当前交付周期内连续 REASSIGNED 次数
            alt 连续重派 >= 2 次
                S->>S: 标记 ESCALATED，通知后勤管理员人工介入
            else 允许重派 (< 2 次)
                S->>M2: reassignExpired(orderId, version, SystemActor)
                Note over M2,W: 若维修人员 W 已抢先接单<br/>repair_order.version 已变成 version+1，status=PROCESSING
                M2-->>S: 返回 CONFLICT / ALREADY_ACCEPTED
                S->>S: 更新 sla_event.status = SKIPPED_CONFLICT（绝不覆盖已接单状态）
            end
        end
    and 维修人员接单
        W->>M2: transition(ACCEPT, expectedVersion=version)
        M2-->>W: 成功更新为 PROCESSING, version+1
    end
```

#### 5.3.3 核心代码参考（`TimeClockConfig`、`SlaRuleServiceImpl`、`SlaScanTask`、`SlaEventServiceImpl`）

```java
package com.dhu.fix.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class TimeClockConfig {

    /**
     * 全局注入 UTC Clock，确保业务时间统一为 UTC，且实验/测试中可通过固定 Clock 精确控制时间推进。
     */
    @Bean
    public Clock systemUtcClock() {
        return Clock.systemUTC();
    }
}
```

```java
package com.dhu.fix.modules.sla.service.impl;

import com.dhu.fix.common.exception.BusinessConflictException;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.sla.contracts.SlaDeadline;
import com.dhu.fix.modules.sla.contracts.SlaRuleService;
import com.dhu.fix.modules.sla.dto.SlaRuleUpdateRequest;
import com.dhu.fix.modules.sla.entity.SlaRule;
import com.dhu.fix.modules.sla.mapper.SlaRuleMapper;
import com.dhu.fix.modules.sla.vo.SlaRuleVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class SlaRuleServiceImpl implements SlaRuleService {

    private final SlaRuleMapper slaRuleMapper;
    private final Clock clock;

    public SlaRuleServiceImpl(SlaRuleMapper slaRuleMapper, Clock clock) {
        this.slaRuleMapper = slaRuleMapper;
        this.clock = clock;
    }

    @Override
    public SlaDeadline resolve(String priority, String phase, Instant start) {
        SlaRule rule = slaRuleMapper.selectLatestEnabledByPriority(priority);
        if (rule == null) {
            throw new IllegalStateException("未找到启用的 SLA 规则，priority=" + priority);
        }
        int minutes = switch (phase) {
            case "ACCEPT" -> rule.getAcceptMinutes();
            case "REPAIR" -> rule.getRepairMinutes();
            default -> throw new IllegalArgumentException("不支持的 SLA 阶段：" + phase);
        };
        return new SlaDeadline(start.plus(minutes, ChronoUnit.MINUTES), rule.getVersion());
    }

    /**
     * 仅 SYS_ADMIN 可调用：发布递增版本新规则并停用旧版，绝不追溯修改历史工单 deadline 快照。
     */
    @OperationLog(action = "SLA_RULE_PUBLISH", targetType = "SLA_RULE", targetIdSpel = "#req.priority()")
    @Transactional(rollbackFor = Exception.class)
    public SlaRuleVO publishNewVersion(SlaRuleUpdateRequest req) {
        Instant now = clock.instant();
        Integer maxVersion = slaRuleMapper.selectMaxVersionForUpdate(req.priority());
        int nextVersion = (maxVersion == null ? 0 : maxVersion) + 1;

        slaRuleMapper.disableAllByPriority(req.priority(), now);

        SlaRule next = new SlaRule();
        next.setPriority(req.priority());
        next.setVersion(nextVersion);
        next.setAcceptMinutes(req.acceptMinutes());
        next.setRepairMinutes(req.repairMinutes());
        next.setEnabled(true);
        next.setCreatedAt(now);
        next.setUpdatedAt(now);
        try {
            slaRuleMapper.insert(next);
        } catch (DuplicateKeyException ex) {
            throw new BusinessConflictException("SLA 规则版本并发冲突，请刷新重试");
        }
        return SlaRuleVO.from(next);
    }
}
```

```java
package com.dhu.fix.modules.sla.task;

import com.dhu.fix.modules.sla.service.SlaEventService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

/**
 * Spring Task 每分钟执行两阶段扫描：
 *   1) 幂等登记新到期超时/提醒事件；
 *   2) 抢占执行 PENDING、到期 RETRY_WAIT 及僵死 PROCESSING 事件（支持有限指数退避恢复）。
 */
@Component
public class SlaScanTask {

    private final SlaEventService slaEventService;
    private final Clock clock;

    public SlaScanTask(SlaEventService slaEventService, Clock clock) {
        this.slaEventService = slaEventService;
        this.clock = clock;
    }

    @Scheduled(cron = "0 * * * * ?")
    public void scan() {
        Instant now = clock.instant();
        // 阶段一：发现并幂等登记到期事件（不会因后续调用失败而丢事件）
        slaEventService.scanAcceptTimeouts(now);
        slaEventService.scanRepairTimeouts(now);
        slaEventService.scanToAssignReminders(now);
        slaEventService.scanToAcceptReminders(now);
        // 阶段二：统一驱动 PENDING / 到期 RETRY_WAIT / 超时僵死 PROCESSING 事件执行与恢复
        slaEventService.processDueEvents(now);
    }
}
```

```java
package com.dhu.fix.modules.sla.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.DispatchResult;
import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.contracts.NotificationService;
import com.dhu.fix.modules.sla.entity.SlaEvent;
import com.dhu.fix.modules.sla.mapper.SlaEventMapper;
import com.dhu.fix.modules.sla.service.SlaEventService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

@Service
public class SlaEventServiceImpl implements SlaEventService {

    private static final int MAX_AUTO_REASSIGN_PER_CYCLE = 2;
    private static final int MAX_TRANSIENT_RETRIES = 3;
    private static final Actor SYSTEM_ACTOR = new Actor(null, Set.of(), true);

    private final SlaEventMapper slaEventMapper;
    private final DispatchService dispatchService;
    private final WorkOrderQueryService workOrderQueryService;
    private final NotificationService notificationService;

    public SlaEventServiceImpl(SlaEventMapper slaEventMapper,
                               DispatchService dispatchService,
                               WorkOrderQueryService workOrderQueryService,
                               NotificationService notificationService) {
        this.slaEventMapper = slaEventMapper;
        this.dispatchService = dispatchService;
        this.workOrderQueryService = workOrderQueryService;
        this.notificationService = notificationService;
    }

    /** 阶段一仅幂等登记 PENDING 事件；阶段二 processDueEvents 统一抢占并执行，职责完全解耦 */
    public void registerAcceptTimeout(SlaOrderCandidate order, Instant now) {
        String eventKey = order.orderId() + ":" + order.repairRound() + ":" + order.version() + ":ACCEPT_TIMEOUT";
        SlaEvent event = new SlaEvent();
        event.setOrderId(order.orderId());
        event.setRepairRound(order.repairRound());
        event.setEventKey(eventKey);
        event.setPhaseVersion(order.version());
        event.setEventType("ACCEPT_TIMEOUT");
        event.setStatus("PENDING");
        event.setRetryCount(0);
        event.setNextRetryAt(now);
        event.setDeadline(order.deadline()); // 周期提醒类传 phase_started_at + 4h*window / 24h*window
        event.setDetectedAt(now);
        event.setCreatedAt(now);
        event.setUpdatedAt(now);

        try {
            slaEventMapper.insert(event);
        } catch (DuplicateKeyException ignored) {
            // 同一阶段版本已登记过：由阶段二按 PENDING / RETRY_WAIT 状态驱动恢复，绝不重复新建
        }
    }

    @Override
    public void processDueEvents(Instant now) {
        // 查询 status IN ('PENDING', 'RETRY_WAIT') AND next_retry_at <= now，
        // 以及 status = 'PROCESSING' AND updated_at <= now - 5min 的僵死事件（每次最多处理 100 条）
        List<SlaEvent> dueEvents = slaEventMapper.selectDueOrStuckEvents(now, now.minus(5, ChronoUnit.MINUTES), 100);
        for (SlaEvent event : dueEvents) {
            long campusId = resolveCampusIdSafely(event.getOrderId());
            executeClaimedEvent(event, campusId, now);
        }
    }

    public void executeClaimedEvent(SlaEvent event, long campusId, Instant now) {
        // 条件抢占：仅允许从 PENDING / RETRY_WAIT / 超时僵死 PROCESSING 抢占为 PROCESSING
        int claimed = slaEventMapper.claimForProcessing(event.getId(), now, now.minus(5, ChronoUnit.MINUTES));
        if (claimed != 1) {
            return;
        }
        try {
            if ("ACCEPT_TIMEOUT".equals(event.getEventType())) {
                handleAcceptTimeoutExecution(event, campusId, now);
            } else {
                handleNotificationOnlyEvent(event, campusId, now);
            }
        } catch (Exception ex) {
            int nextRetry = event.getRetryCount() + 1;
            String errMsg = truncateError(ex);
            if (nextRetry < MAX_TRANSIENT_RETRIES) {
                // 指数退避：第1次失败 +2分钟，第2次失败 +4分钟
                Instant backoffUntil = now.plus(1L << nextRetry, ChronoUnit.MINUTES);
                slaEventMapper.markRetryWait(event.getId(), nextRetry, backoffUntil, errMsg, now);
            } else {
                slaEventMapper.markFailed(event.getId(), nextRetry, errMsg, now);
                notifyLogisticsAdmins(campusId, event.getOrderId(),
                        "sla:failed:" + event.getEventKey(),
                        "工单 #" + event.getOrderId() + " SLA 事件(" + event.getEventType() + ")连续执行失败 3 次，请人工排查。");
            }
        }
    }

    private void handleAcceptTimeoutExecution(SlaEvent event, long campusId, Instant now) {
        // 统计最近一次返修验收之后、当前交付周期内跨轮次连续自动重派的次数（解决 repair_round 递增清零漏洞）
        int cycleReassigns = slaEventMapper.countConsecutiveAcceptReassignsSinceLastCycle(event.getOrderId());
        if (cycleReassigns >= MAX_AUTO_REASSIGN_PER_CYCLE) {
            slaEventMapper.markTerminal(event.getId(), "ESCALATED", now);
            notifyLogisticsAdmins(campusId, event.getOrderId(),
                    "sla:escalate:" + event.getEventKey(),
                    "工单 #" + event.getOrderId() + " 接单超时自动重派已达连续 2 次上限，请人工介入调度。");
            return;
        }

        // 调用 M2 统一超时重派服务（M2 行锁内做最终状态/版本/上限核验）
        DispatchResult result = dispatchService.reassignExpired(
                event.getOrderId(), event.getPhaseVersion(), SYSTEM_ACTOR);

        if (result.assigned()) {
            slaEventMapper.markTerminal(event.getId(), "REASSIGNED", now);
            if (result.workerId() != null) {
                notificationService.publish(new NotificationCommand(
                        "sla:reassigned:" + event.getEventKey(),
                        resolveWorkerUserId(result.workerId()),
                        event.getOrderId(),
                        "SLA_ALERT",
                        "工单 #" + event.getOrderId() + " 因前序接单超时已自动改派给您，请及时接单。"
                ));
            }
        } else if ("MAX_RETRY_EXCEEDED".equals(result.outcome())) {
            slaEventMapper.markTerminal(event.getId(), "ESCALATED", now);
            notifyLogisticsAdmins(campusId, event.getOrderId(),
                    "sla:escalate:" + event.getEventKey(),
                    "工单 #" + event.getOrderId() + " 已达重派上限，请人工介入调度。");
        } else if ("CONFLICT".equals(result.outcome()) || "ALREADY_ACCEPTED".equals(result.outcome())) {
            slaEventMapper.markTerminal(event.getId(), "SKIPPED_CONFLICT", now);
        } else {
            slaEventMapper.markTerminal(event.getId(), "NOTIFIED", now);
            notifyLogisticsAdmins(campusId, event.getOrderId(),
                    "sla:no_candidate:" + event.getEventKey(),
                    "工单 #" + event.getOrderId() + " 接单超时且自动重派未匹配到候选人，请人工处理。");
        }
    }

    private void handleNotificationOnlyEvent(SlaEvent event, long campusId, Instant now) {
        // REPAIR_TIMEOUT / TO_ASSIGN_REMIND / TO_ACCEPT_REMIND：只发对应角色提醒，绝不中断维修或改写工单状态
        slaEventMapper.markTerminal(event.getId(), "NOTIFIED", now);
    }

    @Override public void scanAcceptTimeouts(Instant now) { /* 调 M2 findSlaCandidates("ASSIGNED", now) 并逐单调用 registerAcceptTimeout */ }
    @Override public void scanRepairTimeouts(Instant now) { /* 调 M2 findSlaCandidates("PROCESSING", now)，注意绝不中断维修 */ }
    @Override public void scanToAssignReminders(Instant now) { /* 每 4h 窗口登记 TO_ASSIGN_REMIND */ }
    @Override public void scanToAcceptReminders(Instant now) { /* 每 24h 窗口登记 TO_ACCEPT_REMIND */ }

    private void notifyLogisticsAdmins(long campusId, long orderId, String eventKey, String msg) { /* 待 G1 确认校区管理员列表接口 */ }
    private long resolveWorkerUserId(long workerProfileId) { throw new UnsupportedOperationException("Pending G1 confirmation"); }
    private long resolveCampusIdSafely(long orderId) { return 0L; }
    private String truncateError(Exception ex) {
        String msg = ex.getClass().getSimpleName() + ": " + String.valueOf(ex.getMessage());
        return msg.length() > 250 ? msg.substring(0, 250) : msg;
    }

    public record SlaOrderCandidate(long orderId, long campusId, int repairRound, long version, Instant deadline) {}
}
```

---

### 5.4 Spring AOP 事务感知审计与性能监控（`audit`）

#### 5.4.1 关键设计难点与解决方案

1. **AOP 与事务切面的确定性执行顺序**：Spring `@Transactional` 默认优先级为 `Ordered.LOWEST_PRECEDENCE`。`OperationLogAspect` 显式标注 `@Order(Ordered.LOWEST_PRECEDENCE - 10)`，确保代理调用链恒为：
   `Controller -> OperationLogAspect (外层) -> TransactionInterceptor (内层) -> TargetService`。
   - 若方法**外层已有活跃事务**（`outerTxActive == true`）：通过 `TransactionSynchronizationManager.registerSynchronization(...)` 监听 `afterCompletion(status)`，仅当 `STATUS_COMMITTED` 记 `SUCCESS`，`STATUS_ROLLED_BACK` 记 `ROLLED_BACK`。
   - 若方法**自身开启 `@Transactional`**（`outerTxActive == false && methodTransactional == true`）：由于切面在外层，`pjp.proceed()` 完整包裹事务提交过程——正常返回则事务已实际提交（`SUCCESS`），任何异常（含提交阶段的延迟约束异常 `TransactionSystemException` / `UnexpectedRollbackException`）直接记 `ROLLED_BACK`。
   - 若方法**无任何事务**：正常返回记 `SUCCESS`，抛异常记 `FAILED`。
2. **双层日志故障隔离**：`OperationLogWriter` 为独立 Spring Bean（规避同类自调用代理失效）且标注 `@Transactional(propagation = Propagation.REQUIRES_NEW)`；同时在 `OperationLogAspect` 调用 `saveIndependently(entry)` 的**外侧**再包裹 `try-catch (Throwable)`，确保即使获取独立数据库连接失败，也**绝不覆盖原业务异常或破坏已提交业务返回**。
3. **双注解合并与“白名单优先”脱敏**：同时标注 `@OperationLog` 与 `@PerformanceMonitor` 时，在 `aroundOperationLog` 中读取自定义 `thresholdMs`；`SensitiveDataMasker` 优先采纳 `@OperationLog.summarySpel()` 与 `AuditSummaryProvider` 白名单字段（未知复杂对象仅记类名），再叠加正则黑名单兜底清洗（JWT、Cookie、密钥、邮箱、手机、身份证、预签名 URL）。

#### 5.4.2 完整核心切面与独立写入器代码

```java
package com.dhu.fix.modules.audit.aspect;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.audit.annotation.PerformanceMonitor;
import com.dhu.fix.modules.audit.entity.OperationLogEntity;
import com.dhu.fix.modules.audit.service.OperationLogWriter;
import com.dhu.fix.modules.audit.util.SensitiveDataMasker;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.time.Clock;
import java.util.UUID;

@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class OperationLogAspect {

    private static final Logger log = LoggerFactory.getLogger(OperationLogAspect.class);

    private final IdentityService identityService;
    private final OperationLogWriter operationLogWriter;
    private final SensitiveDataMasker masker;
    private final Clock clock;

    private final ExpressionParser spelParser = new SpelExpressionParser();
    private final DefaultParameterNameDiscoverer nameDiscoverer = new DefaultParameterNameDiscoverer();

    public OperationLogAspect(IdentityService identityService,
                              OperationLogWriter operationLogWriter,
                              SensitiveDataMasker masker,
                              Clock clock) {
        this.identityService = identityService;
        this.operationLogWriter = operationLogWriter;
        this.masker = masker;
        this.clock = clock;
    }

    @Pointcut("@annotation(com.dhu.fix.modules.audit.annotation.OperationLog)")
    public void operationLogPointcut() {}

    @Pointcut("@annotation(com.dhu.fix.modules.audit.annotation.PerformanceMonitor) " +
              "|| @within(com.dhu.fix.modules.audit.annotation.PerformanceMonitor)")
    public void performancePointcut() {}

    @Around("performancePointcut() && !operationLogPointcut()")
    public Object monitorPerformance(ProceedingJoinPoint pjp) throws Throwable {
        long startNs = System.nanoTime();
        try {
            return pjp.proceed();
        } finally {
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
            PerformanceMonitor pm = resolvePerformanceAnnotation(pjp);
            long threshold = pm != null ? pm.thresholdMs() : 500L;
            if (elapsedMs >= threshold) {
                log.warn("[PerfMonitor] slow method={} durationMs={} thresholdMs={}",
                        pjp.getSignature().toShortString(), elapsedMs, threshold);
            }
        }
    }

    @Around("operationLogPointcut() && @annotation(opLog)")
    public Object aroundOperationLog(ProceedingJoinPoint pjp, OperationLog opLog) throws Throwable {
        long startNs = System.nanoTime();
        String traceId = resolveOrGenerateTraceId();
        Long actorUserId = resolveActorUserIdSafely();
        String targetId = evaluateTargetId(pjp, opLog.targetIdSpel());
        // 白名单优先：若显式指定 summarySpel 则仅提取白名单摘要，否则走 AuditSummaryProvider / 安全类型 + 兜底正则脱敏
        String explicitSummary = evaluateTargetId(pjp, opLog.summarySpel());
        String maskedSummary = StringUtils.hasText(explicitSummary)
                ? masker.scrubFallback(explicitSummary)
                : masker.summarizeArgs(pjp.getArgs());

        // 注意：由于 @Order 在 @Transactional 外层，此处探测的是外层已有事务状态（建议 @OperationLog 标在最外层业务入口）
        boolean outerTxActive = TransactionSynchronizationManager.isActualTransactionActive();
        boolean methodTransactional = isMethodOrClassTransactional(pjp);
        PerformanceMonitor pm = resolvePerformanceAnnotation(pjp);
        long perfThreshold = pm != null ? pm.thresholdMs() : 1000L;

        Throwable caught = null;
        try {
            Object result = pjp.proceed();
            long durationMs = (System.nanoTime() - startNs) / 1_000_000L;
            OperationLogEntity entry = buildBaseEntry(
                    actorUserId, opLog, targetId, durationMs, traceId, null, maskedSummary);

            if (outerTxActive) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == STATUS_COMMITTED) {
                            entry.setOutcome("SUCCESS");
                        } else {
                            entry.setOutcome("ROLLED_BACK");
                            if (entry.getErrorType() == null) {
                                entry.setErrorType("OUTER_TX_ROLLED_BACK");
                            }
                        }
                        persistSafely(entry);
                    }
                });
            } else {
                // 若 methodTransactional=true 且外层无事务，则 TransactionInterceptor 已完成真实 commit
                entry.setOutcome("SUCCESS");
                persistSafely(entry);
            }
            return result;
        } catch (Throwable ex) {
            caught = ex;
            long durationMs = (System.nanoTime() - startNs) / 1_000_000L;
            OperationLogEntity entry = buildBaseEntry(
                    actorUserId, opLog, targetId, durationMs, traceId, ex.getClass().getSimpleName(), maskedSummary);

            if (outerTxActive) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        entry.setOutcome(status == STATUS_COMMITTED ? "FAILED" : "ROLLED_BACK");
                        persistSafely(entry);
                    }
                });
            } else if (methodTransactional) {
                // 含提交期异常（如 TransactionSystemException）统一准确归为 ROLLED_BACK
                entry.setOutcome("ROLLED_BACK");
                persistSafely(entry);
            } else {
                entry.setOutcome("FAILED");
                persistSafely(entry);
            }
            throw ex;
        } finally {
            long durationMs = (System.nanoTime() - startNs) / 1_000_000L;
            if (durationMs >= perfThreshold && caught == null) {
                log.warn("[PerfMonitor/Audit] slow action={} durationMs={} thresholdMs={} traceId={}",
                        opLog.action(), durationMs, perfThreshold, traceId);
            }
        }
    }

    /**
     * 外层兜底捕获：彻底隔离 REQUIRES_NEW 获取连接失败（CannotCreateTransactionException）
     * 与审计独立事务提交期失败（TransactionSystemException），绝不掩盖主业务异常或中断正常响应。
     */
    private void persistSafely(OperationLogEntity entry) {
        try {
            operationLogWriter.saveIndependently(entry);
        } catch (Throwable logEx) {
            log.error("Audit log writer failed completely (isolated), action={}, traceId={}",
                    entry.getAction(), entry.getTraceId(), logEx);
        }
    }

    private boolean isMethodOrClassTransactional(ProceedingJoinPoint pjp) {
        Class<?> targetClass = pjp.getTarget().getClass();
        Method specificMethod = AopUtils.getMostSpecificMethod(
                ((MethodSignature) pjp.getSignature()).getMethod(), targetClass);
        return AnnotatedElementUtils.hasAnnotation(specificMethod, Transactional.class)
                || AnnotatedElementUtils.hasAnnotation(targetClass, Transactional.class);
    }

    private OperationLogEntity buildBaseEntry(Long actorUserId, OperationLog opLog, String targetId,
                                              long durationMs, String traceId, String errorType, String summary) {
        OperationLogEntity entry = new OperationLogEntity();
        entry.setActorUserId(actorUserId);
        entry.setAction(opLog.action());
        entry.setTargetType(opLog.targetType());
        entry.setTargetId(targetId);
        entry.setDurationMs(Math.max(0L, durationMs));
        entry.setTraceId(traceId);
        entry.setErrorType(errorType);
        entry.setSummary(summary);
        entry.setOccurredAt(clock.instant());
        return entry;
    }

    private Long resolveActorUserIdSafely() {
        try {
            Actor actor = identityService.requireActor();
            return actor != null ? actor.userId() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private String resolveOrGenerateTraceId() {
        String mdcTrace = MDC.get("traceId");
        return StringUtils.hasText(mdcTrace) ? mdcTrace : UUID.randomUUID().toString().replace("-", "");
    }

    private String evaluateTargetId(ProceedingJoinPoint pjp, String spel) {
        if (!StringUtils.hasText(spel)) {
            return null;
        }
        try {
            Method method = ((MethodSignature) pjp.getSignature()).getMethod();
            String[] paramNames = nameDiscoverer.getParameterNames(method);
            EvaluationContext ctx = new StandardEvaluationContext();
            Object[] args = pjp.getArgs();
            if (paramNames != null) {
                for (int i = 0; i < paramNames.length && i < args.length; i++) {
                    ctx.setVariable(paramNames[i], args[i]);
                }
            }
            Object value = spelParser.parseExpression(spel).getValue(ctx);
            return value != null ? String.valueOf(value) : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private PerformanceMonitor resolvePerformanceAnnotation(ProceedingJoinPoint pjp) {
        Class<?> targetClass = pjp.getTarget().getClass();
        Method method = AopUtils.getMostSpecificMethod(
                ((MethodSignature) pjp.getSignature()).getMethod(), targetClass);
        PerformanceMonitor ann = AnnotatedElementUtils.findMergedAnnotation(method, PerformanceMonitor.class);
        return ann != null ? ann : AnnotatedElementUtils.findMergedAnnotation(targetClass, PerformanceMonitor.class);
    }
}
```

```java
package com.dhu.fix.modules.audit.service;

import com.dhu.fix.modules.audit.entity.OperationLogEntity;
import com.dhu.fix.modules.audit.mapper.OperationLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 独立 Spring Bean：确保经过代理生效 REQUIRES_NEW，使回滚记录能独立提交。
 */
@Service
public class OperationLogWriter {

    private static final Logger log = LoggerFactory.getLogger(OperationLogWriter.class);
    private final OperationLogMapper operationLogMapper;

    public OperationLogWriter(OperationLogMapper operationLogMapper) {
        this.operationLogMapper = operationLogMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void saveIndependently(OperationLogEntity entry) {
        try {
            operationLogMapper.insert(entry);
        } catch (Exception ex) {
            log.error("Failed to persist operation_log, action={}, traceId={}",
                    entry.getAction(), entry.getTraceId(), ex);
        }
    }
}
```

```java
package com.dhu.fix.modules.audit.util;

import com.dhu.fix.modules.audit.annotation.AuditSummaryProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 白名单优先 + 黑名单兜底（Defense-in-Depth）脱敏摘要器：
 * 1. 实现 AuditSummaryProvider 的 DTO 仅输出显式白名单字段；
 * 2. 未知复杂对象仅记录类名，绝不盲目调用任意 DTO.toString() 泄漏隐私；
 * 3. 对最终摘要再执行一层正则黑名单清洗（JWT、Cookie、密钥、URL 签名、邮箱、手机、身份证）。
 */
@Component
public class SensitiveDataMasker {

    private static final Pattern JSON_QUOTED_SECRET_PATTERN = Pattern.compile(
            "(?i)(\"(?:password|passwd|pwd|secret|token|authorization|refreshToken|accessToken|cookie|apiKey|phone|mobile|idCard)\"\\s*:\\s*\")([^\"]*)(\")"
    );
    private static final Pattern KV_SECRET_PATTERN = Pattern.compile(
            "(?i)(password|passwd|pwd|secret|token|authorization|refreshToken|accessToken|cookie|apiKey|X-Amz-Signature)\\s*[=:]\\s*(?:Bearer\\s+)?([^,;\\s\\]}\"]+)"
    );
    private static final Pattern BEARER_JWT_PATTERN = Pattern.compile(
            "(?i)Bearer\\s+[A-Za-z0-9-_]+\\.[A-Za-z0-9-_]+\\.[A-Za-z0-9-_]+"
    );
    private static final Pattern BARE_JWT_PATTERN = Pattern.compile(
            "\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b"
    );
    private static final Pattern PRESIGNED_URL_PATTERN = Pattern.compile(
            "(?i)https?://[^\\s\"']+\\?(?:[^\\s\"']*X-Amz-[^\\s\"']*)"
    );
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "(?i)([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*@([A-Za-z0-9.-]+\\.[A-Za-z]{2,})"
    );
    private static final Pattern CN_MOBILE_PATTERN = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
    private static final Pattern CN_IDCARD_PATTERN = Pattern.compile("(?<!\\d)([1-9]\\d{5})\\d{8}(\\d{3}[0-9Xx])(?!\\d)");

    public String summarizeArgs(Object[] args) {
        if (args == null || args.length == 0) {
            return "[]";
        }
        String raw = Arrays.stream(args)
                .map(this::allowlistedDescribe)
                .collect(Collectors.joining(", ", "[", "]"));
        return scrubFallback(raw);
    }

    public String scrubFallback(String raw) {
        if (raw == null) {
            return "";
        }
        String masked = PRESIGNED_URL_PATTERN.matcher(raw).replaceAll("[MASKED_URL]");
        masked = BEARER_JWT_PATTERN.matcher(masked).replaceAll("Bearer ***");
        masked = BARE_JWT_PATTERN.matcher(masked).replaceAll("[MASKED_JWT]");
        masked = JSON_QUOTED_SECRET_PATTERN.matcher(masked).replaceAll("$1***$3");
        masked = KV_SECRET_PATTERN.matcher(masked).replaceAll("$1=***");
        masked = EMAIL_PATTERN.matcher(masked).replaceAll("$1***@$2");
        masked = CN_MOBILE_PATTERN.matcher(masked).replaceAll("$1****$2");
        masked = CN_IDCARD_PATTERN.matcher(masked).replaceAll("$1********$2");
        return masked.length() > 950 ? masked.substring(0, 950) + "..." : masked;
    }

    private String allowlistedDescribe(Object arg) {
        if (arg == null) return "null";
        if (arg instanceof AuditSummaryProvider provider) {
            return provider.toAuditSummary();
        }
        if (arg instanceof Number || arg instanceof Boolean || arg instanceof Enum<?>
                || arg instanceof Instant || arg instanceof UUID) {
            return String.valueOf(arg);
        }
        if (arg instanceof CharSequence seq) {
            String s = seq.toString();
            return s.length() > 120 ? s.substring(0, 120) + "..." : s;
        }
        if (arg instanceof MultipartFile file) {
            return "MultipartFile(size=" + file.getSize() + ")";
        }
        if (arg instanceof byte[] bytes) {
            return "byte[" + bytes.length + "]";
        }
        // 非白名单复杂对象仅输出简单类名，防止包含未预期敏感字段（如住址、邮箱、Token）
        return arg.getClass().getSimpleName() + "(unlisted)";
    }
}
```

---

### 5.5 多维度数据分析与 ECharts 看板（`analytics`）

#### 5.5.1 9 大统计指标 + 故障分布精确口径与 Fail-Closed 校区权限

1. **Fail-Closed 校区权限模型（彻底杜绝空集合越权）**
   - `StatisticsQuery` 定义 `boolean allCampusAccess`（仅 `SYS_ADMIN` 为 `true`）与 `List<Long> allowedCampusIds`。
   - Service 层前置拦截：`LOGISTICS_ADMIN` 若传了不在 `allowedCampusIds` 中的 `campusId`，直接抛出 `403 Forbidden`；若 `allowedCampusIds` 为空集合，直接返回空统计（绝不退化为全校可见）；XML 层兜底使用 `<choose>`，非全局权限且无绑定校区时强制拼接 `AND 1 = 0`。

2. **历史 SLA 达标率统计口径与跨表字段兼容设计（双方案待 G1 确认）**
   - 问题：`repair_order.deadline` 仅保留当前阶段截止时间，工单由 `ASSIGNED` 进入 `PROCESSING` 后，接单阶段的 `deadline` 会被覆盖。
   - **方案 A（推荐，待 G1 与 M2 确认）**：M2 在 `order_flow`（或阶段明细）记录阶段切换时的 `phase_deadline` 快照，统计历史各已结束阶段直接对比 `occurred_at <= phase_deadline`。
   - **方案 B（零修改 M2 表结构的兜底方案）**：利用 `sla_rule(priority, version)` 的**不可变版本化**特性与 `repair_order.sla_rule_version` 快照，在 `AnalyticsMapper.xml` 中按 `(o.priority, o.sla_rule_version)` 关联 `sla_rule`，计算各已结束接单/维修轮次实际耗时是否 `<= accept_minutes` / `repair_minutes`（**下方 SQL 按方案 B 给出可独立落地的参考实现**，G1 若选方案 A 则仅替换期限字段引用）。

3. **9 大核心指标与故障分布明细表**

| 指标名称 | 统计粒度 | 精确分子 / 分母公式 | 分母为 0 处理 |
|---|---|---|---|
| **报修总量** | 工单 | 统计时间区间内且符合校区权限的 `repair_order` 总条数 | 无数据时返回 `0` |
| **完成率** | 工单 | 同一创建时间区间内的 `COMPLETED` 工单数 ÷ 全部非 `CANCELLED` 且非 `REJECTED` 工单数 | 返回 `null`（前端显示“暂无数据”） |
| **故障类型分布** *(P0)* | 工单 | 关联 `fault_category` 按 `category_id` 分组计数并计算占比 | 无数据时返回空列表 `[]` |
| **自动派单成功率** | 调度请求 | 自动调度产生成功分配（`outcome = 'ASSIGNED'`）的唯一 `request_id` 数 ÷ 自动调度唯一 `request_id` 总数（重试按 `request_id` 去重） | 返回 `null` |
| **平均接单耗时** | 维修轮次 | `AVG(TIMESTAMPDIFF(SECOND, dispatch_time, accept_time))`（同工单同轮次派单到确认接单时间差） | 返回 `null` |
| **平均维修耗时** | 维修轮次 | `AVG(TIMESTAMPDIFF(SECOND, started_at, finished_at))`（基于 `repair_record`，**不包含** `TO_ACCEPT` 待验收等待时间） | 返回 `null` |
| **SLA 达标率** | 监控阶段 | 已结束且具备有效 `deadline`/规则快照的阶段中按时完成阶段数 ÷ 已结束有效阶段总数 | 返回 `null` |
| **返修率** | 工单（去重） | 存在 `passed = 0` 记录的唯一 `order_id` 数 ÷ `repair_acceptance` 中已存在验收记录的唯一 `order_id` 数 | 返回 `null` |
| **满意度** | 已评价工单 | `AVG((speed_score + attitude_score + quality_score) / 3.0)`，同时返回样本量 `evaluationCount` | 无评价时均值 `null`，样本量 `0` |
| **材料成本** | 领用明细 | `SUM((quantity - returned_qty) * issue_unit_price)`，即已出库历史金额 − 已退库对应历史金额（与 `stock_record` `OUTBOUND`/`RETURN` 净额等价，禁止引用浮动单价） | 无出库时返回 `0.00` |

> **关键 SQL 原则**：严禁把 `repair_order` 直接同时 `LEFT JOIN` 多张一对多明细表后计数；必须按单一粒度独立聚合再组装。

#### 5.5.2 `AnalyticsMapper.xml` 完整只读动态 SQL（含修复后的 `<where>` 与 `campus_location` 兼容层级）

```xml
<?xml version="1.0" encoding="UTF-8" ?>
<!DOCTYPE mapper PUBLIC "-//mybatis.org//DTD Mapper 3.0//EN"
        "http://mybatis.org/dtd/mybatis-3-mapper.dtd">
<mapper namespace="com.dhu.fix.modules.analytics.mapper.AnalyticsMapper">

    <resultMap id="OverviewBaseResultMap" type="com.dhu.fix.modules.analytics.vo.OverviewBaseRawVO">
        <result column="total_orders" property="totalOrders"/>
        <result column="completed_orders" property="completedOrders"/>
        <result column="valid_orders" property="validOrders"/>
        <result column="accepted_order_count" property="acceptedOrderCount"/>
        <result column="rework_order_count" property="reworkOrderCount"/>
        <result column="avg_satisfaction_star" property="avgSatisfactionStar"/>
        <result column="evaluation_count" property="evaluationCount"/>
    </resultMap>

    <!--
      复用时间与 Fail-Closed 校区权限片段（只含 AND 条件，不含 <where>，由外层统一包裹 <where>）。
      campus_location 默认按总设计 9.1 自关联 (id, parent_id, level) 推导顶层校区 ID（支持 3 级：房间->楼栋->校区）；
      若 G1 确认 campus_location 增加冗余 campus_id 字段，可直接替换为 loc.campus_id。
    -->
    <sql id="CampusResolveJoin">
        INNER JOIN campus_location loc_self ON loc_self.id = o.location_id
        LEFT JOIN campus_location loc_p1 ON loc_p1.id = loc_self.parent_id
        LEFT JOIN campus_location loc_p2 ON loc_p2.id = loc_p1.parent_id
    </sql>

    <sql id="OrderScopeConditions">
        <if test="query.startTimeUtc != null">
            AND o.created_at &gt;= #{query.startTimeUtc}
        </if>
        <if test="query.endTimeUtc != null">
            AND o.created_at &lt; #{query.endTimeUtc}
        </if>
        <if test="query.campusId != null">
            AND COALESCE(loc_p2.id, loc_p1.id, loc_self.id) = #{query.campusId}
        </if>
        <if test="!query.allCampusAccess">
            <choose>
                <when test="query.allowedCampusIds != null and !query.allowedCampusIds.isEmpty()">
                    AND COALESCE(loc_p2.id, loc_p1.id, loc_self.id) IN
                    <foreach collection="query.allowedCampusIds" item="cid" open="(" separator="," close=")">
                        #{cid}
                    </foreach>
                </when>
                <otherwise>
                    <!-- Fail-Closed：未绑定任何校区的后勤管理员强制查无数据 -->
                    AND 1 = 0
                </otherwise>
            </choose>
        </if>
    </sql>

    <!-- 1. 工单、返修与满意度先按 order_id 维度去重聚合 -->
    <select id="selectOrderQualityOverview" resultMap="OverviewBaseResultMap">
        SELECT
            COUNT(o.id) AS total_orders,
            SUM(CASE WHEN o.status = 'COMPLETED' THEN 1 ELSE 0 END) AS completed_orders,
            SUM(CASE WHEN o.status NOT IN ('CANCELLED', 'REJECTED') THEN 1 ELSE 0 END) AS valid_orders,
            COUNT(DISTINCT acc_agg.order_id) AS accepted_order_count,
            COUNT(DISTINCT CASE WHEN acc_agg.has_rework = 1 THEN acc_agg.order_id END) AS rework_order_count,
            ROUND(AVG(ev_agg.order_star), 2) AS avg_satisfaction_star,
            COUNT(ev_agg.order_id) AS evaluation_count
        FROM repair_order o
        <include refid="CampusResolveJoin"/>
        LEFT JOIN (
            SELECT ra.order_id, MAX(CASE WHEN ra.passed = 0 THEN 1 ELSE 0 END) AS has_rework
            FROM repair_acceptance ra
            GROUP BY ra.order_id
        ) acc_agg ON acc_agg.order_id = o.id
        LEFT JOIN (
            SELECT re.order_id, (re.speed_score + re.attitude_score + re.quality_score) / 3.0 AS order_star
            FROM repair_evaluation re
        ) ev_agg ON ev_agg.order_id = o.id
        <where>
            <include refid="OrderScopeConditions"/>
        </where>
    </select>

    <!-- 2. P0 故障类型分布 -->
    <select id="selectFaultCategoryDistribution" resultType="com.dhu.fix.modules.analytics.vo.FaultCategoryStatVO">
        SELECT
            fc.id AS category_id,
            fc.name AS category_name,
            COUNT(o.id) AS order_count
        FROM repair_order o
        INNER JOIN fault_category fc ON fc.id = o.category_id
        <include refid="CampusResolveJoin"/>
        <where>
            <include refid="OrderScopeConditions"/>
        </where>
        GROUP BY fc.id, fc.name
        ORDER BY order_count DESC, fc.id ASC
    </select>

    <!-- 3. 自动派单成功率：按 request_id 去重（外层显式 <where>，修复原语法缺陷） -->
    <select id="selectAutoDispatchSuccessRate" resultType="com.dhu.fix.modules.analytics.vo.DispatchRateRawVO">
        SELECT
            COUNT(DISTINCT dr.request_id) AS total_requests,
            COUNT(DISTINCT CASE WHEN dr.outcome = 'ASSIGNED' THEN dr.request_id END) AS success_requests
        FROM dispatch_record dr
        INNER JOIN repair_order o ON o.id = dr.order_id
        <include refid="CampusResolveJoin"/>
        <where>
            dr.dispatch_mode = 'AUTO'
            <include refid="OrderScopeConditions"/>
        </where>
    </select>

    <!-- 4. 平均接单耗时 + 接单阶段 SLA 达标（方案B：关联不可变 sla_rule 版本快照） -->
    <select id="selectAcceptDurationAndSla" resultType="com.dhu.fix.modules.analytics.vo.PhaseDurationSlaRawVO">
        SELECT
            COUNT(accept_phase.order_id) AS finished_phase_count,
            AVG(accept_phase.duration_sec) AS avg_duration_seconds,
            SUM(CASE WHEN accept_phase.duration_sec &lt;= (sr.accept_minutes * 60) THEN 1 ELSE 0 END) AS compliant_phase_count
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
              AND f_accept.occurred_at &gt;= f_assign.occurred_at
            GROUP BY f_assign.order_id, f_assign.repair_round
        ) accept_phase
        INNER JOIN repair_order o ON o.id = accept_phase.order_id
        INNER JOIN sla_rule sr ON sr.priority = o.priority AND sr.version = o.sla_rule_version
        <include refid="CampusResolveJoin"/>
        <where>
            <include refid="OrderScopeConditions"/>
        </where>
    </select>

    <!-- 5. 平均维修耗时 + 维修阶段 SLA 达标（基于 repair_record，不含 TO_ACCEPT 等待时长） -->
    <select id="selectRepairDurationAndSla" resultType="com.dhu.fix.modules.analytics.vo.PhaseDurationSlaRawVO">
        SELECT
            COUNT(rr.id) AS finished_phase_count,
            AVG(TIMESTAMPDIFF(SECOND, rr.started_at, rr.finished_at)) AS avg_duration_seconds,
            SUM(CASE
                    WHEN TIMESTAMPDIFF(SECOND, rr.started_at, rr.finished_at) &lt;= (sr.repair_minutes * 60) THEN 1
                    ELSE 0
                END) AS compliant_phase_count
        FROM repair_record rr
        INNER JOIN repair_order o ON o.id = rr.order_id
        INNER JOIN sla_rule sr ON sr.priority = o.priority AND sr.version = o.sla_rule_version
        <include refid="CampusResolveJoin"/>
        <where>
            rr.finished_at IS NOT NULL
            <include refid="OrderScopeConditions"/>
        </where>
    </select>

    <!-- 6. 净材料成本：基于出库锁定单价与已退库量扣减 -->
    <select id="selectNetMaterialCost" resultType="java.math.BigDecimal">
        SELECT
            COALESCE(SUM((mrd.quantity - mrd.returned_qty) * mrd.issue_unit_price), 0.00) AS net_cost
        FROM material_request_detail mrd
        INNER JOIN material_request mr ON mr.id = mrd.request_id
        INNER JOIN repair_record rr ON rr.id = mr.repair_record_id
        INNER JOIN repair_order o ON o.id = rr.order_id
        <include refid="CampusResolveJoin"/>
        <where>
            mr.status = 'ISSUED'
            <include refid="OrderScopeConditions"/>
        </where>
    </select>

    <!-- 7. 动态粒度趋势查询（Asia/Shanghai 自然日切片） -->
    <select id="selectOrderTrends" resultType="com.dhu.fix.modules.analytics.vo.TrendPointVO">
        SELECT
        <choose>
            <when test="query.granularity == 'WEEK'">
                DATE_FORMAT(DATE_ADD(o.created_at, INTERVAL 8 HOUR), '%x-W%v') AS time_bucket,
            </when>
            <when test="query.granularity == 'MONTH'">
                DATE_FORMAT(DATE_ADD(o.created_at, INTERVAL 8 HOUR), '%Y-%m') AS time_bucket,
            </when>
            <otherwise>
                DATE_FORMAT(DATE_ADD(o.created_at, INTERVAL 8 HOUR), '%Y-%m-%d') AS time_bucket,
            </otherwise>
        </choose>
            COUNT(o.id) AS total_count,
            SUM(CASE WHEN o.status = 'COMPLETED' THEN 1 ELSE 0 END) AS completed_count
        FROM repair_order o
        <include refid="CampusResolveJoin"/>
        <where>
            <include refid="OrderScopeConditions"/>
        </where>
        GROUP BY time_bucket
        ORDER BY time_bucket ASC
    </select>
</mapper>
```

> 注：以上跨模块只读查询中引用了 `dispatch_record.dispatch_mode`、`material_request.status`、`repair_order.sla_rule_version` 及 `campus_location` 层级结构，**已全部列入第 9 章 G1 评审清单**，待与 M1/M2/M3 最终表字段核实后锁定。

#### 5.5.3 P2：CSV 公式注入防护工具类

```java
package com.dhu.fix.modules.analytics.util;

public final class CsvFormulaSanitizer {

    private CsvFormulaSanitizer() {}

    /**
     * 防止 Excel / WPS 将恶意文本作为公式执行（CSV Formula Injection）。
     */
    public static String escapeCell(String raw) {
        if (raw == null) {
            return "";
        }
        String sanitized = raw;
        if (!sanitized.isEmpty()) {
            char first = sanitized.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                sanitized = "'" + sanitized;
            }
        }
        String quoted = sanitized.replace("\"", "\"\"");
        return "\"" + quoted + "\"";
    }
}
```

---

## 6. 产品交互设计与用户操作流程（UX & UAT 规范）

> **跨模块前端边界声明**：公共顶部导航栏、登录壳与工单主列表/详情页壳分别归属 M1 与 M2；M4 仅拥有**质量交互插槽组件（嵌入工单详情页）**、**站内消息中心与铃铛组件**、**数据统计看板**、**SLA 运维管理**和**操作审计日志**页面，不擅自修改他人路由或业务页面。

### 6.1 四类角色权限、菜单导航、页面入口与数据范围

| 角色 | 侧边栏/顶栏入口（M4 相关） | 可见页面 / 组件 | 数据访问范围 | M4 禁止操作 |
|---|---|---|---|---|
| **REPORTER**<br>报修用户（学生/教师） | 顶栏消息铃铛；<br>「我的工单」→「工单详情」内嵌操作区 | `NotificationBell`、`NotificationCenter`、`InspectionModal`、`EvaluationModal`、`ReworkTimeline`、催办按钮 | 仅本人提交工单（`reporter_id == userId`）及本人消息（`receiver_id == userId`） | 不可看看板、不可改 SLA、不可看审计、不可替他人验收/评价 |
| **WORKER**<br>维修人员 | 顶栏消息铃铛；<br>「我的维修任务」→「工单详情」内嵌查看区 | `NotificationBell`、`NotificationCenter`、`ReworkTimeline`（只读）、本人被评价详情（只读） | 仅派给自己的工单验收/评价历史及本人消息 | 不可验收、不可自评或代评、不可看全局看板或他人评价 |
| **LOGISTICS_ADMIN**<br>后勤管理员 | 顶栏消息铃铛；<br>菜单「质量与运营」→「统计看板」「人员效率」「物料成本」「SLA 事件」「SLA 规则（只读）」 | `OverviewDashboard`、`WorkerEfficiencyView`、`MaterialCostView`、`SlaEventListView`、`SlaRuleConfigView`（只读态） | **严格限定所辖校区**（`allowedCampusIds`）；空校区集合时返回空数据（Fail-Closed） | **不可修改全局 SLA 规则**（`403`）、不可查系统操作审计（`403`）、不可跨校区查询 |
| **SYS_ADMIN**<br>系统管理员 | 顶栏消息铃铛；<br>菜单「运维与审计」→「统计看板」「SLA 规则配置」「SLA 事件」「操作审计日志」 | M4 全部管理与审计页面（含 `PUT /api/admin/sla-rules` 与 `OperationLogView`） | **全局全校区** | 不绕过业务状态机直接替报修人验收或代评价 |

### 6.2 M4 各子模块功能分层与页面结构

| 子模块 | 信息分层（一级入口 → 二级视图 → 操作弹窗/子面板） | 宿主页面归属 |
|---|---|---|
| **验收与评价（`quality`）** | 工单详情页（M2 宿主） → 质量控制插槽（当前轮次操作条 + `ReworkTimeline` 历史折叠面板） → `InspectionModal` / `EvaluationModal` | 嵌入 M2 工单详情页（通过 Props/Emit 契约通信） |
| **消息与催办（`notification`）** | 顶栏 `NotificationBell`（每 30 秒轮询 `unread-count`） → 下拉最近 5 条 / 点击进入独立页 `NotificationCenter` → 点击单条标为已读并路由跳转对应工单；工单详情页内含「催办」按钮 | `NotificationBell` 嵌入 M1 顶栏；`NotificationCenter` 为 M4 独立页面 |
| **统计分析（`analytics`）** | 独立二级菜单组：1) `OverviewDashboard`（9 大 KPI + 趋势 + 故障分布）；2) `WorkerEfficiencyView`（人员排行）；3) `MaterialCostView`（物料净成本）；4) P2 CSV 导出按钮 | M4 独立页面 |
| **SLA 运维（`sla`）** | 独立二级菜单组：1) `SlaRuleConfigView`（版本卡片 + `SYS_ADMIN` 发布新版本弹窗）；2) `SlaEventListView`（状态筛选 + 关联工单跳转） | M4 独立页面 |
| **审计日志（`audit`）** | `OperationLogView`（多条件检索栏 + 脱敏日志分页表格 + `traceId` 详情抽屉） | M4 独立页面（仅 `SYS_ADMIN` 可见） |

### 6.3 工单全状态中文映射与协同流转操作表

| 状态枚举 | 中文名称（建议 Tag 色） | 当前处理人 | 下一步操作者 | 允许操作（标注模块归属） | 操作后目标状态 |
|---|---|---|---|---|---|
| `PENDING_REVIEW` | 待审核（灰蓝） | 后勤管理员 | 后勤管理员 / 报修人 | 审核通过/补充/驳回（**M2**）；撤销（**M2**）；催办（**M4**） | `TO_ASSIGN` / `NEED_INFO` / `REJECTED` / `CANCELLED` |
| `NEED_INFO` | 待补充资料（橙） | 报修人 | 报修人 | 补充提交 / 撤销（**M2**） | `PENDING_REVIEW` / `CANCELLED` |
| `REJECTED` | 已驳回（红） | 无（终态） | 无 | 仅只读查看与统计（**M2/M4**） | 终态 |
| `CANCELLED` | 已撤销（浅灰） | 无（终态） | 无 | 仅只读查看与统计（**M2/M4**） | 终态 |
| `TO_ASSIGN` | 待派单（黄） | 后勤管理员/调度器 | 后勤管理员 / 维修人员 / 报修人 | 自动/人工派单/抢单（**M2**）；撤销（**M2**）；催办/每4h待分配提醒（**M4**） | `ASSIGNED` / `CANCELLED` |
| `ASSIGNED` | 待接单（蓝） | 已指派维修人员 | 维修人员 / 报修人 / SLA 任务 | 确认接单/拒单（**M3 发起调 M2**）；催办/接单超时自动重派（**M4 调 M2**） | `PROCESSING` / `TO_ASSIGN` / 重派 `ASSIGNED` |
| `PROCESSING` | 维修中（紫） | 维修人员 | 维修人员 / 管理员 / 报修人 | 进度与物料出库（**M3**）；批准转派（**M2+M3**）；提交完成（**M3 调 M2**）；催办/维修超时仅提醒（**M4**） | `TO_ACCEPT` / `TO_ASSIGN` |
| `TO_ACCEPT` | **待验收（青蓝）** | **报修人** | **报修人** | **验收通过 / 验收不通过返修（M4 调 M2）**；每24h待验收系统提醒（M4） | `COMPLETED` / `REWORK` |
| `REWORK` | **待返修协调（深橙）** | 后勤管理员 | 后勤管理员 | 协调重新进入待派单队列（**M2**，保留旧维修及验收记录）；催办（**M4**） | `TO_ASSIGN` |
| `COMPLETED` | **已完成（绿）** | **报修人（可选评价）** | 报修人（仅评价） | **提交一次性服务评价（M4，不阻塞关闭与容量释放）**；只读查阅历史 | 终态 |

### 6.4 M4 七大核心交互操作流程

1. **验收通过流程**：报修人进入 `TO_ACCEPT` 工单详情 → 点击「验收通过」→ 弹窗展示当前维修轮次与维修前后照片摘要 → 可选填备注，点击确认（带 `expectedVersion`）→ 调用 `POST /api/orders/{id}/inspection (passed=true)` → 成功提示并自动切换为 `COMPLETED`，随即高亮引导「去评价」（可关闭跳过，不影响工单完成）。
2. **验收返修与多轮历史流程**：报修人在 `TO_ACCEPT` 点击「验收不通过（申请返修）」→ 弹窗**动态必校验**返修原因（非空且 ≤ 500 字）→ 提交 `passed=false` → 工单原子切换为 `REWORK` → 详情页 `ReworkTimeline` 实时追加第 `k` 轮“验收未通过：xxx”，且第 `k` 轮维修与领料记录完整保留不被覆盖。
3. **独立五星评价流程**：仅当 `status == COMPLETED` 且 `GET /api/orders/{id}/evaluation` 返回 `data: null` 时，报修人可见「服务评价」按钮 → 弹窗用 `el-rate` 填写速度、态度、质量（1–5 星，均必填）及文字评语 → 提交后按钮变为「已评价（只读展示）」，再次请求拦截并提示 `409`。
4. **催办与冷却倒计时流程**：仅当工单处于等待工作人员处理的状态（`PENDING_REVIEW`、`TO_ASSIGN`、`ASSIGNED`、`PROCESSING`、`REWORK`）时，报修人可见「催办」按钮（`NEED_INFO`、`TO_ACCEPT` 及终态下隐藏按钮且后端返回 `409`）→ 点击调用 `POST /api/orders/{id}/urge` → 成功提示“已提醒当前处理人（维修人员/后勤管理员）”并本地进入 30 分钟冷却提示；若短时内再次触发后端返回 `429`，前端提示“该工单 30 分钟内已催办过，请耐心等待”。
5. **站内消息通知流程**：用户登录后顶栏 `NotificationBell` 立即请求并在后台每 30 秒轮询 `GET /api/notifications/unread-count`（页签失焦暂停轮询以省资源）→ 点击铃铛或「消息中心」分页加载消息 → 点击单条未读消息调用 `PATCH /api/notifications/{id}/read`（角标立即 `-1`）并跳转对应工单详情页。
6. **SLA 规则发布与超时异常处理流程**：`SYS_ADMIN` 在规则页提交新阈值 → 二次确认弹窗提示“仅对新进入接单/维修阶段的工单生效，不影响在途历史工单”→ 发布生成 `version + 1`；当 `SlaEventListView` 出现 `ESCALATED`（连续重派 2 次仍无人接单）或 `FAILED`（连续 3 次执行故障）事件时，后勤管理员点击事件行「去调度工单」直达 M2 人工派单页干预。
7. **多维统计看板操作流程**：管理员进入看板默认查询最近 30 天（`Asia/Shanghai` 自然日边界转为 UTC ISO 参数），`LOGISTICS_ADMIN` 校区下拉框仅列出其管辖校区（若未分配任何校区则置灰提示“暂未分配管辖校区，请联系系统管理员”）；任意比率类指标返回 `null` 时卡片直接渲染“暂无数据”。

### 6.5 全状态 UI 反馈机制规范表

| 交互状态 / HTTP 码 | 前端统一视觉呈现 | 恢复动作指引 |
|---|---|---|
| **Loading（加载中）** | 按钮置灰 `loading=true` 防连点；图表与表格显示 `el-skeleton` 骨架屏 | 请求返回或超时后自动恢复 |
| **Empty / 零分母** | 表格/消息列表显示 `el-empty`（“暂无消息/记录”）；KPI 比率为 `null` 显示 `-- / 暂无数据` | 提示放宽筛选时间范围 |
| **参数校验失败（`400`）** | 表单项下方红色内联报错（如“申请返修必须填写原因”） | 光标自动聚焦首个错误字段 |
| **未认证 / 登录过期（`401`）** | 全局提示“登录状态已过期，请重新登录” | 自动跳转登录页并保留 `redirect` 回跳路径 |
| **权限不足（`403`）** | 全局提示“当前账号无权执行该操作或查看该校区数据”，详情页按钮按角色条件隐藏 | 返回上一页或联系 `SYS_ADMIN` |
| **资源不存在 / 防越权隐藏（`404`）** | 展示友好空状态页（“工单或消息不存在”） | 提供「返回列表」按钮 |
| **重复提交 / 状态冲突（`409`）** | 弹出明确提示（如“工单已被其他操作更新”或“该轮次已验收”） | 提供「立即刷新工单」按钮拉取最新 `version` 与状态 |
| **催办限流（`429`）** | 警告提示“催办过于频繁，同工单每 30 分钟限催办 1 次” | 按钮进入冷却态 |
| **系统 / 依赖异常（`500` / `503`）** | 错误条展示友好文案 + **错误追踪号 `traceId` 及「一键复制」按钮**（不显示堆栈） | 用户复制 `traceId` 供管理员去 `OperationLogView` 检索排查 |

### 6.6 关键页面低保真原型与跨模块嵌入契约

#### 1) M2 工单详情页中的 M4 嵌入式交互区（与 M2 约定插槽契约）

- **约定 Props（由 M2 传入）**：`orderId: number`, `status: OrderStatus`, `version: number`, `repairRound: number`, `reporterId: number`, `currentUserId: number`, `currentUserRoles: string[]`
- **约定 Emits（M4 触发通知 M2 刷新）**：`@state-changed`（验收通过或返修成功后触发 M2 重新拉取工单详情与 `order_flow`）

```text
+-------------------------------------------------------------------------+
| [M2 宿主区域] 工单 #1024  状态：[待验收 TO_ACCEPT]   当前轮次：第 2 轮     |
| 故障描述 / 位置 / 维修前后照片对比 ...                                   |
+-------------------------------------------------------------------------+
| [M4 嵌入质量区 - 顶部操作条]                                             |
|   * 当 status ∈ {PENDING_REVIEW, TO_ASSIGN, ASSIGNED, PROCESSING, REWORK}  |
|     且 reporterId==currentUserId:                                         |
|       [ 催办当前处理人 ]                                                 |
|   * 当 status=='TO_ACCEPT' && reporterId==currentUserId:                 |
|       [ 验收通过 ]   [ 不通过·申请返修 ]                                 |
|   * 当 status=='COMPLETED' && reporterId==currentUserId && 未评价:       |
|       [ 立即服务评价 (五星) ]                                            |
+-------------------------------------------------------------------------+
| [M4 嵌入组件 ReworkTimeline] 维修与验收历史（按轮次折叠）                  |
|   ▼ 第 2 轮 | 维修人：张师傅 | 维修措施：更换阀门 | [待验收]              |
|   ▶ 第 1 轮 | 维修人：李师傅 | 验收结果：❌ 不通过（仍渗水）| 领料：¥45   |
+-------------------------------------------------------------------------+
```

#### 2) ECharts 综合统计看板页（`OverviewDashboard.vue`）

```text
+-------------------------------------------------------------------------+
| 统计看板   时间：[ 2026-11-01 ~ 2026-11-30 ]  校区：[ 松江校区 v ] [查询] |
+-------------------------------------------------------------------------+
| [报修总量: 128]  [完成率: 89.2%]  [自动派单成功率: 94.1%]  [SLA达标: 91%] |
| [平均接单: 22m]  [平均维修: 2.4h] [返修率: 4.5%] [满意度: 4.6★ (n=82)]   |
| [物料净成本: ¥3,420.50（仅物料净消耗，不含人工成本）]                     |
+------------------------------------+------------------------------------+
| 报修与完成趋势 (ECharts 折线图)     | 故障类型分布 (ECharts 饼图/柱状图)  |
|   [日 / 周 / 月] 切换               |   水电 45% | 空调 30% | 网络 25%   |
+------------------------------------+------------------------------------+
```

#### 3) 消息中心与 SLA/审计运维列表（统一列表页结构）

```text
+-------------------------------------------------------------------------+
| 站内消息中心                                           未读消息：3 条     |
| 筛选：[ 全部 v ] [ 仅看未读 ]                                            |
| ----------------------------------------------------------------------- |
| ● [SLA告警] 工单 #1024 接单超时自动改派给您           10分钟前  [去查看] |
| ○ [进度通知] 工单 #1019 第1轮维修已验收通过            2小时前  [已读]   |
+-------------------------------------------------------------------------+
```

### 6.7 用户操作验收标准（UAT Checklist）

- [ ] **角色隔离**：报修人访问 `/statistics` 或 `/admin/operation-logs` 前端路由拦截且后端接口返回 `403`；后勤管理员无法修改 SLA 规则也无法查询非管辖校区或未绑定校区时的全校数据。
- [ ] **闭环无阻**：报修人验收通过后不填写评价，工单即刻转为 `COMPLETED`；之后随时可补填一次评价且仅能提交一次。
- [ ] **反馈清晰**：返修未填原因按钮拦截、版本过期 `409` 提示刷新、催办第 2 次提示 `429` 冷却、系统报错展示可复制 `traceId`。
- [ ] **并行隔离**：第 1–2 周使用 `VITE_USE_MOCK=true` 独立验证所有交互与状态展示，生产构建关闭 Mock。

---

## 7. 四周开发排期与任务级 TDD 实施蓝图

所有任务严格遵循小组规定的 **TDD 五步闭环**：
1. 先写预期失败的测试 → 2. 运行并确认因缺失实现而失败 → 3. 编写最小可用代码 → 4. 运行测试及构建全绿 → 5. 小步 Commit 与证据留存。

### 7.1 四周总体节奏（对齐 G1–G4）

| 周次 | 里程碑 | M4 核心任务 | 跨模块联调检查点 |
|---|---|---|---|
| **第 1 周** | **G1** | 评审冻结 6 张表 DDL、对外 Service 契约与 REST 路由；完善 `04_quality.sql`；搭建 M4 模块骨架与 `src/test` Stub | **联调点 1**：召开 G1 评审会，冻结第 9 章 11 项跨模块契约 |
| **第 2 周** | **G2** | 完成 **P0**：`M4-01`（验收/返修/评价）、`M4-02`（AOP 审计）、`M4-03`（基础统计 + 故障分布与 ECharts 看板） | **联调点 2**：与 M2 联调验收/返修共享事务；全员接入 `@OperationLog` |
| **第 3 周** | **G3** | 完成 **P1**：`M4-04`（站内消息/催办/水位线补扫）、`M4-05`（SLA 状态机/重派计数/恢复重试）、`M4-06`（全量报表 + 5 项独立实验） | **联调点 3**：与 M1 联调催办 `@RateLimit` 与校区范围；与 M2 联调重派竞态；与 M3 核对材料成本 |
| **第 4 周** | **G4** | 全链路回归（E08/09/10/11/15/16）、整理实验报告与 SQL 快照、撰写个人期末报告与 5 分钟 PPT 素材；视余量做 `M4-07` | **联调点 4**：Docker Compose 干净环境全链路彩排 |

### 7.2 各子任务实施卡片（M4-01 ~ M4-07）

- **M4-01：验收、返修与评价（P0）**
  - **前置依赖**：M1 `IdentityService` 与 `workerId->userId` 查询、M2 `WorkOrderService.lockForBusiness` & `transition`（第 1–2 周先用 `src/test` Stub）。
  - **开发步骤**：建表与 Entity/Mapper → 写 `AcceptanceTransactionIT` 失败测试（含越权、不填原因、并发双验收、事务回滚） → 实现 `AcceptanceServiceImpl`、`EvaluationServiceImpl`、`EvaluationQueryServiceImpl` → 联调前端嵌入区与时间线。
  - **测试与验收**：403 越权拦截、409 重复提交拦截、M2 状态同步成功、评价不阻塞关闭。

- **M4-02：Spring AOP 操作审计与性能监控（P0）**
  - **前置依赖**：`operation_log` 表、MDC `traceId`、全局 `@EnableTransactionManagement` 顺序确认。
  - **开发步骤**：定义 `@OperationLog` / `@PerformanceMonitor` → 写 `AuditTransactionIT` 失败测试（含 `@Order` 外层包裹提交期回滚、`REQUIRES_NEW` 故障隔离、增强脱敏测试） → 实现 `OperationLogAspect`、`OperationLogWriter`、`SensitiveDataMasker` → 实现仅 `SYS_ADMIN` 可见的日志分页页。
  - **测试与验收**：事务回滚时审计表必记 `ROLLED_BACK` 且无 `SUCCESS`；敏感字段与 JWT/签名 URL 完全打码。

- **M4-03：基础统计 SQL 与 ECharts 看板（P0）**
  - **前置依赖**：M1 `campus_location` 与权限范围字段、M2 `repair_order` 与 `fault_category` 字段确认。
  - **开发步骤**：设计固定种子数据集 → 写 `AnalyticsMapperIT` 失败测试（含 Fail-Closed 空集合越权拦截） → 编写 `AnalyticsMapper.xml` 基础指标 + 故障类型分布 SQL → 实现 `OverviewDashboard.vue`。
  - **测试与验收**：前端 KPI 及分布与 SQL 手算一致；分母为 0 正常提示“暂无数据”。

- **M4-04：站内消息、催办与停机水位线补扫（P1）**
  - **前置依赖**：M1 `@RateLimit`、M2 `order_flow` 只读水位线游标接口。
  - **开发步骤**：写 `NotificationCompensationIT`（统一 `event_key` 去重、模拟 2 小时停机补扫、催办限流） → 实现 `NotificationServiceImpl`（`AFTER_COMMIT`）、`OrderFlowNotificationCompensator`、`UrgeServiceImpl` → 实现消息中心与 30s 角标轮询。
  - **测试与验收**：实时+补扫仅插 1 条；停机恢复 0 漏发；30 分钟内第 2 次催办返回 `429`。

- **M4-05：SLA 规则快照、事件状态机与幂等定时调度（P1）**
  - **前置依赖**：`TimeClockConfig`、M2 `DispatchService.reassignExpired` 与 `findSlaCandidates`。
  - **开发步骤**：写 `SlaIdempotencyIT`（固定 `Clock` 3 次扫描 + 瞬时故障指数退避 + 跨 `repair_round` 重派上限 2 次 + 并发接单竞态） → 实现 `SlaRuleServiceImpl`（仅 `SYS_ADMIN` 发布新版）、`SlaScanTask`、`SlaEventServiceImpl` → 实现规则管理与事件追踪前端页。
  - **测试与验收**：E10 重复提醒为 0；E11 已接单工单不被覆盖；跨轮连续重派 2 次后升级 `ESCALATED`；瞬时异常可退避恢复。

- **M4-06：全量分析报表与 M4 独立实验（P1）**
  - **前置依赖**：M4-03、M2/M3 只读字段与历史 SLA 快照方案确认。
  - **开发步骤**：补充 `AnalyticsMapper.xml` 接单/维修耗时、SLA 达标率、材料净成本与人员效率查询 → 按 [实验手册](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/experiments/M4/README.md) 完成 5 项实验并留存原始日志与 SQL 快照。

- **M4-07：CSV 导出与高级增强（P2，可裁剪）**
  - **前置依赖**：G3 全部通过。
  - **开发步骤**：先写 `CsvFormulaSanitizerTest` → 实现带校区权限校验的流式导出接口。

### 7.3 独立开发 vs 跨模块依赖边界矩阵（指导并行开发）

| 能力项 | 可否不依赖他人代码先行开发与验证？ | 独立开发范围（G1 冻结后即可开工） | 必须等跨模块联调才能最终闭环的部分 |
|---|---|---|---|
| **M4 6张表 DDL、Entity、Mapper、VO/DTO** | **完全独立** | `04_quality.sql`、6 个实体及基础 Mapper XML 与单元测试 | 合并入全组 `schema.sql` |
| **Spring AOP 审计切面（`audit`）** | **完全独立** | `@OperationLog`、`@PerformanceMonitor`、`OperationLogAspect`、`OperationLogWriter`、`SensitiveDataMasker`、`AuditTransactionIT` | M1/M2/M3 在各自业务方法挂载 `@OperationLog` 注解 |
| **质量评分与评价（`evaluation` 内部）** | **高度独立** | `EvaluationQueryServiceImpl` 分数换算、验收/评价实体校验、基于 `src/test` `InMemoryWorkOrderStub` 跑通 `AcceptanceTransactionIT` | 替换 Stub，联调 M2 真实 `WorkOrderService` 共享事务与 M1 `workerId->userId` |
| **SLA 规则版本化与事件状态机（`sla` 内部）** | **高度独立** | `TimeClockConfig`、`SlaRuleServiceImpl`、指数退避与状态机逻辑、基于 Stub 跑通 `SlaIdempotencyIT` | 联调 M2 真实 `DispatchService.reassignExpired` 与 `findSlaCandidates` |
| **站内消息与本地持久化（`notification` 内部）** | **高度独立** | `NotificationServiceImpl`（`AFTER_COMMIT`）、唯一键去重、前端消息中心与角标轮询（Mock） | 接入 M1 `@RateLimit`（催办）、M2 `order_flow` 水位线接口与 M1 顶栏铃铛位 |
| **统计看板 SQL 与 ECharts（`analytics`）** | **部分独立** | 先依据确认字段写完 `AnalyticsMapper.xml`、Service 权限拦截逻辑与前端 ECharts 看板（Mock） | **依赖 M1/M2/M3 最终建表 DDL** 才能在真实 MySQL 跑通 `AnalyticsMapperIT` |

---

## 8. 自动化测试策略与端到端验收矩阵

### 8.1 M4 集成测试类与端到端用例覆盖

| 测试类 | 对应 E2E 用例 | 核心验证断言 |
|---|---|---|
| `AcceptanceTransactionIT` | **E08, E09** | 1. 验收失败必须填原因（DB `chk_acceptance_reason_required` + DTO 双校验）且触发返修，旧轮次保留；<br>2. M2 状态流转失败时 `repair_acceptance` 同步回滚；<br>3. 验收通过不评价仍正常闭环；随后可评价且仅可评价 1 次 |
| `SlaIdempotencyIT` | **E10, E11** | 1. 固定 `Clock` 扫描 3 次重复提醒 = 0；<br>2. 瞬时异常转 `RETRY_WAIT` 指数退避恢复，达 3 次转 `FAILED`；<br>3. **跨 `repair_round(1->2->3)` 连续自动重派达 2 次升级 `ESCALATED`，返修后计数清零**；<br>4. 并发接单与重派仅 1 个合法状态成功，绝不覆盖已接单 |
| `NotificationCompensationIT` | **E10（扩展）** | 1. 实时 `AFTER_COMMIT` 与补偿扫库共用统一 `event_key`，绝不重复；<br>2. 模拟停机 2 小时重启后及 **30s MVCC 迟提交空洞**下均 0 漏发追平 |
| `AuditTransactionIT` | **E15** | 1. `@Order` 外层包裹 `@Transactional`，正常提交记 `SUCCESS`，业务/外层事务/提交期回滚均记 `ROLLED_BACK`；<br>2. `REQUIRES_NEW` 建连失败与提交期失败双层隔离，不吞业务异常；<br>3. 白名单摘要优先 + 黑名单兜底（JSON/JWT/Cookie/邮箱/手机/身份证/签名 URL） |
| `AnalyticsMapperIT` | **E16** | 1. 黄金种子数据 9 大指标 + SLA 达标率 + 故障分布与手算偏差 = 0；<br>2. 空校区零分母返回 `null`/`0`；<br>3. **Fail-Closed：`LOGISTICS_ADMIN` 空校区集合及越界 `campusId` 绝不泄漏任何数据** |

### 8.2 标准执行命令（脚手架初始化后执行）

```bash
# 运行 M4 单个单元测试或集成测试
cd backend
mvn -Dtest=AcceptanceTransactionIT test
mvn -Dtest=SlaIdempotencyIT,NotificationCompensationIT,AuditTransactionIT,AnalyticsMapperIT test

# 运行后端全量单元 + 集成测试
mvn clean verify

# 前端类型检查、测试与构建
cd ../frontend
npm ci
npm run typecheck
npm run test
npm run build
```

> 详细实验步骤、黄金种子数据（含精确 SLA 达标率与故障分布手算基准）、MySQL 核对 SQL 及结果记录表，见：[M4 独立技术实验手册](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/experiments/M4/README.md)。

---

## 9. G1 小组评审待确认清单与开发就绪度评估

### 9.1 G1 小组会议必确认清单（11 项跨模块契约）

在编码启动前的 G1 评审会上，**必须与 M1、M2、M3 逐项拍板以下 11 个事项**（当前均未假定已实现）：

| 序号 | 待确认事项 | 涉及成员 | M4 提案建议方案 | 状态 |
|---|---|---|---|---|
| **G1-1** | 维修人员质量分默认值及低样本量规则 | M4 ↔ M2 | 无评价返回 `OptionalInt.empty()`（M2 兜底 `80`）；提供 `workerQualitySummary` 含样本量，确认是否对样本 `< 3` 做平滑 | 待确认 |
| **G1-2** | `AnalyticsMapper` 只读跨表字段 & `campus_location` 层级 | M4 ↔ M1/M2/M3 | 确认 `dispatch_record.dispatch_mode`、`material_request.status='ISSUED'`、`repair_order.sla_rule_version`；建议 `campus_location` 冗余 `campus_id`（否则 M4 采用 3 级自关联兼容） | 待确认 |
| **G1-3** | `SlaScanTask` 读取待监控工单契约 | M4 ↔ M2 | 建议由 M2 `WorkOrderQueryService` 提供 `findSlaCandidates(status, deadlineBeforeOrNull, page, size)` | 待确认 |
| **G1-4** | `order_flow` 水位线补扫契约与统一 `event_key` | M4 ↔ M2 | 建议由 M2 提供 `findFlowIdWatermarkSince(Instant)` 与 `listFlowsAfter(long scanFrom, int limit)`（支持 M4 30s 提交滞后 + 重叠窗口防 MVCC 空洞）；M2 侧如自行发流转通知须共用 `order:{orderId}:v{version}:{action}` | 待确认 |
| **G1-5** | `DispatchService.reassignExpired` 上限校验与冲突枚举 | M4 ↔ M2 | 确认 M2 行锁内校验乐观锁 `(orderId, expectedVersion)` 保证命令幂等、并在 `ACCEPT`/人工派单/`REWORK` 后重置连续自动重派上限（2 次），返回 `"ASSIGNED"` / `"CONFLICT"` / `"MAX_RETRY_EXCEEDED"` / `"NO_CANDIDATE"` | 待确认 |
| **G1-6** | `worker_profile.id` 与 `sys_user.id` 映射 & 校区管理员查询 | M4 ↔ M1 | 建议 M1 `WorkerDirectoryService` 提供 `findUserIdByWorkerId(long)` 与 `listAdminUserIdsByCampus(long)` | 待确认 |
| **G1-7** | 主键策略、`operation_log.target_id` 类型与物理外键 | 全员 | `04_quality.sql` 暂定 `AUTO_INCREMENT`、无跨模块物理 FK、`target_id` 为 `VARCHAR(64)` | 待确认 |
| **G1-8** | `@RateLimit` 注解签名与 `LOGISTICS_ADMIN` 校区权限字段 | M4 ↔ M1 | 确认 `@RateLimit` 属性名与 SpEL Key 写法；确认 `Actor` 携带或由 `AdminScopeService` 查询 `allowedCampusIds` | 待确认 |
| **G1-9** | 历史 SLA 阶段截止时间快照方案（方案 A vs 方案 B） | M4 ↔ M2 | 推荐**方案 A**（M2 在 `order_flow` 增加 `phase_deadline` 快照）；若不改 M2 表则锁定**方案 B**（关联不可变 `sla_rule(priority, version)`） | 待确认 |
| **G1-10** | 权限与轻量接口微调确认 | 全员 | 确认 `PUT /api/admin/sla-rules` 仅限 `SYS_ADMIN`、`GET /api/orders/{id}/evaluation` 未评返回 `200+null`、新增 `GET /api/notifications/unread-count` | 待确认 |
| **G1-11** | 全局 `@EnableTransactionManagement` 顺序与 `TimeClockConfig` 归属 | M4 ↔ M1 | 确认全组 `@EnableTransactionManagement` 保持默认 `Ordered.LOWEST_PRECEDENCE`（使 M4 `@Order(LOWEST_PRECEDENCE - 10)` 稳定包在事务外层），确认 `Clock` Bean 放在公共 `config` | 待确认 |

### 9.2 M4 开发就绪度评估、剩余阻塞项与下一阶段实施顺序

1. **开发就绪度结论**：**内部设计已达到“可立即启动开发”状态（就绪度 95%）**。M4 自有的 6 张表结构、事件状态机、并发与幂等机制、AOP 事务感知隔离、Fail-Closed 权限模型、交互原型与 5 项实验方案均已完成闭环设计。
2. **剩余外部阻塞项（均属跨模块对齐，无 M4 内部设计缺口）**：
   - **阻塞项 B1（影响建库合表与第 2 周 P0 联调）**：G1 尚未冻结 `G1-2`（跨表只读字段）、`G1-6`（`workerId -> userId`）、`G1-7`（主键策略）。
   - **阻塞项 B2（影响第 2 周末端到端验收联调）**：M1 公共脚手架（Boot 工程/统一异常/`@RateLimit`）与 M2 `WorkOrderService` / `DispatchService` 接口包路径尚未落仓（第 1–2 周 M4 可先通过 `src/test/stub` 与前端 Mock 并行开发）。
   - **阻塞项 B3（影响第 3 周 P1 联调）**：`G1-3`（SLA 候选查询）、`G1-4`（`order_flow` 水位线接口）、`G1-5`（`MAX_RETRY_EXCEEDED` 枚举）与 `G1-9`（历史 SLA 达标率方案 A/B 拍板）。
3. **下一阶段建议实施顺序**：
   1. **Step 1（G1 会议）**：携第 9.1 节清单与 M1/M2/M3 冻结 11 项跨模块契约及精确依赖版本号，合并 `04_quality.sql` 进全组 `schema.sql`。
   2. **Step 2（独立先行编码，不等待他人业务实现）**：在 M1 脚手架初始化后，立即并行开发 **AOP 审计切面（`M4-02`）→ 验收/评价内核与 Stub 测试（`M4-01`）→ SLA 状态机与规则配置（`M4-05` 内部逻辑）→ 消息服务与前端 Mock 页面**。
   3. **Step 3（跨表只读与联调闭环）**：M2/M3 表结构与接口就位后，接入 `AnalyticsMapper.xml`（`M4-03`/`M4-06`）、替换 `src/test` Stub 进行 G2/G3 跨模块联调，依次跑通 **EXP-M4-01 ~ EXP-M4-05** 并归档实验证据。

---

## 10. 高频坑点避坑清单与期末答辩素材归档

### 10.1 十大高发坑点避坑清单

1. **SLA 重派按当前 `repair_round` 计数归零**：M2 每次重派递增 `repair_round` 时，按当前轮次计数永远是 0。**规避**：统计最近一次返修验收之后的跨轮连续 `ACCEPT_TIMEOUT + REASSIGNED` 次数，并由 M2 行锁最终拦截。
2. **SLA 幂等事件插入后调 M2 失败导致永久僵死**：只写 `PENDING` 无退避重试会永远卡死。**规避**：拆分登记与抢占执行，支持 `RETRY_WAIT` 指数退避（最多 3 次）及僵死 `PROCESSING` 恢复。
3. **实时通知与补扫 `event_key` 不一致**：两套 Key 格式会导致必发重复消息。**规避**：统一使用 `order:{orderId}:v{orderVersion}:{action}` 并改用单调 `flow_id` 水位线补扫。
4. **Spring AOP 同类自调用失效 & 切面顺序错误**：`OperationLogAspect` 必须加 `@Order(Ordered.LOWEST_PRECEDENCE - 10)` 包在 `@Transactional` 外层，拆分 `OperationLogWriter` 独立 Bean 并在切面外层再 `try-catch` 隔离连接池故障。
5. **空权限集合 `allowedCampusIds=[]` 跳过过滤条件导致越权**：XML `<if test="size > 0">` 在空集合时不生效会暴露全校数据。**规避**：采用 Fail-Closed 模式，空集合强制 `AND 1 = 0` 并前置返回 `403`/空统计。
6. **`<sql>` 片段内含 `<where>` 与外层 `AND` 拼接产生语法错误**：公共过滤片段只放 `AND ...` 条件，由每个 `<select>` 外层统一写 `<where>`。
7. **事务未提交就发通知**：必须在 `TransactionPhase.AFTER_COMMIT` 后落库通知，防止业务回滚出现“幽灵消息”。
8. **`worker_id` 与 `user_id` 混用**：发通知用 `sys_user.id`；评价表与 `EvaluationQueryService` 一律用 `worker_profile.id`。
9. **多表 JOIN 统计计数翻倍**：必须按单一粒度独立子查询或分查询聚合，绝不直接笛卡尔积 `COUNT(*)`。
10. **时间硬编码与时区混淆**：MySQL 存 UTC，业务代码严禁 `Instant.now()`，全部注入 `Clock`；前端及按日趋势分桶显式转 `Asia/Shanghai`。

### 10.2 期末个人报告与 5 分钟答辩随手归档清单

在每完成一个里程碑（G1–G4）时，顺手将以下真实产物归档至 `docs/experiments/M4/` 或个人工作日志中：

- [ ] **Git 提交记录截图/导出**：覆盖 M4-01 ~ M4-06 的真实提交日志与代码评审记录。
- [ ] **关键源码片段与注释**：`AcceptanceServiceImpl`、`OperationLogAspect` + `OperationLogWriter`、`SlaScanTask` + `SlaEventServiceImpl`、`AnalyticsMapper.xml`。
- [ ] **数据库前后对照 SQL 快照**：事务回滚前后 `repair_acceptance` 与 `operation_log` 对照结果。
- [ ] **5 项独立实验原始输出**：固定 `Clock` 3 次扫描与退避恢复日志、跨轮重派上限与并发竞态报告、AOP 事务顺序与隔离报告、黄金数据手算 vs SQL 核对表、停机水位线补扫日志。
- [ ] **前端运行真实截图（5 分钟演示用）**：报修人验收/返修、五星评价、ECharts 多维统计看板、SLA 超时事件列表、脱敏操作审计列表。
