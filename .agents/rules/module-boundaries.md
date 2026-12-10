---
trigger: model_decision
description: 定义 DHU-Fix 四人模块（M1–M4）代码与数据表所有权、强制边界红线、跨模块锁顺序及交叉评审规范。
---

# DHU-Fix 模块所有权与边界规范

> 依据：[DHU-Fix-系统设计与四人开发分工.md](../../DHU-Fix-系统设计与四人开发分工.md) 第 4–10 节及仓库实际工程结构。

## 1. 四人模块职责与目录归属

| 成员 | 模块定位 | 后端包与 Mapper XML | 数据库表与迁移 | 前端目录与路由 |
|---|---|---|---|---|
| **M1** | 系统架构与安全服务（账号认证、Spring Security、JWT、RBAC、Redis 缓存/限流、MinIO 文件存储、公共配置/异常/响应） | `common/`、`config/`、`security/`、`health/`、`modules/system/`、`modules/files/`；`mapper/system/`、`mapper/files/` | `sys_user`、`sys_role`、`sys_user_role`、`campus_location`、`fault_category`、`worker_profile`、`worker_skill`、`worker_area`、`file_metadata`（`01_*.sql`） | `api/auth.ts`、`api/system.ts`、`api/files.ts`、`api/http.ts`、`stores/auth.ts`、`layouts/M1Layout.vue`、`router/authGuard.ts`、`views/auth/`、`views/system/`、`views/files/` |
| **M2** | 报修与智能调度（报修工单、工单主表、统一状态机、加权/轮询/最小负载派单、抢单与并发控制） | `modules/workorder/`、`modules/dispatch/`（当前仓库 `modules/workorder/` 仅含契约/规划目录，业务实现尚未合入）；`mapper/workorder/`、`mapper/dispatch/` | `repair_order`、`order_attachment`、`order_flow`、`dispatch_record`、`dispatch_config`（`02_*.sql` 尚待 M2 交付） | `api/orders.ts`、`api/dispatch.ts`、`views/workorder/`、`views/dispatch/`（待 M2 交付） |
| **M3** | 维修与库存（维修过程记录、物料目录、领用审批、出库/退库原子事务、库存流水与成本追踪） | `modules/maintenance/`、`modules/inventory/`；`mapper/maintenance/`、`mapper/inventory/` | `repair_record`、`material_category`、`material`、`material_request`、`material_request_detail`、`stock_record`（`03_inventory.sql`、`03b_maintenance.sql`） | `api/maintenance.ts`、`api/inventory.ts`、`layouts/M3Layout.vue`、`router/inventory.routes.ts`、`views/maintenance/`、`views/inventory/` |
| **M4** | 服务质量及运维（验收评价、返修申请、站内消息与催办、SLA 超时监控、AOP 审计日志、多维统计分析与实验） | `modules/evaluation/`、`modules/notification/`、`modules/sla/`、`modules/analytics/`、`modules/audit/`；`mapper/{evaluation,notification,sla,analytics,audit}/` | `repair_acceptance`、`repair_evaluation`、`notification`、`sla_rule`、`sla_event`、`operation_log`（`04_quality.sql`） | `api/{evaluation,notification,sla,analytics,audit}.ts`、`layouts/M4Layout.vue`、`router/modules/m4-quality.ts`、`utils/m4Formatters.ts`、`views/{quality,notification,analytics,audit}/` |

---

## 2. 强制边界红线

1. **默认只修改 M4 归属资产**：默认仅允许创建或修改 M4 负责的业务代码、SPI 端口、Mapper XML、测试（含 `src/test/.../stub/`）、实验脚本及文档。
2. **工单状态必须经由 M2 统一 Service**：M4 发起验收通过（`ACCEPT_RESULT`）、返修（`REQUEST_REWORK`）与接单超时重派（`reassignExpired`）时，必须调用 M2 对外契约（`WorkOrderService` / `DispatchService` 或 M4 对应 `spi/` 适配器），严禁直接 `INSERT/UPDATE/DELETE` M2 或 M3 的表（`repair_order`、`order_flow`、`worker_profile`、`repair_record`、`material*`、`stock_record`）。
3. **禁止侵入 M2 状态机与 M3 库存逻辑**：不直接修改 M2 状态机规则与派单权重实现，不修改 M3 物料扣减、退库或成本计算逻辑。
4. **只读聚合查询约束**：`AnalyticsMapper` 对 M2、M3 表仅允许执行符合接口契约的只读关联与聚合查询，严禁使用 `FOR UPDATE` 行锁或任何写操作；跨模块单据查询优先复用 `InventoryQueryService.cost` / `MaintenanceQueryService.listRecords`。
5. **公共设施遵循 M1 统筹**：公共依赖（`backend/pom.xml`、`frontend/package.json`）、公共路由入口（`frontend/src/router/index.ts`）、统一响应/异常（`common/`）、Axios 实例（`api/http.ts`）与安全过滤器链由 M1 统筹，M4 不得私自改动安全链路或公共异常语义。
6. **禁止私改他组契约与数据结构**：不私自修改其他成员的数据表字段、DTO/VO 结构、Java 接口签名或补充契约（[DHU-Fix-M4-跨模块接口补充契约.md](../../DHU-Fix-M4-跨模块接口补充契约.md)）；缺口需通过书面评审确认。
7. **数据库迁移追加式变更**：SQL 迁移采用追加式变更，不擅自删除或改写已合并的数据库结构；M4 专属 H2 扩展脚本（`schema-m4-h2.sql`）与 M3 测试基线（`schema-h2.sql`）保持分离，不互相篡改。
8. **跨模块修改前置审批**：若因联调或公共集成确实需要修改 M1/M2/M3 文件或公共配置，**必须先停止编码**，向用户输出依赖原因、影响文件范围及建议方案，获得明确授权后再实施。

---

## 3. 跨模块关键不变量与交叉评审

- **实体标识不混用**：`worker_id` 恒指 `worker_profile.id`；`reporter_id`、`receiver_id`、`actor_user_id` 恒指 `sys_user.id`。
- **统一数据库锁顺序**：涉及跨模块共享事务时严格遵守 `repair_order → worker_profile(按 ID 升序) → repair_record/material_request → material(按 ID 升序)`，跨模块只读查询严禁反向加锁。
- **时间规范**：后端通过可注入 `Clock` 生成 UTC 时间，数据库 `DATETIME(3)` 统一存储 UTC，前端统一转换为 `Asia/Shanghai` 展示。
- **审计与流转分离**：`operation_log`（M4）仅作方法级审计与耗时记录，不替代 `order_flow`（M2）的状态流转事实；业务事务回滚时，审计绝不能记录为 `SUCCESS`。
- **交叉评审关系**：**M3 评审 M4**（统计口径、物料成本引用、事务回滚与锁顺序）；**M4 评审 M1**（`@OperationLog` 接入、`@RateLimit`、敏感数据脱敏）。
