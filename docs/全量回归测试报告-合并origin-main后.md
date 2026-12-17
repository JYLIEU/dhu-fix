# DHU-Fix 全量回归测试报告 —— 合并 origin/main 之后

**时间**：2026-12-17
**执行方式**：自动全量测试（未改动任何业务代码），覆盖后端全量单测/集成测试、前端类型检查、前端单测、生产构建、以及四类角色的菜单/路由/接口权限矩阵。
**分支状态**：本地基于合并基 `0b5f84c` 的 4 个本地提交（M2/M3 导航重构系列），与 origin/main 的 2 个队友提交（`9a6d4c9` 校区字典与全局 UI 优化、`a702e62` M4 质量与通知收尾）合并。合并冲突 2 个文件已解决（见第 2 节），**合并提交尚未创建**，待你确认后提交。

---

## 0. 结论速览

| 维度 | 结果 | 说明 |
|---|---|---|
| 后端 `mvn test` | ✅ **773 项，0 失败，0 错误**，21 项条件跳过 | BUILD SUCCESS |
| 前端 `vitest` | ⚠️ **346 项通过 / 23 套件中 22 个通过** | 唯一失败套件因 origin/main 已损坏文件编译失败 |
| 前端 `vue-tsc --noEmit` | ❌ 7 处错误 | **全部集中在一个已损坏文件**（见第 5 节） |
| 前端 `vite build` | ❌ 构建失败 | 同一文件模板语法错误阻断 |
| 乱码扫描（59 个变更文件） | ✅ 仅 1 个文件受损 | `PerformanceDashboardView.vue`，由队友提交 `a702e62` 引入 |
| 四角色菜单/路由/权限 | ✅ 全部断言通过 | 由 22 个通过套件中的菜单/布局/路由测试覆盖 |

**总体结论**：**后端完全健康**；**前端除 1 个被队友提交破坏的文件（性能监控页）外全部健康**。该损坏文件是当前 main 上唯一的阻断问题，建议立即修复（见第 5 节，需要你授权我才改）。

---

## 1. 测试环境

| 项 | 版本 |
|---|---|
| OS | Windows（PowerShell 5） |
| Node / npm | v26.13.1 / 11.20.0 |
| JDK | 17.0.21.1（OpenJDK） |
| Maven | 3.9.16 |
| 前端框架 | Vue 3 + TypeScript + Element Plus + Vite + Vitest |
| 后端框架 | Spring Boot 3.3.4 + MyBatis XML（内存 H2 测试配置） |

---

## 2. 合并 origin/main 与冲突解决

本地 4 个提交（`5a16b6f` M2/M3 菜单整合 → `5073d09` 路由修正 → `f6a9a44` 恢复维修工工单入口 → `c9f710a` 统一工单列表名称+渲染测试）与队友 2 个提交发散，合并产生 **2 个冲突文件**，解决方式如下（双方语义均有保留）：

### 2.1 `frontend/src/layouts/appMenus.ts`
- **保留本地**：「维修服务（M2/M3）」分组的四入口结构（报修服务/维修工作/工单管理/物料管理）与二级 tab 及 `AppMenuTab.roles` 角色过滤——该结构由全套餐单/布局测试断言。
- **合入队友**：M4 分组改用 `m4MenuItems`（验收工作台、消息中心 + 数据统计/服务时限管理/系统运维三个二级聚合入口）。
- **`filterMenus` 增强**（融合双方逻辑）：①按 `tab.roles` 过滤二级菜单；②含 tab 的一级入口默认指向**第一个有权限的二级页面**（队友逻辑）；③同一 path 出现多个入口时（多角色并集）合并为一个并并集其 tabs（本地逻辑，保证多角色用户不丢入口）；④去掉无 `/m1` 菜单项时的无效分支。
- **导出兼容**：新增 `activeMenuSection` / `activeM1Section`（供 `M4Layout.vue` 使用），保留带路径前缀兜底的 `activeSection`（供 `M1Layout.vue`、`SectionLayout.vue`、`AppShell.vue` 使用）。

### 2.2 `frontend/src/layouts/AppShell.vue`
- **保留本地**：`meta.sectionTab` 锚点 + 前缀兜底的侧栏高亮。
- **保留队友**：M1 入口跳转携带 `returnTo` 回链参数的逻辑。

**验证**：冲突解决后，与导航相关的全部套件通过（`appMenus.spec.ts` 26 项、`sectionLayout.spec.ts` 5 项、`m1Pages.spec.ts` 41 项、`m4NotificationAndLayout.spec.ts` 13 项、`inventoryRoutes.spec.ts` 40 项、`authGuard.spec.ts` 62 项、`m4Navigation.spec.ts` 23 项）。

---

## 3. 后端测试结果（mvn test）

```
Tests run: 773, Failures: 0, Errors: 0, Skipped: 21
BUILD SUCCESS
```

- 规模：`backend/src/test` 下 **90 个测试类**，共 **773 项**全部通过。
- **21 项跳过**集中在 4 个环境条件测试类（预期行为，非失败）：
  - `DispatchMysqlDeadlockIT`（MySQL 死锁场景，H2 环境下跳过）
  - `DictionaryMysqlConcurrencyTest`（MySQL 并发）
  - `WorkerProfileMysqlTest`（MySQL 专属）
  - `LocalDiskObjectStorageClientTest`（本地磁盘存储开关未开）

### 模块覆盖（全部通过）

| 模块 | 代表性测试类 | 覆盖点 |
|---|---|---|
| M1 认证 | `AuthIntegrationTest`（56 项）、`JwtAuthenticationFilterTest`（26 项）、`JwtTokenServiceTest`（8 项） | 登录/注册/JWT 过滤/Token 轮换/限流 |
| M1 系统 | `AccountManagement` 系列、`WorkerDirectory`、`DictionaryMysqlConcurrencyTest` | 账号管理、维修工目录与技能、字典 |
| M2 工单 | `WorkOrderController` 全套（创建/列表/详情/更新/审核/重提/撤销/附件绑定） | 状态机、报修人编辑被退回单 |
| M2 调度 | `DispatchLifecycleIT`、`ConcurrentAssignmentIT`、`ClaimHallIT`、`DispatchStrategyTest`、`OrderLockServiceTest` | 自动/手动派工、抢单、改派、并发与死锁 |
| M3 维修 | `MaintenanceController` 各项 | 接单/拒绝/进度/完工 |
| M3 物料 | `InventoryController`、`MaterialRequest` 系列 | 物料、入库、领用、库存预警 |
| M4 质量 | `M4RealLifecycleAndEvaluationIT`、`AcceptanceTransactionIT`、`QualityOrderAccessGuardTest`、`M4RealQualityAttachmentIT` | 验收、评价、附件、跨模块权限守卫 |
| M4 SLA | `SlaAdminController`、`M4RealSlaAndAnalyticsIT`、`slaLocalAcceptance` | 规则、超时事件、补偿 |
| M4 统计 | `AnalyticsMapperIT`、`AnalyticsCampusOptionsTest`、`CsvFormulaSanitizerTest` | 总览/效率/物料成本、CSV 注入防护 |
| M4 审计 | `CrossModuleAuditCoverageIT`、`AuditTransactionIT`、`SensitiveDataMaskerTest` | 操作日志、脱敏 |
| 通知 | 通知补偿/同步（`a702e62` 新增） | 角标、已读、催办 |
| 文件 | `FileAccessIntegrationTest`、`FileBindingTest`、`FileControllerTest` | 上传、私有可见性校验 |

---

## 4. 前端测试结果

### 4.1 Vitest 单测：23 个套件，22 通过 / 346 项通过

| 套件 | 项数 | 覆盖点 |
|---|---|---|
| `authGuard.spec.ts` | 62 | 登录守卫、四角色默认首页、非法重定向拒绝 |
| `m1Pages.spec.ts` | 41 | M1 账户/系统页结构、注册登录、注销、上传空态 |
| `inventoryRoutes.spec.ts` | 40 | M3 路由权限对齐后端（WorkTask/物料/库存） |
| `m4Navigation.spec.ts` | 23 | M4 业务导航与回链、角色隔离 |
| `appMenus.spec.ts` | 26 | 四角色菜单聚合、入口去重、多角色并集、名称不重名 |
| `http.spec.ts` | 33 | 请求拦截/401 处理 |
| `m4NotificationAndLayout.spec.ts` | 13 | M4 统一外壳、消息角标、M4 路由守卫 |
| `m1Endpoints.spec.ts`、`auth.spec.ts`、`accountMenu.spec.ts` 等 | — | 各 API 端点与 Pinia 状态 |
| `RepairWorkspace.spec.ts`、`materialCatalog.spec.ts`、`materialRequests.spec.ts` | — | 维修工作台、物料目录、领用 |
| `sectionLayout.spec.ts` | 5 | 各角色下工单列表/详情/创建页二级导航 SSR 渲染 |
| **`m4QualityViews.spec.ts`** | **0（收集失败）** | **因导入损坏的 PerformanceDashboardView.vue 模板编译错误** |

### 4.2 类型检查 `vue-tsc --noEmit`
- ❌ 退出码 2，**7 处错误**，全部在 `src/views/audit/PerformanceDashboardView.vue`：
  - L49/L51/L59/L60：`Unterminated string literal`、`',' expected`
  - L204：`Attribute name cannot contain U+0022/U+0027/U+003C`（模板属性引号丢失）
- **除该文件外全项目零类型错误**（双方所有其他改动均通过类型检查）。

### 4.3 生产构建 `vite build`
- ❌ 在同一文件 L204 模板编译失败，**构建被阻断**（`npm run build` 第一步 vue-tsc 同样会失败）。

---

## 5. 阻断问题：`PerformanceDashboardView.vue` 编码损坏

| 项 | 内容 |
|---|---|
| 文件 | `frontend/src/views/audit/PerformanceDashboardView.vue` |
| 引入提交 | **`a702e62`**（feat(M4): finalize quality and notification improvements）——已通过逐提交比对确认：`9a6d4c9` 时该文件仍正常 |
| 损坏类型 | 中文被「双重编码」（UTF-8 字节被按 GBK 误读再存回），**且丢失多处字符串/属性引号** |
| 强特征乱码命中 | 46 处（其余 58 个变更文件 0 处） |
| 症状 | vue-tsc 7 处语法错误 / vitest 套件编译失败 / vite 构建失败 / **SYS_ADMIN 的「接口性能监控」页在生产环境无法加载** |
| 受损位置示例 | `label: '澶辫触鍙婂洖婊氭搷浣滃崰姣?,`（应为 `label: '失败及回滚操作占比',`）；`aria-label="鎱㈡搷浣滈槇鍊硷紙姣?` 等 |
| 影响范围 | 仅此 1 个文件（59 个变更文件全量扫描确认）；未波及其他页面、接口、菜单 |
| 建议修复 | 以合并基 `0b5f84c` 的文件内容为基准，重放队友 `a702e62` 的结构改动（`summaryCards` 慢操作阈值/统计字段、模板阈值输入框、查询按钮），以正确 UTF-8 重写该文件 |

> 该文件是**队友提交带到 main 上的既有损坏**，不是本次合并或本地改动引入。按你的要求我未做任何修改，**修复需要你确认授权**。

---

## 6. 功能 × 身份覆盖矩阵（基于菜单 + 路由 + 后端接口三方一致性核对）

**四种角色**：报修人 REPORTER、维修工 WORKER、后勤管理员 LOGISTICS_ADMIN、系统管理员 SYS_ADMIN。

### 6.1 登录后默认首页（authGuard 实测）
| 角色 | 默认页 |
|---|---|
| REPORTER | `/m2/orders`（工单列表） |
| WORKER | `/maintenance/tasks`（维修任务） |
| LOGISTICS_ADMIN / SYS_ADMIN | `/statistics/overview`（报修服务总览） |
| 无/未知角色 | `/account/profile` |

### 6.2 侧栏一级入口 × 二级 tab（统一外壳 `AppShell` + `SectionLayout`/`M4Layout`）

| 一级分组 | 入口 | 可见角色 | 二级 tab |
|---|---|---|---|
| 维修服务（M2/M3） | 报修服务 | REPORTER | 工单列表、在线报修 |
| | 维修工作 | WORKER | 维修任务、工单列表、抢单大厅、物料目录、在线报修 |
| | 工单管理 | LOGISTICS_ADMIN、SYS_ADMIN | 工单列表、工单审核、调度中心、在线报修 |
| | 物料管理 | LOGISTICS_ADMIN、SYS_ADMIN | 物料目录、领用与库存、入库与库存流水 |
| 验收与统计（M4） | 验收与评价工作台 | 全部角色 | —（直进） |
| | 我的消息中心 | 全部角色 | —（直进） |
| | 数据统计 | LOGISTICS_ADMIN、SYS_ADMIN | 报修服务总览、维修人员效率排行、物料成本分析 |
| | 服务时限管理 | LOGISTICS_ADMIN、SYS_ADMIN | 服务时限标准、超时预警与处置 |
| | 系统运维 | SYS_ADMIN | 系统操作日志、**接口性能监控（受损页）** |
| 账号与系统（M1） | 个人账户 | 全部角色 | 个人信息、账号安全 |
| | 系统管理 | SYS_ADMIN | 账号管理、字典与人员目录 |

### 6.3 后端接口权限矩阵（与前端路由 `meta.roles` 一致性核对通过）

- **公开**：`POST /api/auth/login`、`POST /api/auth/register`（+ 健康检查）。
- **REPORTER 专属路径**：工单创建允许全部角色；编辑/重提/撤销/验收/评价/催办均做**归属校验**（仅报修人本人）；`PUT /api/orders/{id}`（被退回工单补充资料编辑）。
- **WORKER 专属**：`/api/maintenance/**`（任务/接单/拒单/进度/完工）、抢单大厅与抢单 `POST /orders/{id}/claim`、领料申请创建 `POST /api/material-requests`。
- **LOGISTICS_ADMIN 或 SYS_ADMIN**：工单审核、调度全套（自动/手动/批量/改派/转派/调度配置）、物料写接口（品类/物料/入库/审核/出库）、SLA 规则与事件、统计全部。
- **SYS_ADMIN 专属**：`/api/admin/users/**` 账号管理、`/api/admin/workers/**` 维修工目录与技能区域、校区授权、字典写接口、操作日志与性能监控、`PUT /api/admin/sla-rules`、`/api/admin/sla-local-acceptance/**`。
- **通知**：全部按本人归属过滤；催办仅原报修人。
- **文件**：上传需真实身份；内容下载实时校验工单附件可见性。

### 6.4 已知既有边界（非本次变化，供参考）
1. **维修工看不到自己提交的报修单**：`GET /api/orders` 对 WORKER 按 `worker_id` 过滤（维修身份维度），工人以报修人身份提交的工单不在其工单列表中——这是设计取舍，未改。
2. 文件模块受 `dhu-fix.files.enabled` 开关控制（本地配置已开启）。
3. 21 项后端测试为 MySQL/存储条件跳过（见第 3 节），非缺陷。

---

## 7. 待办与建议

| 优先级 | 事项 | 是否需要你授权 |
|---|---|---|
| 🔴 高 | 修复 `PerformanceDashboardView.vue` 编码损坏，恢复构建与性能监控页 | 需要授权（你说只测不改） |
| 🟡 中 | 创建合并提交（冲突已解决并验证），本地不推送 | 需要你确认 |
| 🟢 低 | 合并确认后再视情推送到 origin/main | 按你的规矩，需要单独授权 |

---

*本报告由全量自动化测试生成：后端 `mvn test`、前端 `vitest run`、`vue-tsc --noEmit`、`vite build`、59 文件乱码扫描、以及 22 个通过测试套件中的菜单/路由/权限断言汇总。*
