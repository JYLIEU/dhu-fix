# DHU-Fix Agent 工作流全局入口

## 1. 项目与成员定位

- **项目**：DHU-Fix（东华校园智能报修与工单协同管理系统｜模块化单体）
- **技术栈**：Java 17、Spring Boot 3.3.4、MyBatis-Plus 3.5.7 + Mapper XML、Spring Security + JWT、Spring AOP/Task、MySQL 8、Vue 3 + TypeScript + Vite + Element Plus + Pinia + ECharts
- **当前开发者身份**：**M4（服务质量及运维）**，负责验收评价（`evaluation`）、站内通知与催办（`notification`）、SLA 超时监控（`sla`）、多维统计看板（`analytics`）及 AOP 操作审计（`audit`）。

---

## 2. 核心硬约束

1. **模块所有权**：默认仅允许修改 M4 负责的业务代码、测试与文档；跨模块修改前必须先输出依赖、影响范围与建议方案，获授权后方可实施。
2. **状态与数据红线**：M4 发起验收/返修/超时重派时，工单状态变更必须调用 M2 统一 Service，严禁直接修改 `repair_order` 等他组表；`AnalyticsMapper` 对 M2/M3 表仅允许符合契约的只读聚合查询，严禁加 `FOR UPDATE`。
3. **公共设施与迁移**：公共配置、依赖、路由、权限体系遵守 M1 统筹；SQL 迁移仅追加式变更，不私自改写或删除已合并结构，不私自修改他组 DTO/接口签名/业务契约。
4. **环境与替身隔离**：测试替身仅限 `backend/src/test/.../stub/` 与受控前端 Mock（`VITE_USE_MOCK`），严禁接入生产配置；严禁为启动项目而删除正式鉴权、限流或安全机制。
5. **诚实与安全交付**：严格区分“独立功能完成 / 模拟联调通过 / 真实联调通过”；严禁弱化/跳过断言、以 Mock 冒充真实联调、未测声称已验证或泄露密码/JWT 密钥。
6. **Git 红线**：未经用户明确授权，严禁执行 `git commit`、`push`、`merge`、`reset` 等修改 Git 状态的操作。

---

## 3. 主 Agent 定位与调用规则摘要

- **主 Agent**：默认执行者与唯一工作流调度者。简单任务直接完成，不人为拆分子任务；严禁子 Agent 自行调用其他 Agent；默认禁止并行启动多个 Agent；禁止自动 Swarm、Teamwork、Boost 或安装 Superpowers / 无关扩展。
- **授权模式**：
  - **默认模式**：主 Agent 独立执行，不自动调用子 Agent。
  - **指定模式**：按用户显式指定的 Agent 或顺序执行（不得突破安全与模块边界）。
  - **授权调度模式**：仅当用户明确要求“按任务复杂度自动选择 Agent”时，依 L0–L4 自动调度，并在执行前用一句话说明任务等级、调用方式及理由。

| 等级 | 典型场景 | 默认调度 |
|---|---|---|
| **L0** | Git 指导、代码解释、字段/接口/文档查询、简单配置检查 | 仅主 Agent（禁调子 Agent） |
| **L1** | 简单 Bug 修复、局部 UI、单接口微调、明确 SQL 微调、单测补充 | 主 Agent 直接执行与自检 |
| **L2** | 方案/契约已明确的独立 M4 页面或前后端功能 | `implementer`（Verifier 视风险与授权） |
| **L3** | 验收事务、SLA 定时幂等、AOP 审计、事务一致性或阶段回归 | `implementer` → `verifier` |
| **L4** | 新增复杂模块、跨 M1–M4 接口、表结构变更、状态机/安全/并发变更 | `planner` → `implementer` → `verifier` |

---

## 4. 按需加载索引

仅读取当前任务直接相关的规则、配置与项目文档，避免全量预加载：

- **工作流与规则（`.agents/rules/`）**：
  - [agent-invocation.md](.agents/rules/agent-invocation.md) — 主 Agent 职责、L0–L4 分级、授权模式、Token 节省与最小交接
  - [module-boundaries.md](.agents/rules/module-boundaries.md) — M1–M4 目录/表归属、强制边界、锁顺序与交叉评审
  - [m4-development.md](.agents/rules/m4-development.md) — M4 四类依赖分级、SPI/Stub 隔离与三态验证口径
  - [verification-standard.md](.agents/rules/verification-standard.md) — 五步闭环、分层验证命令、禁止项与阻塞报告规范
  - [local-env.md](.agents/rules/local-env.md) — 本机专属 Java/Maven 绝对路径与调用规范（仅当前开发机使用，禁止写入公共配置）
- **子 Agent 定义（`.agents/agents/`）**：
  - [planner.md](.agents/agents/planner.md)（只读规划）
  - [implementer.md](.agents/agents/implementer.md)（沙盒全栈实现）
  - [verifier.md](.agents/agents/verifier.md)（只读独立核验）
- **项目核心文档**：
  - [docs/agent-workflow.md](docs/agent-workflow.md) — 协作工作流总览与 M4 典型调用示例
  - [README.md](README.md) · [DHU-Fix-系统设计与四人开发分工.md](DHU-Fix-系统设计与四人开发分工.md) · [DHU-Fix-M4-跨模块接口补充契约.md](DHU-Fix-M4-跨模块接口补充契约.md)
  - [docs/m4-development-guide.md](docs/m4-development-guide.md) · [docs/m4-development-summary.md](docs/m4-development-summary.md) · [docs/experiments/M4/README.md](docs/experiments/M4/README.md) · [docs/development-and-deployment.md](docs/development-and-deployment.md)
