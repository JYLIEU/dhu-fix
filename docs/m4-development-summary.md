# DHU Fix｜成员四（M4：验收评价与自动化运维）独立开发阶段总结与验收报告

> 文档版本：v1.0 · 分支：`feature/m4-quality` · 基线提交：`70b1d31` · 更新日期：2026-12-01  
> 用途：作为后续 M1 / M2 / M3 跨模块系统集成的正式技术依据，以及个人期末课程报告与答辩材料编写基准。  
> 关联文档：
> - 详细开发指南：[docs/m4-development-guide.md](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/m4-development-guide.md)
> - 跨模块补充契约：[DHU-Fix-M4-跨模块接口补充契约.md](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/DHU-Fix-M4-跨模块接口补充契约.md)
> - 数据库迁移脚本：[sql/migrations/04_quality.sql](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/sql/migrations/04_quality.sql)
> - 独立技术实验手册：[docs/experiments/M4/README.md](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/experiments/M4/README.md)

---

## 0. 真实性与三态验证口径声明

为保证跨模块联调与课程报告的学术严谨性，本报告严格区分以下三类验证状态，不将测试替身（Stub）等价为真实跨模块联调：

| 状态标识 | 含义说明 | 对应证据范围 |
|---|---|---|
| **已实现（M4 独立源码）** | M4 自有的表结构、实体、Mapper XML、Service、Controller、AOP 切面、定时任务及 Vue3 页面/组件已完整编码并纳入 `feature/m4-quality` | `sql/migrations/04_quality.sql`、86 个后端业务 Java、7 个 Mapper XML、22 个前端新增文件 |
| **测试替身实测（H2 + MySQL 8.0.44）** | 在真实 **H2 (MODE=MySQL)** 与真实 **MySQL 8.0.44**（UTC、`ONLY_FULL_GROUP_BY`、`STRICT_TRANS_TABLES`）中运行 M4 持久化、事务、AOP 与 SQL 逻辑；M1/M2/M3 跨模块端口由 `src/test/java/com/dhu/fix/modules/stub/` 替身提供 | 后端 H2 全量 45 测试、MySQL 8.0.44 实测 26 个 `*IT` 测试、MySQL 8 直接 SQL 核对快照、前端 `typecheck`/`vitest`/`build` |
| **待跨模块真实联调** | 依赖 M1（认证、目录、校区权限、Redis `@RateLimit`、前端壳）与 M2（工单行锁、状态机、调度重派、`order_flow` 游标、工单详情插槽）真实代码的端到端闭环 | 尚未执行（当前仓库尚无 M1 源码及 M2 业务实现）；已在第 10 章明确联调方案与验收标准 |

---

## 一、原定分工完成情况总览（M4-01 ~ M4-07）

对照 [m4-development-guide.md](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/m4-development-guide.md) 第 1.2 节（总计 85h 规划），所有 **P0、P1 及 P2（M4-07）** 独立可开发部分均已编码并完成双环境（H2 + MySQL 8.0.44）验证，具体对照如下：

| 任务编号 | 优先级 | 规划工时 | 原定核心交付范围 | 当前状态 | 已独立交付并实测部分 | 必须等待 M1/M2 真实代码闭环部分 |
|---|---|---:|---|---|---|---|
| **M4-01** | **P0** | 16h | 验收（通过/返修）、返修历史查看、星级评价与质量分计算 | **独立开发与 Stub 实测完成** | `repair_acceptance` / `repair_evaluation` 表与 Mapper、防重与参数/状态校验、`EvaluationQueryService` 质量分与样本量、`AcceptanceTransactionIT`（4/4 通过）、前端验收/评价弹窗与返修时间线 | 替换 `WorkOrderLifecycleGateway` Stub，与 M2 `WorkOrderService` 在真实 `repair_order` 上联调共享事务及 M1 `workerId -> userId` 映射 |
| **M4-02** | **P0** | 14h | Spring AOP `@OperationLog` 与 `@PerformanceMonitor` 切面、日志查询 | **完全独立完成并实测** | 注解、外层 `@Order` 事务感知切面、独立 `OperationLogWriter`（`REQUIRES_NEW`）、`SensitiveDataMasker` 白名单+黑名单脱敏、只读分页接口与前端审计页；`AuditTransactionIT`（7/7）+ `OperationLogAspectIsolationTest`（1/1）+ `SensitiveDataMaskerTest`（1/1） | M1/M2/M3 在各自写接口方法上标注 `@OperationLog`，以及接入 M1 真实全局 MDC `traceId` 过滤器 |
| **M4-03** | **P0** | 14h | 基础统计 SQL（总量/完成率/类型分布）与 ECharts 基础看板 | **独立 SQL 与看板实测完成** | `AnalyticsMapper.xml` 聚合 SQL、`AnalyticsServiceImpl` Fail-Closed 校区权限拦截、黄金 8 单数据 H2 与 MySQL 8.0.44 双验证、`OverviewDashboard.vue` ECharts 看板 | 对接 M1 真实 `AdminScopeService` 与 `campus_location` 真实表数据（需确认超过 3 级层级的处置） |
| **M4-04** | **P1** | 13h | 站内通知、未读角标轮询、催办限流、统一事件键与停机水位线补扫 | **独立开发与 Stub 实测完成** | `NotificationServiceImpl`（`AFTER_COMMIT` + `REQUIRES_NEW`）、`UrgeServiceImpl`（状态过滤+3级校区解析+先判后扣）、`OrderFlowNotificationCompensator`（30s 安全滞后+50 ID 回看）、`NotificationCompensationIT`（4/4）及前端铃铛/消息中心 | 接入 M1 Redis `@RateLimit` 与 `IdentityDirectoryGateway`、M2 `order_flow` 游标查询；将 `NotificationBell.vue` 嵌入 M1 顶栏 |
| **M4-05** | **P1** | 14h | SLA 规则版本化、事件状态机、指数退避恢复、跨轮重派上限 | **独立开发与 Stub 实测完成** | `M4ClockAndSchedulingConfig`、`SlaRuleServiceImpl`（仅 `SYS_ADMIN` 升版）、`SlaScanTask` + `SlaEventServiceImpl`（两阶段扫描+`RETRY_WAIT` 退避+跨轮重派上限+并发跳过+提醒前复核）、`SlaIdempotencyIT`（7/7）与规则/事件前端页 | 接入 M2 真实 `SlaOrderQueryGateway` 与支持 `commandId` 幂等重放的 `DispatchService.reassignExpired` |
| **M4-06** | **P1** | 10h | 9 大质量/成本/效率/调度指标全量报表 + 5 项独立技术实验 | **独立开发与 MySQL 8 实测完成** | `AnalyticsMapper.xml` 全部 9 大指标 + 人员效率 + 物料净成本、5 项实验代码与 MySQL 8.0.44 实验脚本包、原始日志与 SQL 快照归档 | 与 M2 确认历史 SLA 方案 A/B，与 M3 真实业务流水进行联调期净成本核对 |
| **M4-07** | **P2** | 4h | CSV 报表导出（防公式注入）与配套测试 | **已完成（额外前置交付）** | `CsvFormulaSanitizer`（转义 `= + - @ \t \r` 并加 UTF-8 BOM）、`/api/statistics/export`（同步执行校区 Fail-Closed 校验）、`CsvFormulaSanitizerTest`（1/1）及前端导出按钮 | 同 `analytics` 模块接入 M1 真实校区授权 |

---

## 二、五大后端子模块与四大前端视图域功能实现

### 2.1 数据库模型（6 张表）

在 [sql/migrations/04_quality.sql](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/sql/migrations/04_quality.sql) 中定义（InnoDB、`utf8mb4` / `utf8mb4_0900_ai_ci`、时间统一 `DATETIME(3)` UTC）：

1. **`repair_acceptance`（维修验收记录表）**：唯一索引 `uk_acceptance_order_round (order_id, repair_round)`，约束 `chk_acceptance_reason_required` 保证不通过时 `reason` 非空。
2. **`repair_evaluation`（维修服务评价表）**：唯一索引 `uk_evaluation_order (order_id)`，`worker_id` 明确引用 `worker_profile.id`，三维评分约束 `BETWEEN 1 AND 5`。
3. **`notification`（站内通知表）**：联合唯一索引 `uk_notification_event_receiver (event_key, receiver_id)` 消除实时与补扫重复；查询索引 `idx_notification_receiver_read_time`。
4. **`sla_rule`（SLA 时限规则版本表）**：唯一索引 `uk_sla_rule_priority_version (priority, version)`，内含课程模拟初始种子 `URGENT(15m/120m)`、`HIGH(60m/480m)`、`NORMAL(240m/2880m)`（`version = 1`）。
5. **`sla_event`（SLA 超时监控与幂等事件表）**：唯一索引 `uk_sla_event_key (event_key)`（格式 `{orderId}:{repairRound}:{phaseVersion}:{eventType}`），含 `retry_count`、`next_retry_at`、`last_error` 支撑退避恢复与排障。
6. **`operation_log`（Spring AOP 操作审计日志表）**：Append-Only 只追加设计，无 `updated_at`，不提供改删接口，索引覆盖 `actor_user_id`、`trace_id`、`action`。

### 2.2 后端子模块、对外契约与跨模块 SPI

1. **M4 对外提供的 Java 契约（`contracts/`）**：
   - [EvaluationQueryService.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/evaluation/contracts/EvaluationQueryService.java)：提供 `workerQuality(long)` 与 `workerQualitySummary(long)`（返回 `OptionalInt` 百分制均分与 `validEvaluationCount` 样本数，供 M2 派单算法调用）。
   - [SlaRuleService.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/sla/contracts/SlaRuleService.java)：提供 `resolve(priority, phase, start)` 返回不可变 `SlaDeadline(deadline, ruleVersion)`。
   - [NotificationService.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/notification/contracts/NotificationService.java)：提供 `publish(NotificationCommand)`，事务内自动延迟至 `AFTER_COMMIT` 写入，非事务直接幂等落库。
   - [OperationLog.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/audit/annotation/OperationLog.java)、[PerformanceMonitor.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/audit/annotation/PerformanceMonitor.java) 与 [AuditSummaryProvider.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/audit/annotation/AuditSummaryProvider.java)：供全组标注关键业务方法。
2. **M4 依赖的跨模块 SPI 端口（`spi/`，通过 `ObjectProvider` 解耦，未接入时统一返回 `503`）**：
   - [WorkOrderLifecycleGateway.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/evaluation/spi/WorkOrderLifecycleGateway.java)（对应 M2 `lockForBusiness` / `requireVisible`）
   - [IdentityDirectoryGateway.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/notification/spi/IdentityDirectoryGateway.java)（对应 M1 `findUserIdByWorkerId` / `listCampusIds` / `listAdminUserIdsByCampus` / `resolveCampusIdByLocationId`）
   - [UrgeRateLimitGateway.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/notification/spi/UrgeRateLimitGateway.java)（对应 M1 Redis `@RateLimit`）
   - [OrderFlowQueryGateway.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/notification/spi/OrderFlowQueryGateway.java)（对应 M2 `findFlowIdWatermarkSince` / `listFlowsAfter`）
   - [SlaOrderQueryGateway.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/sla/spi/SlaOrderQueryGateway.java) 与 [SlaDispatchGateway.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/sla/spi/SlaDispatchGateway.java)（对应 M2 `findSlaCandidates` / `findByOrderId` / `reassignExpired`）
3. **REST API 路由实现（共 17 个端点，均挂载于 `/api`）**：
   - 验收与评价（[EvaluationController.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/evaluation/controller/EvaluationController.java)）：`POST /api/orders/{id}/inspection`、`GET /api/orders/{id}/acceptances`、`POST /api/orders/{id}/evaluation`、`GET /api/orders/{id}/evaluation`（未评价返回 `200 + data: null`）。
   - 消息与催办（[NotificationController.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/notification/controller/NotificationController.java)）：`GET /api/notifications`、`GET /api/notifications/unread-count`、`PATCH /api/notifications/{id}/read`、`POST /api/orders/{id}/urge`。
   - SLA 管理（[SlaAdminController.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/sla/controller/SlaAdminController.java)）：`GET /api/admin/sla-rules`、`PUT /api/admin/sla-rules`（仅 `SYS_ADMIN`）、`GET /api/admin/sla-events`（后勤按校区隔离）。
   - 数据统计（[AnalyticsController.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/analytics/controller/AnalyticsController.java)）：`GET /api/statistics/overview`、`GET /api/statistics/trends`、`GET /api/statistics/workers`、`GET /api/statistics/materials`、`GET /api/statistics/export`。
   - 审计日志（[OperationLogController.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/audit/controller/OperationLogController.java)）：`GET /api/admin/operation-logs`（仅 `SYS_ADMIN`）。

### 2.3 前端视图域与组件实现

- **独立路由模块**：[m4-quality.ts](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/src/router/modules/m4-quality.ts) 挂接于 [router/index.ts](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/src/router/index.ts)，布局壳为 [M4Layout.vue](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/src/layouts/M4Layout.vue)，提供 `/quality/workbench`、`/notifications`、`/statistics/overview`、`/statistics/workers`、`/statistics/materials`、`/admin/sla-rules`、`/admin/sla-events`、`/admin/operation-logs` 共 8 条路由。
- **M2 嵌入插槽契约组件**：[QualityActionPanel.vue](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/src/views/quality/QualityActionPanel.vue) 接收 `orderId, status, version, repairRound, reporterId, currentUserId, currentUserRoles`，通过 `@state-changed` 通知宿主刷新，内部整合 [InspectionModal.vue](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/src/views/quality/InspectionModal.vue)、[EvaluationModal.vue](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/src/views/quality/EvaluationModal.vue) 与 [ReworkTimeline.vue](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/src/views/quality/ReworkTimeline.vue)。
- **全模块 Mock 隔离与时区格式化**：5 个 API 模块（`evaluation.ts`、`notification.ts`、`sla.ts`、`analytics.ts`、`audit.ts`）通过 `VITE_USE_MOCK === 'true'` 控制开发演示态；[m4Formatters.ts](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/src/utils/m4Formatters.ts) 统一处理 UTC 转 `Asia/Shanghai`、零分母占位及按钮显隐权限判定。

---

## 三、核心技术落地与课程知识点映射

| 课程周次与知识主题 | M4 代码落点 | 具体实现机制说明 |
|---|---|---|
| **Week 10–11：MyBatis 核心配置与映射** | [AnalyticsMapper.xml](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/resources/mapper/analytics/AnalyticsMapper.xml)、[SlaEventMapper.xml](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/resources/mapper/sla/SlaEventMapper.xml)、[OperationLogMapper.xml](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/resources/mapper/audit/OperationLogMapper.xml) | 使用 `<resultMap>` + `<constructor>` 映射不可变 Java Record（`OverviewBaseRawVO`）；用 `<sql>`/`<include>` 复用 `CampusResolveJoin` 与 `OrderScopeConditions` |
| **Week 12：MyBatis 动态 SQL** | `AnalyticsMapper.xml`、`NotificationMapper.xml`、`SlaRuleMapper.xml` | `<where>` + `<if>` 动态拼接多条件筛选；`<choose>/<when>/<otherwise>` 实现按 `DAY/WEEK/MONTH` 趋势分桶与 Fail-Closed 权限兜底；`<foreach>` 渲染授权校区 `IN` 列表与批量已读 |
| **Week 13：Spring IoC/DI 与声明式事务** | [M4ClockAndSchedulingConfig.java](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/main/java/com/dhu/fix/modules/sla/config/M4ClockAndSchedulingConfig.java)、`AcceptanceServiceImpl`、`OperationLogWriter`、`NotificationPersistenceWriter` | 全量构造器注入（含全局 `Clock` Bean 使定时扫描与限流可被 `MutableTestClock` 精确控制）；业务验收使用默认 `REQUIRED` 与 M2 共享事务，审计与提交后通知使用独立 Bean 的 `REQUIRES_NEW` 隔离提交 |
| **Week 14：Spring AOP 动态代理** | `OperationLogAspect`、`OperationLogWriter`、`SensitiveDataMasker` | `@Aspect` + `@Pointcut` + `@Around` 拦截 `@OperationLog` 与 `@PerformanceMonitor`；通过独立 `OperationLogWriter` Bean 规避同类自调用代理失效；`@Order(LOWEST_PRECEDENCE - 10)` 固定包在事务外层 |
| **Week 15：SSM 分层与接口解耦** | 5 个 Controller → Service 接口 → Impl → Mapper + `contracts/`/`spi/` | 严格三层调用规范；跨模块仅依赖 Java 接口与轻量 Record，禁止直接读写他组业务表 |

---

## 四、企业级架构设计与核心创新点

1. **跨模块共享事务与严格锁序**：`AcceptanceServiceImpl` 先由 M2 `lockForBusiness` 加行锁，再写 `repair_acceptance`（`uk_acceptance_order_round` 唯一兜底）并调 `WorkOrderService.transition` 同事务提交；评价与工单完成完全解耦，防止用户不评价阻塞维修人员容量释放。
2. **事务感知 Spring AOP 审计与双层故障隔离**：`OperationLogAspect` 显式置于 `@Transactional` 外层，结合外层事务 `TransactionSynchronization.afterCompletion` 与内层提交异常捕获，杜绝事务回滚却误记 `SUCCESS`；`OperationLogWriter` 独立 `REQUIRES_NEW` 事务加上外层 `persistSafely` 的 `try-catch(Throwable)` 彻底隔离连接池耗尽与提交期异常；摘要采用 `AuditSummaryProvider` / `summarySpel` **白名单优先**（未列名复杂对象仅记类名）+ **正则黑名单兜底**（JWT、Bearer、Cookie、签名 URL、邮箱、手机、身份证）。
3. **统一 `event_key` 幂等去重 + MVCC 迟提交空洞水位线补偿**：实时 `AFTER_COMMIT` 通知与 `OrderFlowNotificationCompensator` 共用 `order:{orderId}:v{version}:{action}` 命中 `(event_key, receiver_id)` 唯一键；补扫采用“30 秒安全提交滞后推进主水位线 + 50 ID 重叠回看窗口”，治愈高并发下低 ID 事务迟提交造成的漏扫空洞。
4. **SLA 规则版本化快照 + 指数退避恢复 + 跨轮连续重派上限**：`sla_rule` 按优先级递增版本号，绝不回溯改写历史工单截止时间；`sla_event` 将“阶段发现登记”与“抢占执行”解耦，瞬时故障转 `RETRY_WAIT` 按 $2^n$ 分钟指数退避（上限 3 次转 `FAILED` 告警），并与业务上“跨 `repair_round` 连续重派最多 2 次、返修后清零”彻底分离。
5. **Fail-Closed 多维统计模型与安全导出**：管理员权限未绑定校区时服务层直接拦截返回空/403，XML 层兜底 `AND 1 = 0` 防止全校数据泄漏；各指标严格按单一粒度子查询聚合避免笛卡尔积计数翻倍；CSV 导出启用 UTF-8 BOM 与 `CsvFormulaSanitizer` 防止 Excel/WPS 公式注入。

---

## 五、本轮变更文件清单（实测统计）

相对基线提交 `70b1d31`，当前工作区共涉及 **143 个 git 状态条目**（另含未纳入 git 跟踪的 5 份 `.log` 实测日志，详见注记），**未修改任何 M3 业务代码、公共 `common/` 代码或测试基线 `schema-h2.sql` / `application-test.yml`**：

| 类别 | 数量 | 主要路径与说明 |
|---|---:|---|
| **修改已有受跟踪文件** | **4** | [backend/pom.xml](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/pom.xml)（新增 AOP 依赖与 Surefire `*Test`/`*IT` 配置）、[frontend/package.json](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/package.json) & `package-lock.json`（引入 `echarts`、`vitest`）、[frontend/src/router/index.ts](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/src/router/index.ts)（导入 `m4Routes`） |
| **新增后端 `src/main` Java** | **86** | 分布于 `modules/{evaluation,notification,sla,analytics,audit}/` |
| **新增后端 Mapper XML** | **7** | 分布于 `backend/src/main/resources/mapper/{evaluation,notification,sla,analytics,audit}/` |
| **新增后端测试 Java** | **14** | 5 个集成测试（`AcceptanceTransactionIT`、`SlaIdempotencyIT`、`NotificationCompensationIT`、`AuditTransactionIT`、`AnalyticsMapperIT`）、3 个单元测试（`OperationLogAspectIsolationTest`、`SensitiveDataMaskerTest`、`CsvFormulaSanitizerTest`）、6 个测试支撑与替身（`stub/`） |
| **新增后端测试资源** | **2** | [schema-m4-h2.sql](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/test/resources/schema-m4-h2.sql)（H2 专属扩展脚本，不改 M3 `schema-h2.sql`）、[application-mysql-m4.yml](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/backend/src/test/resources/application-mysql-m4.yml)（MySQL 8 实测 profile） |
| **新增前端文件** | **22** | 5 个 API 封装、1 个布局 `M4Layout.vue`、1 个路由模块 `m4-quality.ts`、1 个工具 `m4Formatters.ts`、1 个单测 `m4Formatters.spec.ts`、13 个页面与组件（`quality/` 5 个、`notification/` 2 个、`analytics/` 5 个、`audit/` 1 个） |
| **新增数据库迁移脚本** | **1** | [sql/migrations/04_quality.sql](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/sql/migrations/04_quality.sql) |
| **新增文档与实验套件** | **8** | `docs/m4-development-guide.md`、`docs/m4-development-summary.md`（本文件）、`docs/experiments/M4/README.md`、`docs/experiments/M4/mysql8/` 下 4 个脚本、`docs/experiments/M4/sql-snapshots/exp-m4-04-golden-check.txt` |

> 注：MySQL 8.0.44 实测生成的 5 份日志文件已归档在 `docs/experiments/M4/logs/*.log`，因仓库根目录 `.gitignore` 忽略 `*.log` 规则，不会出现在 `git status` 未跟踪列表中；提交期末个人报告材料时可直接从本地目录打包引用。

---

## 六、本轮独立代码审查已发现并解决的问题清单

在独立代码审查阶段，识别并修复了以下 **10 类** 不依赖 M1/M2 的代码与工程隐患：

1. **Maven Surefire 静默跳过所有 `*IT` 集成测试**：`backend/pom.xml` 原未配置 `<includes>`，导致 `mvn test` 仅跑单元测试。已配置同时包含 `**/*Test.java` 与 `**/*IT.java`，使 M3 + M4 全部 45 个用例纳入默认回归。
2. **人员效率表跨人返修归属错误**：`AnalyticsMapper.xml` 原按 `repair_order.worker_id` 统计返修率，返修换人后会归错责任人。已改为按 `(order_id, repair_round)` 关联 `repair_record` 统计，并新增 `AnalyticsMapperIT#shouldAttributeReworkRateToRoundWorkerWhenReassignedAcrossWorkers` 验证。
3. **SLA 版本锁缺失与退避时间门禁缺口**：`SlaRuleMapper.xml` 的 `selectMaxVersionForUpdate` 已补全 `ORDER BY version DESC LIMIT 1 FOR UPDATE`；`SlaEventMapper.xml` 的 `claimForProcessing` 增加 `next_retry_at <= #{now}` 门禁；`SlaEventServiceImpl` 在提醒发送前复核工单状态（已流转则标 `SKIPPED_CONFLICT`）并将 `markTerminal(..., NOTIFIED)` 后移至发送成功之后。
4. **催办 3 级校区解析与限流配额误耗**：`IdentityDirectoryGateway` 增加 `resolveCampusIdByLocationId`，`UrgeServiceImpl` 改为先解析有效接收人（为空抛 `409`）再调用限流扣除；`OrderFlowNotificationCompensator` 增加 `occurredAt` 判空与 `oldWorkerId` 回退。
5. **验收/评价空操作者防绕过与审计 SpEL/参数校验增强**：`AcceptanceServiceImpl` 与 `EvaluationServiceImpl` 入口增加 `actor == null || actor.userId() == null` 401 校验；`OperationLogAspect` 改用 `AopUtils.getMostSpecificMethod` 解析 SpEL 参数名并支持从方法入参回退读取 `Actor`；`OperationLogQueryServiceImpl` 补充时间范围倒置与非法 `outcome` 枚举 `400` 校验。
6. **测试环境双库适配改造**：新增 `application-mysql-m4.yml` 与 `M4ActiveProfilesResolver`，改造 `M4TestSupportConfig` 仅在 H2 时执行 `schema-m4-h2.sql`，实现 5 个 `*IT` 在 H2 与真实 MySQL 8.0.44 间一键切换。
7. **前端时区日期与 ECharts DOM 重建修复**：新增 `getDefaultShanghaiDateRange(30)` 修复看板默认时间在 UTC+8 跨日边界偏移；修复 `v-if`/`v-else` 空态切换导致 ECharts 实例绑定已卸载 DOM 后重绘空白的问题。
8. **前端验收/评价弹窗与工作台状态联动修复**：`InspectionModal` 切回通过时自动清除校验提示并透传 `passed`；`EvaluationModal` 补充 `409` 及 `traceId` 异常捕获；`QualityActionPanel` 切换工单重置 `urgeCooldown`；`QualityWorkbenchView` 同步 `route.query.orderId` 并区分返修/完成状态。
9. **前端通知跳转与管理列表筛选项补全**：`NotificationBell` 带 `orderId` 点击标为已读后直达工单；`SlaRuleConfigView` 捕获确认框取消/接口错误；`SlaEventListView` 补充 `campusId` 筛选与“去调度工单”跳转按钮；`OperationLogView` 补充时间区间筛选。
10. **MySQL 8 脚本工具链编码与路径兼容性修复**：`run_mysql8_experiments.ps1` 改用 UTF-8 文件重定向避免 PowerShell 5.1 管道中文乱码，使用 `Push-Location` 避免带空格路径导致 `mvn.cmd -f` 失败。

---

## 七、双环境自动化测试实测结果

以下结果均为**所有修复完成后的最终回归实测输出**：

### 7.1 后端测试实测结果（H2 与 MySQL 8.0.44）

| 测试类 | 用例数 | H2 (`test`) 结果 | MySQL 8.0.44 (`mysql-m4`) 结果 | 实测日志与覆盖范围 |
|---|---:|---|---|---|
| `AcceptanceTransactionIT` | 4 | **4 passed** (0 fail/skip) | **4 passed** (`15.51 s` / Maven `25.894 s`) | [exp-m4-00-acceptance-transaction.log](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/experiments/M4/logs/exp-m4-00-acceptance-transaction.log)（Stub 驱动共享事务回滚、多轮返修、重复 409、质量分） |
| `SlaIdempotencyIT` | 7 | **7 passed** (0 fail/skip) | **7 passed** (`12.80 s` / Maven `24.057 s`) | [exp-m4-01-02-sla-idempotency-race.log](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/experiments/M4/logs/exp-m4-01-02-sla-idempotency-race.log)（EXP-M4-01/02、规则版本隔离、校区事件过滤、过期提醒跳过） |
| `AuditTransactionIT` | 7 | **7 passed** (0 fail/skip) | **7 passed** (`16.67 s` / Maven `25.772 s`) | [exp-m4-03-audit-order-masking.log](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/experiments/M4/logs/exp-m4-03-audit-order-masking.log)（EXP-M4-03 C1–C6、`SYS_ADMIN` 授权与参数 400 校验） |
| `AnalyticsMapperIT` | 4 | **4 passed** (0 fail/skip) | **4 passed** (`18.75 s` / Maven `32.867 s`) | [exp-m4-04-analytics-golden-failclosed.log](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/experiments/M4/logs/exp-m4-04-analytics-golden-failclosed.log)（EXP-M4-04 黄金 8 单、Fail-Closed、跨人返修归属、安全 CSV） |
| `NotificationCompensationIT` | 4 | **4 passed** (0 fail/skip) | **4 passed** (`20.87 s` / Maven `31.315 s`) | [exp-m4-05-notification-watermark.log](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/experiments/M4/logs/exp-m4-05-notification-watermark.log)（EXP-M4-05 实时+补扫去重、2h 停机、MVCC 空洞、3 级催办与限流） |
| `OperationLogAspectIsolationTest` | 1 | **1 passed** (0 fail/skip) | （纯 Mockito/AspectJ 单测） | C7：`REQUIRES_NEW` 建连失败与提交失败双隔离 |
| `SensitiveDataMaskerTest` | 1 | **1 passed** (0 fail/skip) | （纯单测） | 白名单优先 + 黑名单兜底脱敏校验 |
| `CsvFormulaSanitizerTest` | 1 | **1 passed** (0 fail/skip) | （纯单测） | `= + - @ \t \r` 公式注入与双引号转义 |
| **M3 既有测试套件（5 个类）** | **16** | **16 passed** (0 fail/skip) | — | 确认 M4 改造零破坏 M3（`ConcurrentStockTest` 1、`InventoryTransactionTest` 2、`InventoryServiceImplTest` 4、`MaterialRequestServiceImplTest` 5、`MaintenanceServiceImplTest` 4） |
| **后端汇总（H2 全量 `mvn -o test`）** | **45** | **45 passed, 0 fail, 0 skip** (`01:33 min`) | **M4 全部 26 个 `*IT` 均在真实 MySQL 8.0.44 通过** | **注**：跨模块业务交互（工单锁/状态流转/重派/限流/身份目录）目前由 `src/test/.../stub` 替身模拟 |

### 7.2 前端验证实测结果

| 检查命令 | 实测结果 | 覆盖内容 |
|---|---|---|
| `npm --prefix frontend run typecheck` | **通过（0 TS 错误）** | 含 M3 + M4 全部 `.ts`/`.vue` 类型检查 |
| `npm --prefix frontend run test` | **4 passed（1 test file）** | [m4Formatters.spec.ts](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/src/utils/__tests__/m4Formatters.spec.ts)（UTC 转上海时间、跨日边界、零分母、权限判定、`traceId` 提取） |
| `npm --prefix frontend run build` | **构建成功（`25.24 s`）** | Vite 生产打包输出 `dist/`（含 `echarts` 看板与 M4 全量路由懒加载分包） |

---

## 八、五项独立技术实验（EXP-M4-01 ~ EXP-M4-05）成果汇总

### 8.1 实验核心结论摘要

| 实验编号 | 实测环境 | 核心验证数据与结论 |
|---|---|---|
| **EXP-M4-01** | MySQL 8.0.44 + `MutableTestClock` + `InMemoryWorkOrderStub` | 固定时钟 `T0` 连续 3 次 `scan()` 新增重复事件与通知均为 `0`；`Order-108` 严格按 `RETRY_WAIT(1, T0+2m) -> RETRY_WAIT(2, T0+6m) -> REASSIGNED` 恢复；`Order-109` 第 3 次失败后转 `FAILED` 并生成 `1` 条管理员 `SLA_ALERT` |
| **EXP-M4-02** | MySQL 8.0.44 + `CountDownLatch` 并发 + Stub | 20 轮并发接单与重派竞态中“已接单工单被重派覆盖”次数 = `0`（已接单时 `sla_event = SKIPPED_CONFLICT`）；`Order-202` 跨 `repair_round(1->2->3)` 触发 `ESCALATED`；`Order-203` 返修（`passed=0`）后第 4 轮成功复位重派（`REASSIGNED`） |
| **EXP-M4-03** | MySQL 8.0.44 + Spring AOP + `OperationLogAspectIsolationTest` | C1/C3 正常记录 `SUCCESS`；C2 业务回滚、C6 外层回滚（`OUTER_TX_ROLLED_BACK`）及提交期异常（`TransactionSystemException`）均准确记录 `ROLLED_BACK`；C4/C7 彻底隔离审计库与事务池故障；C5 未列名对象不输出隐私字段，PII 与凭证均脱敏 |
| **EXP-M4-04** | MySQL 8.0.44 (`dhu_fix_m4_exp`) 直接 SQL + `AnalyticsMapperIT` | 8 单黄金数据直接 SQL 核对与 Java API 输出和手算基准 **偏差 = 0**；校区 A 子集（含 3 级房间 `101->11->1`）与校区 C 零分母边界完全吻合；`LOGISTICS_ADMIN` 空校区集合返回 `0 / null`、越界 `campusId=2` 拦截 `403` |
| **EXP-M4-05** | MySQL 8.0.44 + `MutableTestClock` + `InMemoryWorkOrderStub` | 回滚事务 `0` 通知；实时 `AFTER_COMMIT` + 补扫严格仅 `1` 条；停机 2h 模拟 10 条 `order_flow` 补齐 `10/10` 且连续再扫 2 次重复 `0`；`flow_id=1002` 先提交、`1001` 迟提交经推进 `35s` 后全量补齐各 `1` 条，水位线稳步推进至 `1002` |

### 8.2 EXP-M4-04 黄金数据实测对照（直接摘自 [exp-m4-04-golden-check.txt](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/experiments/M4/sql-snapshots/exp-m4-04-golden-check.txt)）

| 指标名称 | 手工基准值 | MySQL 8.0.44 直接 SQL 实测 | `AnalyticsMapperIT` API 实测 | 偏差 |
|---|---:|---:|---:|---:|
| 报修总量 | `8` | `8` | `8` | `0` |
| 完成率 | `66.67%` (`4/6`) | `66.67` | `66.67` | `0` |
| 故障类型分布 | 水电 `4(50%)` / 空调 `3(37.5%)` / 网络 `1(12.5%)` | `4(50.00) / 3(37.50) / 1(12.50)` | `4(50.00) / 3(37.50) / 1(12.50)` | `0` |
| 自动派单成功率 | `83.33%` (`5/6`) | `83.33` | `83.33` | `0` |
| 平均接单耗时 | `34.17 分钟` | `34.17` | `34.17` | `0` |
| 平均维修耗时 | `152.00 分钟` | `152.00` | `152.00` | `0` |
| SLA 达标率 | `81.82%` (`9/11`) | `81.82` | `81.82` | `0` |
| 返修率 | `25.00%` (`1/4`) | `25.00` | `25.00` | `0` |
| 满意度（样本量） | `4.00 星 (n=3)` | `4.00 (n=3)` | `4.00 (n=3)` | `0` |
| 材料净成本 | `175.00 元` | `175.0000`（与 `stock_record` `175.0000` 一致） | `175.00` | `0` |
| 校区 A 子集（含 3 级房间归集） | 总量 `6` / 完成 `75.00%` | 总量 `6` / 完成 `75.00` | 总量 `6` / 完成 `75.00%` / 返修 `33.33%` / 成本 `175.00` | `0` |

### 8.3 MySQL 8 实验环境一键复现脚本

- 脚本路径：[docs/experiments/M4/mysql8/run_mysql8_experiments.ps1](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/experiments/M4/mysql8/run_mysql8_experiments.ps1)
- 上节数据和旧快照来自历史实验。新版脚本固定使用 `127.0.0.1:3306/dhu_fix_m4_test`，凭证通过 `M4_MYSQL_USERNAME` 和 `M4_MYSQL_PASSWORD` 提供。配置和五项入口见 [M4 实验手册](experiments/M4/README.md)。
  ```powershell
  .\docs\experiments\M4\mysql8\run_mysql8_experiments.ps1
  ```
- 注：前端真实运行截图（`docs/experiments/M4/screenshots/`）需待 M1 登录壳与 M2 工单宿主页接入、关闭 `VITE_USE_MOCK` 全链路联调时采集归档，本阶段未伪造截图。

---

## 九、剩余风险、外部依赖与未闭环项

### 9.1 外部依赖阻塞清单（必须等待 M1 / M2 / 全组确认）

1. **G1 跨模块补充契约尚未书面冻结**：[DHU-Fix-M4-跨模块接口补充契约.md](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/DHU-Fix-M4-跨模块接口补充契约.md) 中的 `M1-A/B/C/D`、`M2-A/B/C/D`、`M3-A` 需四方拍板（特别是历史 SLA 快照采用方案 A `order_flow.phase_deadline` 还是方案 B `sla_rule` 版本关联、主键 `AUTO_INCREMENT` vs Snowflake ID、以及全局 `Actor`/`OrderSnapshot` 包路径确认）。
2. **M1 真实能力尚未接入**：
   - `CurrentActorProvider`（JWT 鉴权上下文）与真实全局异常处理/MDC `traceId` 过滤器；
   - `IdentityDirectoryGateway` 适配器（对接 `WorkerDirectoryService`、`AdminScopeService` 与真实校区树）；
   - `UrgeRateLimitGateway` 适配器（对接 Redis `@RateLimit` 并验证 `429`/`503`）；
   - 前端全局 Axios 实例（[http.ts](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/src/api/http.ts) 目前为临时封装）、动态路由鉴权及顶栏 `NotificationBell.vue` 挂载。
3. **M2 真实工单与调度能力尚未接入**：
   - `WorkOrderLifecycleGateway` 适配器（对接真实 `lockForBusiness`、`requireVisible`）与 `WorkOrderService.transition` 真实事务联调；
   - `SlaOrderQueryGateway`、`SlaDispatchGateway`（含 `commandId` 幂等重放与行锁重派上限）与 `OrderFlowQueryGateway`（`order_flow` 单调游标）适配器；
   - M2 工单详情页嵌入 `QualityActionPanel.vue`，并替换 M4 消息/SLA 页面中临时跳转路径 `/quality/workbench` 为 M2 真实工单详情/调度路由。
4. **全组库表合入与全员审计挂载**：`04_quality.sql` 尚未并入总 `schema.sql`；M1/M2/M3 关键写方法尚待各自标注 `@OperationLog`。

### 9.2 技术风险与缓解建议

| 风险项 | 风险描述 | 建议缓解措施 |
|---|---|---|
| **JS BIGINT 精度风险** | 若 G1 最终采用 19 位 Snowflake ID 而非自增主键，JavaScript `number` 会在 `> 2^53 - 1` 时精度丢失 | G1 拍板主键策略；若用 Snowflake，前端 DTO 与路由参数统一按 `string` 传输（契约 M2-D 已预警） |
| **`campus_location` 层级超过 3 级** | `AnalyticsMapper.xml` 与 `SlaEventMapper.xml` 当前 `CampusResolveJoin` 按最多 3 级（房间→楼栋→校区）自关联推导根校区 | 建议 G1 确认 `campus_location` 冗余根 `campus_id` 字段，或限定最大 3 级结构 |
| **极长事务延迟提交超过 30 秒** | `OrderFlowNotificationCompensator` 主水位线滞后窗口为 30 秒、回看 50 条；若并发出现持续 >30s 且间隔 >50 个 ID 的长事务，单次局部窗口可能跳过 | 已在契约 M2-B 建议：约定保留期内定期全量复核，或全组在业务事务内增设持久未投递表 |
| **前端角色菜单显隐尚未联动全局权限 Store** | [M4Layout.vue](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/frontend/src/layouts/M4Layout.vue) 目前直接渲染全部 8 个菜单项（后端接口已按角色严格返回 `403`） | 接入 M1 用户 Store 后，在导航渲染与路由守卫中按 `route.meta.roles` 与 `isSysAdmin`/`isAdmin` 过滤菜单 |
| **实验 `.log` 受 `.gitignore` 忽略** | 本地 `docs/experiments/M4/logs/*.log` 不会自动随 `git commit` 推送 | 提交期末报告前单独保存或将该目录从 `*.log` 忽略规则中按需例外放行（由组长统一决定） |

---

## 十、M1 / M2 / M3 跨模块联调计划（G1 → G4）

| 联调阶段 | 前置准入条件 | 联调操作与代码对接清单 | 阶段验收标准 |
|---|---|---|---|
| **Stage 1：G1 契约冻结** | 四人评审会 | 1. 确认补充契约 11 项问题及返回枚举；<br>2. 拍板历史 SLA 方案 A/B、`campus_location` 根校区方式与主键策略；<br>3. 将 `04_quality.sql` 合入全组总建表脚本 | 形成冻结版接口/DDL 基线；`AnalyticsMapper.xml` 表字段 100% 对齐 |
| **Stage 2：G2 P0 验收与审计联调（M1 + M2 + M4）** | M1 JWT/`CurrentActorProvider`、M2 工单状态机与行锁就位 | 1. 编写 `WorkOrderLifecycleGateway` 的 M2 适配器与 `IdentityDirectoryGateway` 的 `workerId->userId` 映射；<br>2. 联调 `AcceptanceServiceImpl` 与 M2 `WorkOrderService.transition` 共享事务（含 `ACCEPT_RESULT` 释放容量、`REQUEST_REWORK` 回退）；<br>3. M1/M2/M3 在关键写接口挂载 `@OperationLog`；<br>4. M2 详情页嵌入 `QualityActionPanel.vue` | E08 / E09 / E15 在真实 MySQL 8 跑通：M2 流转失败时 `repair_acceptance` 同步回滚且 `operation_log` 必记 `ROLLED_BACK` |
| **Stage 3：G3 P1 自动化运维与 M3 成本核对** | M1 Redis `@RateLimit`、校区范围；M2 调度/`order_flow` 查询；M3 真实表就位 | 1. 接入 `UrgeRateLimitGateway`（验证 30m 限流 `429` 与 Redis 故障 `503`）；<br>2. 接入 `SlaOrderQueryGateway`、`SlaDispatchGateway`（验证 `commandId` 幂等重放与真实行锁接单竞态）；<br>3. 接入 `OrderFlowQueryGateway` 验证补扫；<br>4. 将 `NotificationBell.vue` 挂入 M1 顶栏，替换 `http.ts` 与前端工单跳转路由；<br>5. 用生产库工单逐单核对 `AnalyticsMapper` 净材料成本与 M3 `InventoryQueryService.cost()` | E10 / E11 / E16 在真实全模块环境下通过；真实接单与自动重派竞态无覆盖；统计净成本与 M3 偏差 = `0` |
| **Stage 4：G4 全链路彩排与答辩归档** | 全模块合并至 `develop` | 1. 在关闭 `VITE_USE_MOCK` 与 `DEV_ACTOR_ENABLED` 的 Docker Compose / MySQL 8 + Redis 环境全流程走通：报修 → 派单 → 维修领料 → 验收返修 → 评价 → SLA 超时 → 看板与审计；<br>2. 补充 `docs/experiments/M4/screenshots/` 真实界面截图 | 全链路无阻断 Bug；完整实验日志、SQL 快照与截图归档齐备，支撑个人期末报告与 5 分钟答辩 |
