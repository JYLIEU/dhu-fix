# DHU‑Fix｜东华校园智能报修与工单协同管理系统
> Java 期末大作业｜四人小组项目

## 项目简介
针对高校校园设施故障报修，实现完整报修业务闭环：用户报修、审核、**加权自动派单/抢单**、维修执行、物料库存管理、验收评价、SLA超时监控、操作审计与数据看板。

> 本项目为课程作业，非东华大学线上真实系统。

## 技术栈
**后端**
Java17, SpringBoot3.x, Spring Security+JWT, MyBatis‑Plus + Mapper XML, Spring AOP, Spring Task
MySQL8, Redis, Redisson, 本地私有文件存储（Java NIO）

**前端**
Vue3 + TypeScript + Vite + Element Plus + Pinia + Axios + ECharts

## 四人分工（初始规划，以实际为准，各占25%）
- **M1：系统架构与安全服务**：脚手架、认证授权、JWT、字典、本地私有文件存储、Redis缓存限流
- **M2：报修工单与智能调度**：工单状态机、加权派单策略、抢单、Redisson并发锁
- **M3：维修执行与物料库存**：维修记录、物料领用出库退库、库存事务与流水
- **M4：验收评价与自动化运维**：验收返修、AOP审计、SLA超时任务、站内通知、统计看板

> 详细设计文档见 [系统设计与四人开发分工](./DHU-Fix-系统设计与四人开发分工.md)

## 目录说明

开发、部署配置、健康检查及OpenAPI访问方式见[运行说明](docs/development-and-deployment.md)。

## 成员一（M1）：系统架构与安全服务

> 完整交付记录见 [M1 交付记录](docs/m1-delivery-record.md)。

**职责**：全局脚手架与通用能力，为其余三个模块提供认证、字典、文件与性能基座。

**后端实现**（`backend/.../security/`、`modules/system/`、`modules/files/`）
- 认证授权：JWT 签发/校验、刷新与可配置 TTL；登录/注册双维度限流；`CurrentActorProvider` 统一身份入口，开发身份 `DevActorProvider` 受显式开关保护
- RBAC 与目录：角色/校区字典、校区权限 Fail-Closed 隔离；`sys_user`/`sys_role`/字典缓存由本地缓存 + MySQL 双写保证一致性
- 本地私有文件存储：Java NIO 磁盘适配器，图片校验、缩略图、未绑定清理与事务性绑定，受 `files.enabled` 显式开关控制
- 基础设施：全局异常处理、统一响应封装、OpenAPI 文档默认关闭按需开启

**测试**：`AuthIntegrationTest`、`JwtTokenServiceTest`、`ImageValidationServiceTest`、`FileBindingTest` 等约 **293 项**测试方法，覆盖 JWT 全链路、登录限流、文件绑定事务与字典并发。

**前端**：`frontend/src/views/auth/`、`views/files/`、`views/system/`，含登录注册、账号安全、文件上传与目录管理。

## 成员二（M2）：报修工单与智能调度

**职责**：报修工单全生命周期与调度并发安全。

**后端实现**（`backend/.../modules/workorder/`、`modules/dispatch/`）
- 工单状态机：**15 种流转动作收敛为一张映射表**，非法流转直接拒绝，任何入口都无法绕过状态约束
- 调度策略：加权/最小负载/轮询三策略经 `dispatch_config` 版本化动态切换；加权公式综合距离（500米衰减50分、未知距离中性50分不奖不罚）、负载（接单量/容量归一化）与分类匹配，同分按上次派单时间打散避免饿死
- 并发控制：派单前 `SELECT FOR UPDATE` 行锁 + `version` 乐观锁兜底，版本不匹配命中 0 行天然幂等，杜绝同一张单派给两人
- 死锁治理：Redis 锁包在事务外（提交完才释放），专门捕获 MySQL 1213 死锁重试 3 次，失败按 503 Fail-Closed 拒绝；单实例部署锁默认关闭，由 MySQL 行锁+乐观锁保证安全
- 跨模块契约：`dispatch_command` 以 commandId+expectedVersion 幂等防重，`worker_profile` 维护容量与技能，供 M2/M3/M4 只读调用

**测试**：`WorkOrderStateMachineTest`、`DispatchStrategyTest`、`ClaimHallIT`、`DispatchMysqlDeadlockIT`、`ConcurrentAssignmentIT` 等约 **79 项**测试方法，覆盖状态机全路径、并发派单与真实 MySQL 死锁重试。

**前端**：`frontend/src/views/workorder/`、`views/dispatch/`，含报修创建/编辑、工单列表/详情/审核、调度看板与抢单大厅。

## 成员三（M3）：维修执行与物料库存

> 完整交付记录见 [M3 任务完成情况说明](docs/M3-任务完成情况说明.md)。

**职责**：维修工作台与维修记录全生命周期、物料目录与库存事务、领用/审批/出库/退库，以及供 M2/M4 调用的只读查询契约。

**后端实现**（`backend/.../modules/maintenance/`、`modules/inventory/`）
- 维修执行：接单 / 拒单 / 过程登记 / 完成提交；维修记录关联工单与轮次，**完成前强制校验未结算领用**（M3-02）
- 物料库存：分类、物料、规格、单价、安全库存；入库、领用单（多明细合并去重）、审批、**确认出库（条件扣减 + 行锁 + 任一不足整体回滚）**、退库（独立幂等键、不超过可退数量、按历史出库单价记账）
- 库存流水：`stock_record` 用 `(request_detail_key, movement_type, operation_key)` 唯一约束防重复；出库记负、入库/退库记正，余额实时落账
- 对外契约：`InventoryQueryService.cost`（净成本 = Σ(领用−退库)×出库单价，未出库为零、不含人工）、`MaintenanceQueryService.listRecords` / `isSettled`
- 跨模块协作：状态转换走 M2 `WorkOrderService.transition`，附件走 M2 `WorkOrderAttachmentService`，登录态走 M1 `CurrentActorProvider`，13 个关键业务方法接入 M4 `@OperationLog` 审计

**测试**：`InventoryTransactionTest`、`ConcurrentStockTest`、`MaterialReturnIT`、`MaintenancePermissionIT`，覆盖事务回滚、并发无负库存、退库幂等与历史单价、权限守卫与未结算拦截。后端 `mvn verify` 全量 **514 测试 / 0 失败 / 0 错误**（17 个 MySQL 门禁测试因本地无凭据跳过，H2 等价覆盖）。

**前端**：`frontend/src/views/maintenance/`、`views/inventory/`，含维修任务、维修过程、物料目录、领用单审批出库、入库退库、库存流水与安全库存预警。

## 成员四（M4）：验收评价与自动化运维

**职责**：质量闭环与系统可观测性，验收评价、SLA 时限、操作审计、站内通知与统计看板。

**后端实现**（`backend/.../modules/evaluation/`、`modules/sla/`、`modules/audit/`、`modules/notification/`、`modules/analytics/`）
- 验收评价：验收/返修多轮流转与评价快照，返修次数与权限守卫按角色隔离
- SLA 时限：规则版本快照，派单时冻结口径、规则变更不影响历史工单；超时事件重试幂等（`order_phase_sla` 唯一约束 + 重试退避），实时统计与看板联动
- 操作审计：`@OperationLog` 注解 + AOP 切面自动落库，敏感字段经 `SensitiveDataMasker` 脱敏，事务隔离保证主流程失败不污染日志
- 站内通知：流转事件实时投递，补偿任务按通知键+接收人去重重投，保证最终一致
- 统计看板：工单趋势、故障分类、维修效率与物料成本多维度聚合，支持校区筛选下钻

**测试**：`SlaIdempotencyIT`、`SlaEventServiceRetryTest`、`AuditTransactionIT`、`SensitiveDataMaskerTest`、`NotificationCompensationIT`、`AnalyticsMapperIT` 等约 **103 项**测试方法，覆盖 SLA 幂等与重试、审计事务隔离、脱敏规则与通知补偿。

**前端**：`frontend/src/views/quality/`、`views/analytics/`、`views/audit/`、`views/notification/`，含验收返修工作台、SLA 规则配置与超时事件、操作日志与接口性能看板、消息中心。
