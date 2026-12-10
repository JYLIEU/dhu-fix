---
trigger: model_decision
description: 定义 DHU-Fix 五步开发闭环、基于实际工程配置的分层测试命令、核验禁令与阻塞报告格式。
---

# 开发与独立验收标准

## 1. 五步开发闭环

每个编码任务严格遵守统一闭环：

1. **预期失败测试**：先编写覆盖目标行为、边界、权限或事务回滚的失败测试。
2. **确认失败原因**：运行定向测试，确认其因“功能未实现/缺陷本身”而失败，而非编译或环境错误。
3. **最小功能实现**：仅编写满足需求与契约的最小代码。
4. **测试及构建**：运行受影响范围的后端/前端测试与编译构建，确认通过。
5. **交付证据**：汇总真实执行的命令、退出码、通过/失败数与关键行号，区分三态验证口径。

---

## 2. 分层验证矩阵与实测命令

> 仓库核实约定（基于 `backend/pom.xml`、`frontend/package.json` 与 `docs/development-and-deployment.md`）：
> - 仓库**无 Maven Wrapper**（无 `mvnw`/`mvnw.cmd`），使用本机 `mvn`（或环境变量/IDEA 内置 `mvn.cmd`），可按环境附加 `-Dmaven.repo.local=<本地仓路径>`；离线依赖已缓存时可加 `-o`。
> - `backend/pom.xml` 的 `maven-surefire-plugin` 已显式包含 `**/*Test.java` 与 `**/*IT.java`，执行 `mvn test` 时 `*IT` 集成测试也会运行。

| 验证层级 | 适用对象与检查内容 | 仓库实际确认命令 |
|---|---|---|
| **1. Java 编译与定向测试（H2 `test`）** | 后端修改后的编译检查；针对特定 Service、Controller、Mapper、AOP、SLA 或单测类快速回归 | `backend/` 下执行：<br>`mvn compile test-compile`<br>`mvn -Dtest=<TestClass1,TestClass2> test`（离线可加 `-o`） |
| **2. Spring / MyBatis / 业务不变量** | 集成测试、动态 SQL（`<if>/<where>/<choose>/<foreach>`）、`resultMap` 防计数翻倍、401/403/Fail-Closed、400 参数校验、409 状态与唯一键冲突、事务回滚一致性、SLA 幂等与并发竞态、AOP `@Order` + `REQUIRES_NEW` 故障隔离与白名单脱敏 | 通过对应 `*Test` / `*IT` 验证（如 `AcceptanceTransactionIT`、`SlaIdempotencyIT`、`AuditTransactionIT`、`AnalyticsMapperIT`、`NotificationCompensationIT`、`OperationLogAspectIsolationTest`）；仅在公共变更、重大回归或阶段交付时执行全量 `mvn test` |
| **3. 真实 MySQL 8 验证（`mysql-m4`）** | MySQL 8.x 方言、`ONLY_FULL_GROUP_BY`、`FOR UPDATE` 行锁、事务提交可见性与 5 项 M4 独立实验（隔离库 `dhu_fix_m4_test`） | 先在当前会话安全注入 `$env:M4_MYSQL_USERNAME` 与 `$env:M4_MYSQL_PASSWORD`（严禁硬编码），在仓库根目录执行单实验 `.\docs\experiments\M4\mysql8\exp-m4-01.ps1`（至 `05`）或全套 `.\docs\experiments\M4\mysql8\run_mysql8_experiments.ps1` |
| **4. Vue 3 前端验证** | TypeScript 类型检查、Vitest 工具/组件单测、Vite 生产打包 | `frontend/` 下执行：<br>`npm run typecheck`<br>`npm run test`（或定向 `npm run test -- <spec路径>`）<br>`npm run build` |
| **5. 真实浏览器 E2E** | 涉及完整业务页面链路（登录、工单、验收、通知、看板、审计）时在关闭 `VITE_USE_MOCK` 的联调环境实机交互验证 | 当前 `frontend/package.json` 未配置 Playwright/Cypress 脚本，需通过独立浏览器会话验证并实录访问路径、接口状态码与可见结果 |

---

## 3. 验收红线（严禁行为）

1. **严禁篡改或弱化测试**：不得删除、注释、跳过或放宽既有测试断言以使测试通过。
2. **严禁隐瞒失败或跳测**：存在失败或跳过用例时，严禁宣称“全部通过”。
3. **严禁以假代真**：严禁将 `stub/`、H2 内存库或 `VITE_USE_MOCK=true` 的结果冒充为真实跨模块联调或真实 Redis/MySQL 验收结果。
4. **严禁虚报验证**：未在当前轮次实际执行的命令或测试，严禁声称“已验证”；复用历史证据必须注明日期、基线与文件路径。
5. **严禁越界修改**：未获授权严禁修改其他成员代码、正式数据库数据或公共环境配置。
6. **严禁泄露敏感信息**：严禁在代码、测试日志、提交信息或报告中输出真实数据库密码、`JWT_SECRET`、MinIO 密钥或个人隐私信息。
7. **严禁未授权 Git 变更**：未经用户明确授权，严禁执行 `git commit`、`git push`、`git merge`、`git reset` 或 `git clean`。

---

## 4. 阻塞与异常报告规范

当遇到环境缺失（如 MySQL/Redis 未启动、缺少环境变量凭据）、权限受限、外部接口未就绪或复验失败时，必须停止伪造推进，按以下结构报告：

- **阻塞原因**：准确描述缺失的服务、接口、权限或具体报错。
- **受影响范围**：列出无法验证的具体功能或测试类。
- **已完成与未验证项**：明确区分“本轮已实测通过项”与“因阻塞尚未验证项”。
- **恢复前置条件**：说明解除阻塞所需的具体环境准备、授权或他组接口交付项。
