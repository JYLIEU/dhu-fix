# DHU-Fix 轻量化 Agent 协作工作流指南

> 适用身份：**M4（服务质量及运维）** · 入口配置：[AGENTS.md](../AGENTS.md)

本工作流旨在以**最少数量的 Agent** 完成 M4 开发与跨模块联调准备，兼顾 Token 效率、模块边界隔离（M1–M4）与关键业务的独立核验。各角色与规则的权威细则分别维护于 `.agents/agents/` 与 `.agents/rules/`，本文仅作总览与操作指引。

---

## 1. 角色职责总览

| 角色 | 配置文件 | 定位 | 写代码/改文件 | 调度子 Agent |
|---|---|---|---|---|
| **主 Agent** | 默认会话主控 | 唯一调度者与简单/常规任务默认执行者 | 可（L0/L1 及直接执行） | 可（按授权规则） |
| **Planner** | [.agents/agents/planner.md](../.agents/agents/planner.md) | 需求分析、契约核对与最小范围规划 | 禁止（只读） | 禁止 |
| **Implementer** | [.agents/agents/implementer.md](../.agents/agents/implementer.md) | 全栈实现、测试补全与开发自检（沙盒） | 可（限授权范围） | 禁止 |
| **Verifier** | [.agents/agents/verifier.md](../.agents/agents/verifier.md) | 独立上下文审查代码/Diff 与实测验收 | 禁止（只读） | 禁止 |

---

## 2. 任务分级（L0–L4）与授权模式

完整判定表见 [.agents/rules/agent-invocation.md](../.agents/rules/agent-invocation.md)。

- **L0（简单任务 → 仅主 Agent，禁调子 Agent）**：Git 指导、代码解释、表字段/接口查询、配置或已有文档核对。
- **L1（常规局部开发 → 仅主 Agent）**：简单 Bug 修复、局部 UI 调整、单接口小改、明确 SQL 微调、单元测试补充。
- **L2（明确独立功能 → Implementer）**：已有明确开发指南或契约的 M4 页面/普通前后端功能；Verifier 视风险与授权决定。
- **L3（重要功能与验收 → Implementer → Verifier）**：验收与状态联动事务、SLA 定时幂等、AOP 审计、数据一致性或阶段回归。
- **L4（复杂设计与高风险 → Planner → Implementer → Verifier）**：新增复杂模块、跨 M1–M4 接口设计、表结构变更、工单状态机集成、安全/并发/核心事务变更。
- **独立任务模式**：可按需求单独调用 `planner`（仅规划）、`implementer`（仅开发）或 `verifier`（仅验收）。

### 三种授权模式

1. **默认模式**：主 Agent 独立执行，不自动调用子 Agent。
2. **指定模式**：严格遵循用户显式指定的 Agent 或调用链。
3. **授权调度模式**：仅当用户明确表示“按任务复杂度自动选择 Agent”时启用；主 Agent 在调度前用**一句话**说明“任务等级、调用方式及理由”。

---

## 3. M4 典型任务调用示例

| M4 实际场景 | 等级 | 建议调用 | 理由与边界要点 |
|---|---|---|---|
| 查询 `sla_event` 状态机枚举或核对 `/api/statistics/overview` 字段 | **L0** | 主 Agent | 纯只读核查，直接查 `04_quality.sql` 或源码。 |
| 修复 `m4Formatters.ts` 某条时区/百分比格式化边界并补 Vitest 用例 | **L1** | 主 Agent | 局部纯工具修改，直接改动并跑 `npm run test -- m4Formatters`。 |
| 按补充契约调整 `NotificationCenter.vue` 筛选项或评价展示页 | **L2** | `implementer` | 需求与接口已明确，无需 Planner，完成后定向 `typecheck`/`build`。 |
| 对接 M2 真实 `WorkOrderService.transition` 重构验收事务或优化 `SlaScanTask` 退避幂等 | **L3** | `implementer` → `verifier` | 涉及共享事务、行锁或定时幂等，需独立 Verifier 核验。 |
| G1 确认后新增跨模块历史 SLA 快照表字段或接入 M1 `@RateLimit` + `IdentityDirectoryGateway` 全链路 | **L4** | `planner` → `implementer` → `verifier` | 涉及跨模块契约、DDL/公共集成，必须先规划并确认授权。 |
| 仅评估 `AnalyticsMapper.xml` 多级校区兼容性方案 | 独立模式 | 仅 `planner` | 只出方案与影响评估，不改业务代码。 |
| 对 `feature/m4-quality` 既有阶段成果做回归复核 | 独立模式 | 仅 `verifier` | 独立核查 Diff、权限与定向测试，给出 `[accepted]`/`[rejected]`/`[blocked]`。 |

---

## 4. Token 节省与最小上下文交接

核心策略（详见 [.agents/rules/agent-invocation.md](../.agents/rules/agent-invocation.md) 第 4–5 节）：

- **按需加载**：主/子 Agent 只加载 `AGENTS.md`、与当前角色相关的规则及本次涉及的精准文件，不扫描全仓库、不重复读取未变更文件。
- **引用复用**：直接引用 `docs/m4-development-guide.md`、`docs/m4-development-summary.md` 与 `DHU-Fix-M4-跨模块接口补充契约.md`，不重新生成等价长方案。
- **定向验证**：优先跑受影响测试类与 `typecheck`，仅在公共变更或阶段交付时跑全量。
- **7 项最小交接**：任务目标、授权边界、涉及文件（含行号）、关键契约、验收标准、测试证据（含日期/基线）、阻塞项——不传递整段聊天历史或无关日志。

---

## 5. 独立核验标准与失败处理

- **核验依据**：[.agents/rules/verification-standard.md](../.agents/rules/verification-standard.md)（五步闭环、分层 Maven/MySQL 8/Vue 命令及 7 条红线）。
- **独立性**：Verifier 先直接读取原始需求、真实源码与 `git diff` 并运行必要定向测试，再对照 Implementer 报告，严禁直接改码或弱化断言。
- **失败闭环**：若 Verifier 判定 `[rejected]`，主 Agent 可在现有授权内安排**最多 1 次**针对性修复与 1 次复验；仍未通过或遇 `[blocked]` 则立即停下向用户汇报，不进行无上限循环。

---

## 6. 在 M1/M2/M3 未完成时推进 M4

详见 [.agents/rules/m4-development.md](../.agents/rules/m4-development.md) 与 [.agents/rules/module-boundaries.md](../.agents/rules/module-boundaries.md)：

1. **按四类依赖推进**：优先推进“可独立开发”与“可通过 `src/test/.../stub/` 替身开发”的任务，不因 Redis/MinIO 或 M2 尚未合入而停滞全部 M4 工作。
2. **严守隔离红线**：测试替身绝不进入 `src/main` 或生产配置；绝不为了本地启动而绕过 Security/JWT/`@RateLimit`；不私自修改 M1/M2/M3 契约或表结构。
3. **坚持三态口径**：明确区分**独立功能完成**、**模拟联调通过（Stub/H2/Mock）**与**真实联调通过（真实 M1/M2/M3 + MySQL 8/Redis）**；H2/Mock 永远不能替代真实 MySQL 锁与 Redis 限流验收。
