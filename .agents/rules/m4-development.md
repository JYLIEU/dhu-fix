---
trigger: model_decision
description: 指导 M4（服务质量及运维）在 M1/M2/M3 尚未全部完成时按四类依赖推进开发，规范测试替身隔离与三态验证口径。
---

# M4 独立开发与跨模块依赖管理规范

> 当前开发基线参考：[docs/m4-development-summary.md](../../docs/m4-development-summary.md) 与 [DHU-Fix-M4-跨模块接口补充契约.md](../../DHU-Fix-M4-跨模块接口补充契约.md)。
> 注：部分早期设计文档（如 `docs/m4-development-guide.md` 初稿）仍保留“尚未生成业务源码”或 `config/TimeClockConfig.java` 等历史描述，实际代码以当前仓库为准（例如时钟配置为 `modules/sla/config/M4ClockAndSchedulingConfig.java`，跨模块依赖通过各模块 `spi/` + `ObjectProvider` 解耦）。

---

## 1. M4 任务与依赖四级分类

| 分类 | 定义 | M4 对应范围与处理方式 |
|---|---|---|
| **1. 可独立开发** | 仅依赖 M4 自有 6 张表（`04_quality.sql`）、Spring Boot 内部基础设施或纯前端交互 | `sla_rule` 版本化与 `Clock` 扫描骨架、AOP `@OperationLog`/`@PerformanceMonitor` 与 `SensitiveDataMasker` 脱敏、审计查询接口、通知持久化与未读分页、`CsvFormulaSanitizer`、前端页面/组件与 Mock 视图。可随时推进并闭环测试。 |
| **2. 可通过测试替身开发** | 逻辑完整但依赖 M1/M2/M3 尚未交付或未联调的服务接口、Redis 限流器 | 生产代码通过 `spi/` 端口与 `ObjectProvider` 声明依赖（未接入时返回 `503`），在 `backend/src/test/java/com/dhu/fix/modules/stub/` 编写替身（`InMemoryWorkOrderStub`、`TestIdentityStub`、`InMemoryUrgeRateLimitStub`、`MutableTestClock`），结合 H2（`schema-m4-h2.sql`）与独立 MySQL 8 库（`dhu_fix_m4_test`）验证共享事务、并发竞态、水位线补扫与黄金统计口径。 |
| **3. 必须等待真实接口联调** | 已完成本地编码与 Stub 实测，但必须与真实他组实现跑通物理表、锁与运行态 | ① M2 真实 `repair_order` 行锁与 `WorkOrderService.transition` 共享事务（验收/返修）；<br>② M2 `DispatchService.reassignExpired(commandId)` 幂等重放与真实接单并发竞态；<br>③ M2 `order_flow` 真实 MVCC 提交可见性补扫与详情页 `QualityActionPanel.vue` 插槽嵌入；<br>④ M1 真实 `IdentityDirectoryGateway`、`Redis @RateLimit`（`429/503`）、全局 MDC `traceId`、Axios 与顶栏 `NotificationBell.vue`；<br>⑤ M3 真实出退库流水与 `InventoryQueryService.cost` 净成本核对。 |
| **4. 必须由其他成员先完成** | 前置基础设施、他组主表或全组冻结决议尚未就绪，M4 无权代写 | ① M1-06（Redis 缓存/Lua 限流）与 M1-A/B/C/D 真实实现；<br>② M2 业务源码与 `02_*.sql` 工单主表、`order_flow`、`dispatch_record` 迁移脚本；<br>③ G1 跨模块补充契约书面冻结（主键策略、历史 SLA 快照方案 A/B、`campus_location` 层级根校区解析）与总 `sql/schema.sql` 合入。 |

---

## 2. 外部依赖与隔离红线

针对 MySQL、Redis、MinIO、Security、M2 工单接口与 M3 库存数据：

1. **复用既有测试配置**：优先复用 `backend/src/test/resources/application-test.yml`、`schema-m4-h2.sql`、`application-mysql-m4.yml`、`M4TestSupportConfig` 与 `stub/`；前端开发演示态仅通过 `VITE_USE_MOCK === 'true'` 开关控制。
2. **MySQL 专有语义必须真库验证**：涉及 MySQL 专有 SQL（如 `ONLY_FULL_GROUP_BY`、日期分桶、字符集排序）、行锁（`FOR UPDATE`）、事务隔离及并发竞态的功能，H2 测试通过后**必须安排真实 MySQL 8 验证**（使用隔离库 `dhu_fix_m4_test`）。
3. **Redis 不可用 Mock 替代真实联调**：涉及 Redis 限流（催办 30 分钟冷却、`429`/`503` 降级）与分布式锁时，`InMemoryUrgeRateLimitStub` 仅用于阶段性逻辑自检，**绝不能替代真实 Redis 验收**。
4. **不因局部环境缺失阻塞全部工作**：Redis、MinIO 或 M2 尚未就绪时，继续推进第 1、2 类 M4 任务（如独立报表修正、脱敏规则、前端交互优化、纯本地单测），不整体停工。
5. **严禁削弱安全配置**：不允许为了在本地启动项目而删除或注释 Spring Security 鉴权、JWT 校验、`@RateLimit` 注解或 Fail-Closed 校区拦截逻辑。
6. **严禁测试替身污染生产**：测试替身（`stub/`、`MutableTestClock`、`DEV_ACTOR_ENABLED` 等）严禁进入 `backend/src/main` 或生产 `application.yml`；真实联调前须关闭 `VITE_USE_MOCK` 与开发测试身份开关。
7. **不擅自变更契约**：若联调发现 `spi/` 或补充契约不匹配，记录差异并上报评审，不私自改动 M1/M2/M3 签名。

---

## 3. 三态验收口径（强制区分）

任何 M4 任务或报告在描述完成度时，必须明确标注属于以下哪一态，禁止混用：

- **独立功能完成**：M4 自身代码、SQL/Mapper、测试及前端组件已编码并通过本地编译/单测（不涉及跨模块行为）。
- **模拟联调通过**：在 H2 或隔离 MySQL 8 上借助 `src/test/.../stub/`（或前端 `VITE_USE_MOCK=true`）跑通闭环；必须注明“跨模块交互由 Stub 模拟”。
- **真实联调通过**：对接 M1/M2/M3 真实 Bean、真实数据库表与真实中间件（MySQL 8 / Redis）且关闭 Mock/测试身份后端到端验证通过。
