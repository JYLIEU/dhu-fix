# DHU‑Fix｜东华校园智能报修与工单协同管理系统
> Java 期末大作业｜四人小组项目｜版本 v1.0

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

开发、部署配置、健康检查及OpenAPI访问方式见[运行说明](docs/development-and-deployment.md)。当前实现与测试边界见[M1交付记录](docs/m1-delivery-record.md)。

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
