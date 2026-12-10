# DHU Fix｜成员四（M4）独立技术实验手册

> 版本：v1.1-g1.1-draft · Phase G1.1 审查修订版
>
> 关联文档：
> - M4 完整开发指南：[m4-development-guide.md](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/docs/m4-development-guide.md)
> - M4 数据库迁移脚本：[04_quality.sql](file:///d:/Donghua%20documents/企业Java技术/DHU-Fix/DHU-Fix/sql/migrations/04_quality.sql)
>
> 表中的实测数值沿用旧版实验记录。新版脚本使用 `dhu_fix_m4_test`，本次运行以新生成的日志和 SQL 快照为准。M1/M2 真实实现的联调结果单独记录。

## 在本机运行 MySQL 8 实验

在 DHU-Fix 根目录打开 PowerShell 7。将 `M4_MYSQL_USERNAME` 和 `M4_MYSQL_PASSWORD` 设置到当前会话。可使用下面的交互输入，密码不会回显或出现在命令历史里。账号需能创建并读写 `dhu_fix_m4_test` 中的表，建议仅授予该库权限。测试会清理和重建该库中的实验数据。

```powershell
$env:M4_MYSQL_USERNAME = Read-Host 'MySQL test username'
$env:M4_MYSQL_PASSWORD = Read-Host 'MySQL test password' -MaskInput

# 仅创建独立测试库并初始化表
.\docs\experiments\M4\mysql8\run_mysql8_experiments.ps1 -InitializeOnly

# 串行运行五项实验（会自动初始化，可直接执行）
.\docs\experiments\M4\mysql8\run_mysql8_experiments.ps1

# 也可以单独运行，例如验证通知补扫
.\docs\experiments\M4\mysql8\exp-m4-05.ps1
```

密码遮罩输入示例需要 PowerShell 7.2 或更新版本。脚本默认使用本机 `mysql.exe` 的安装路径，从 Maven Wrapper 或 PATH 查找 Maven。也可以传入 `-MvnExe` 指定现有 `mvn.cmd`。脚本使用 Maven 离线模式，依赖需已缓存。H2 仍可在 `backend` 下用 `mvn -o test` 运行。

| 实验入口 | 独立实验验证范围 | 跨模块联调复测范围 |
|---|---|---|
| `exp-m4-01.ps1` | MySQL 持久化、固定时钟扫描幂等、退避和告警；派单使用 M2 替身 | M2 真实派单失败及恢复、M1 校区管理员解析 |
| `exp-m4-02.ps1` | MySQL SLA 事件与重派计数；接单和重派竞态由 M2 替身驱动 | M2 真实工单版本更新、事务与锁竞争 |
| `exp-m4-03.ps1` | MySQL 事务审计落库，使用故障注入验证隔离和脱敏 | 在真实业务入口复测审计记录和调用者解析 |
| `exp-m4-04.ps1` | 黄金数据 SQL、MySQL 上的 Mapper 和校区越权断言；身份范围由 M1 替身提供 | 真实校区权限、M2 工单及 M3 物料数据口径 |
| `exp-m4-05.ps1` | MySQL 通知持久化、去重与补扫；通过 M2 替身模拟迟提交可见顺序，M1 限流使用替身 | M2 真实 `order_flow` 事务提交可见性，M1 真实身份和限流 |

每次运行在 `logs/mysql8/<run-id>/` 生成日志。实验 04 的黄金数据导入和 SQL 查询共用一个事务，查询结束后回滚，SQL 快照保存在本次日志目录。

---

## 0. 实验总览与环境记录表

### 0.1 实验矩阵（共 5 项独立可复现实验）

| 实验编号 | 实验名称 | 对应测试类 | 对应 E2E 用例 | 核心不变量 |
|---|---|---|---|---|
| **EXP-M4-01** | 基于固定 `Clock` 的 SLA 超时识别、扫描幂等与瞬时异常退避恢复实验 | `SlaIdempotencyIT` | **E10** | 连续扫描 3 次重复提醒 = 0；瞬时故障转 `RETRY_WAIT` 指数退避，恢复后成功；达 3 次转 `FAILED` 并告警 |
| **EXP-M4-02** | 接单超时跨轮重派上限 vs 维修人员并发接单竞态实验 | `SlaIdempotencyIT` | **E11** | 并发竞态仅 1 个合法状态成功；跨 `repair_round(1->2->3)` 连续重派达 2 次升级 `ESCALATED`；返修后重派计数重置 |
| **EXP-M4-03** | Spring AOP 切面顺序（`@Order`）、事务回滚审计、故障隔离与白名单脱敏实验 | `AuditTransactionIT` | **E15** | 提交期/外层/业务回滚必记 `ROLLED_BACK`；`REQUIRES_NEW` 建连与提交失败不覆盖业务异常；白名单优先+黑名单兜底脱敏 |
| **EXP-M4-04** | 黄金种子数据统计 SQL 手工核对（含 SLA 达标率、故障分布、单校区子集与 Fail-Closed 越权测试） | `AnalyticsMapperIT` | **E16** | 全局与校区 A 子集指标偏差 = 0；空校区集合返回空或 `403`，绝不越权全校可见 |
| **EXP-M4-05** | 通知统一 `event_key` 去重、停机水位线补扫与 MVCC 迟提交空洞恢复实验 | `NotificationCompensationIT` | **E10(扩展)** | 实时与补扫仅插 1 条；停机 2h 重启及 30s MVCC 迟提交空洞均 0 漏发、0 重复 |

### 0.2 运行环境与可复现时钟规范

| 环境项 | 锁定版本 / 配置（实测记录） | 备注 |
|---|---|---|
| OS / JDK | `Windows 11 (amd64) / JDK 19.0.2 (Maven release 17)` | 后端编译目标为 Java 17 |
| Spring Boot / MyBatis-Plus | `Spring Boot 3.3.4 / MyBatis-Plus 3.5.7` | 已由 `backend/pom.xml` 锁定 |
| MySQL（正式实验库） | `MySQL 8.0.44 (InnoDB, utf8mb4_0900_ai_ci, +00:00 UTC)` | 建表与黄金数据脚本位于 `docs/experiments/M4/mysql8/` |
| H2（默认 CI 内存库） | `H2 MODE=MySQL` | 默认 `mvn test` 激活 `test` profile，零外部依赖 |
| Redis | `[待 M1 真实 @RateLimit 联调时填写]` | 当前测试使用 `InMemoryUrgeRateLimitStub` |
| 可推进测试时钟 | `MutableTestClock`（位于 `src/test/java/com/dhu/fix/modules/stub/`） | `@Primary @Bean Clock`，支持 `setInstant` / `advance(Duration)` |
| H2 复现命令 | `mvn -o test` | 默认同时运行 M3 + M4 全部 `*Test` 与 `*IT` |
| MySQL 8 复现命令 | `docs/experiments/M4/mysql8/run_mysql8_experiments.ps1` | 初始化 `dhu_fix_m4_test`，串行运行 5 项独立实验 |

---

## 1. 实验一（EXP-M4-01）：基于固定 `Clock` 的 SLA 超时识别、幂等扫描与瞬时异常恢复实验

### 1.1 实验目的
1. **场景 A（幂等识别）**：验证 `SlaScanTask` 在注入固定 `java.time.Clock` 条件下准确识别各类超时与周期提醒，连续扫描 3 次重复提醒数 = 0。
2. **场景 B（异常恢复与有限退避）**：验证当调用 M2 `DispatchService.reassignExpired` 发生瞬时异常（如模拟 `503`）时，`sla_event` 不再永久卡死在 `PENDING`，而是按 `RETRY_WAIT` 指数退避恢复；连续失败 3 次转终态 `FAILED` 并告警管理员。

### 1.2 场景 A 实验数据构造（固定时钟 `T0 = 2026-12-10T08:00:00Z`）

| 样本工单 | 当前状态 | `repair_round` | `version` | `phase_started_at` | `deadline` | 预期判定 |
|---|---|---:|---:|---|---|---|
| `Order-101` | `ASSIGNED` | 1 | 3 | `07:30:00Z` | `07:45:00Z`（已超 15m） | 触发 `ACCEPT_TIMEOUT`（重派 1 次） |
| `Order-102` | `ASSIGNED` | 1 | 2 | `07:50:00Z` | `08:05:00Z`（未到期） | 不触发超时 |
| `Order-103` | `PROCESSING` | 1 | 4 | `05:30:00Z` | `07:30:00Z`（已超 30m） | 触发 `REPAIR_TIMEOUT`，**只提醒不中断维修** |
| `Order-104` | `COMPLETED` | 1 | 5 | `04:00:00Z` | `06:00:00Z` | 已终态，跳过扫描 |
| `Order-105` | `ASSIGNED` | 1 | 3 | `07:00:00Z` | `07:15:00Z` | 预先插入 `105:1:3:ACCEPT_TIMEOUT(status=REASSIGNED)`：跳过，不重复提醒 |
| `Order-106` | `TO_ASSIGN` | 1 | 2 | `03:50:00Z`（已等待 4h10m） | 工单 `NULL`（`sla_event.deadline` 记 `07:50:00Z`） | 触发 `TO_ASSIGN_REMIND`（窗口 1） |
| `Order-107` | `TO_ACCEPT` | 1 | 5 | `2026-12-09T07:50:00Z`（已等待 24h10m） | 工单 `NULL`（`sla_event.deadline` 记 `12-10T07:50:00Z`） | 触发 `TO_ACCEPT_REMIND`（窗口 1），且不计入维修耗时 |

### 1.3 场景 B 异常恢复实验步骤（使用可推进 `MutableTestClock`）
1. **可恢复瞬时故障**：构造 `Order-108` 接单超时，Stub 前 2 次调用 `reassignExpired` 抛出 `ServiceUnavailableException`（503），第 3 次成功。
   - `T0` 扫描：`sla_event` 状态为 `RETRY_WAIT`，`retry_count = 1`，`next_retry_at = T0 + 2min`。
   - `clock.advance(Duration.ofMinutes(1))` 后扫描：未到 `next_retry_at`，不执行重试。
   - `clock.advance(Duration.ofMinutes(1))`（即 `T0 + 2min`）后扫描：抢占为 `PROCESSING` 并再次失败，`retry_count = 2`，`next_retry_at = T0 + 6min`。
   - `clock.advance(Duration.ofMinutes(4))`（即 `T0 + 6min`）后扫描：恢复成功，`status = REASSIGNED`，`last_error` 保留诊断上下文。

```java
// 可推进测试时钟核心实现（src/test/.../stub/MutableTestClock.java）
public final class MutableTestClock extends Clock {
    private final AtomicReference<Instant> current;
    public MutableTestClock(Instant initial) { this.current = new AtomicReference<>(initial); }
    public void advance(Duration d) { current.updateAndGet(t -> t.plus(d)); }
    public void setInstant(Instant t) { current.set(t); }
    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) { return this; }
    @Override public Instant instant() { return current.get(); }
}
```
2. **重试耗尽兜底**：构造 `Order-109` 接单超时，连续 3 次均抛出异常 → 第 3 次后 `status = FAILED`，`retry_count = 3`，且向对应校区后勤管理员生成 1 条 `SLA_ALERT` 通知。

### 1.4 MySQL 核对 SQL

```sql
-- 1. 核对 event_key 唯一性与无僵死 PENDING/PROCESSING 记录
SELECT event_key, status, retry_count, next_retry_at, last_error
FROM sla_event
WHERE order_id IN (101, 102, 103, 104, 105, 106, 107, 108, 109)
ORDER BY id;

-- 2. 核对 SLA_ALERT 通知无重复投递
SELECT event_key, receiver_id, COUNT(*) AS cnt
FROM notification
WHERE type = 'SLA_ALERT'
GROUP BY event_key, receiver_id
HAVING cnt > 1;
```

### 1.5 实验结果记录（MySQL 8.0.44 + Stub 实测）

| 验证项 | 预期目标 | 实测结果 | 结论 |
|---|---|---|---|
| 固定时钟连续 3 次扫描新增重复 `sla_event` / 通知数 | `0` | `0`（`exp01SceneAShouldBeIdempotentAcrossThreeFixedClockScans` 通过） | 通过 |
| `Order-108` 退避轨迹（`RETRY_WAIT(1 -> 2) -> REASSIGNED`） | 严格符合 `2^n` 分钟间隔并成功恢复 | `retry_count: 1 -> 2 -> REASSIGNED`（`T0 -> T0+2m -> T0+6m`） | 通过 |
| `Order-109` 连续 3 次失败后状态与管理员告警 | `status = FAILED`, `retry_count = 3`, 告警 `1` 条 | `status = FAILED`, `retry_count = 3`, `alertCount = 1` | 通过 |

---

## 2. 实验二（EXP-M4-02）：接单超时跨轮重派上限 vs 维修人员并发接单竞态实验

### 2.1 实验目的
1. **场景 A（并发竞态）**：验证 `SlaScanTask` 调用 `reassignExpired` 与维修人员并发 `ACCEPT` 接单时，乐观锁（`version`）保证**仅 1 个合法状态生效**，绝不覆盖已接单工单。
2. **场景 B（跨 `repair_round` 连续重派上限 2 次）**：验证当 M2 每次重派递增 `repair_round`（`1 -> 2 -> 3`）时，M4 依然能准确拦截第 3 次超时并转 `ESCALATED`（修复按当前轮次计数清零缺陷）。
3. **场景 C（返修后新周期计数重置）**：验证工单经维修与验收不通过（`repair_acceptance.passed = 0`）进入返修新周期后，连续重派上限重新从 0 起算。

### 2.2 实验步骤
1. **场景 A**：构造 `Order-201`（`ASSIGNED`, `worker_id=W1`, `repair_round=1`, `version=3`, `deadline=T0-1m`），用 `CountDownLatch(1)` + 2 线程并发执行 `handleSingleAcceptTimeout` 与 `transition(ACCEPT, version=3)`，压测 20 轮。
2. **场景 B**：构造 `Order-202`，`sla_event` 中存在 `(round=1, ACCEPT_TIMEOUT, REASSIGNED)` 与 `(round=2, ACCEPT_TIMEOUT, REASSIGNED)` 两条记录，`repair_acceptance` 为空；当前 `repair_round = 3` 再次触发 `ACCEPT_TIMEOUT`。
3. **场景 C**：构造 `Order-203`，第 1~2 轮曾发生 2 次 `REASSIGNED`，之后第 3 轮接单并维修完成，第 3 轮在 `repair_acceptance` 产生 `passed = 0`（返修）；随后第 4 轮新派单再次发生 `ACCEPT_TIMEOUT`。

### 2.3 MySQL 核对 SQL 与实验结果记录模板

```sql
-- 核对 Order-202 与 Order-203 在不同周期的连续重派计数
SELECT order_id, repair_round, event_type, status, phase_version
FROM sla_event
WHERE order_id IN (202, 203)
ORDER BY order_id, id;
```

| 验证项 | 预期结果 | 实测结果 | 结论 |
|---|---|---|---|
| 场景 A：20 轮并发中“已接单工单被重派覆盖”次数 | `0`（已接单时 `sla_event.status = SKIPPED_CONFLICT`） | `0`（20 轮压测通过；真实 M2 锁待联调复测） | 通过（Stub） |
| 场景 B：`Order-202` 在 `repair_round = 3` 超时后状态 | `ESCALATED`（且未调用 `reassignExpired`） | `ESCALATED`（`repairRound = 3` 未变） | 通过 |
| 场景 C：`Order-203` 返修后第 4 轮超时是否允许重派 | 允许重派（状态为 `REASSIGNED`） | `REASSIGNED` | 通过 |

---

## 3. 实验三（EXP-M4-03）：Spring AOP 切面顺序、事务回滚审计、故障隔离与脱敏实验

### 3.1 实验目的
全面验证 `OperationLogAspect(@Order(LOWEST_PRECEDENCE - 10))` 与独立 Bean `OperationLogWriter(@Transactional(REQUIRES_NEW))` 在 7 种关键边界下的行为正确性。

### 3.2 用例设计与预期矩阵（C1–C7）

| 用例 | 测试方法场景 | 预期业务结果 | 预期 `operation_log.outcome` | 其他关键断言 |
|---|---|---|---|---|
| **C1** | `@Transactional` + `@OperationLog` 正常返回 | 业务表成功提交 | `SUCCESS` | `duration_ms >= 0`、`trace_id` 非空 |
| **C2** | `@Transactional` + `@OperationLog` 写入后抛出 `RuntimeException` | 业务表完全回滚（0 新增） | `ROLLED_BACK`（**严禁为 `SUCCESS`**） | `error_type = 'RuntimeException'` |
| **C3** | 无 `@Transactional` + `@OperationLog` 正常返回 | 正常返回 | `SUCCESS` | 直接同步落库 |
| **C4** | 模拟 `OperationLogMapper.insert` 抛出 `DataAccessException` | 主业务**照常正常返回**（或不覆盖原异常） | 打出 error 日志 | 内部故障隔离生效 |
| **C5** | 入参含**未列入白名单的复杂 DTO 字段**（如 `homeAddress="秘密宿舍"`）、实现 `AuditSummaryProvider` 的白名单 DTO、JSON `"password"`/`"cookie"`、`"authorization": "Bearer eyJ..."`、裸 JWT、邮箱、手机、身份证、MinIO 签名 URL、`MultipartFile` | 正常返回 | `SUCCESS` | `homeAddress` **绝不出现**于 `summary`（非白名单对象仅记类名）；白名单字段完整保留；其余敏感凭证/PII 全替换为 `***`/`[MASKED_*]` |
| **C6** | **外层事务回滚 & 提交期延迟异常**：<br>1) 外层 `@Transactional` 调内层 `@OperationLog` 正常返回后外层抛异常回滚；<br>2) 单方法提交阶段触发 `TransactionSystemException` 回滚 | 业务表完全回滚 | `ROLLED_BACK` | 外层回滚 `error_type = 'OUTER_TX_ROLLED_BACK'`；提交期回滚捕获真实异常类名 |
| **C7** | **独立审计事务建连 & 提交双故障隔离**：<br>1) Mock `OperationLogWriter` 代理开启 `REQUIRES_NEW` 前抛 `CannotCreateTransactionException`；<br>2) `REQUIRES_NEW` 提交期抛 `TransactionSystemException` | 原业务成功返回或完整保留原业务异常 | 切面外层打 `Audit log writer failed` 日志 | `persistSafely` 外层 `try-catch` 彻底隔离两类审计事务故障 |

### 3.3 JUnit 5 测试骨架（`AuditTransactionIT`）

```java
@SpringBootTest
@ActiveProfiles("test")
class AuditTransactionIT {

    @Autowired private OperationLogMapper operationLogMapper;

    @Test
    void shouldRecordRolledBackOnCommitPhaseFailureAndIsolateWriterConnectionErrors() {
        // C6: 触发提交期异常（TransactionSystemException），验证 operation_log 记录 ROLLED_BACK
        // C7: 使 OperationLogWriter 在 REQUIRES_NEW 开启事务前抛出 CannotCreateTransactionException，
        //     验证已提交业务仍正常返回，且原业务异常不被覆盖
        // C5: 验证 JSON/Bearer JWT/裸JWT/手机号/身份证/Presigned URL/MultipartFile 摘要完全脱敏
    }
}
```

### 3.4 MySQL 核对 SQL 与结果记录表

```sql
SELECT id, actor_user_id, action, target_type, target_id, outcome, duration_ms, trace_id, error_type, summary, occurred_at
FROM operation_log
ORDER BY id DESC
LIMIT 20;
```

| 用例编号 | 业务表状态是否符合预期 | 审计 `outcome` 实测 | 脱敏 / 异常隔离是否通过 | 结论 |
|---|---|---|---|---|
| C1 ~ C4 | 正常提交保留、异常回滚 0 新增 | `C1/C3=SUCCESS`, `C2=ROLLED_BACK` | Mapper 异常由 `OperationLogWriter` 隔离 | 通过 |
| C5（增强脱敏） | 正常返回 | `SUCCESS` | 未列名字段不输出，JWT/URL/手机/身份证/密码均脱敏 | 通过 |
| C6（提交期回滚） | 外层与提交期均 0 新增 | `ROLLED_BACK` | `OUTER_TX_ROLLED_BACK` / `TransactionSystemException` | 通过 |
| C7（建连失败隔离） | 正常返回或保留原业务异常 | 打出隔离 ERROR 日志 | `OperationLogAspectIsolationTest` 实测通过 | 通过 |

---

## 4. 实验四（EXP-M4-04）：黄金种子数据统计 SQL 与手工核算对比实验（含越权拦截）

### 4.1 实验目的
1. **场景 A（9 大指标 + SLA 达标率 + 故障分布精确核对）**：构造覆盖全状态、跨轮返修、同 `request_id` 重试、物料部分退库的 8 单黄金模拟数据集，对比手算基准、直接 MySQL 聚合 SQL 与 `/api/statistics/overview` API 结果，验证偏差 = 0。
2. **场景 B（Fail-Closed 校区权限越权拦截）**：验证未绑定任何校区的 `LOGISTICS_ADMIN`（`allowedCampusIds = []`）或指定越界 `campusId` 查询时，绝不退化为全校数据可见。

### 4.2 黄金种子数据集设计（共 8 张模拟工单，均位于 `2026-12-01 ~ 2026-12-07`）

- **校区与分类设置**：
  - 校区 A（`campus_id = 1`）6 单；校区 B（`campus_id = 2`）2 单；校区 C（`campus_id = 3`）**0 单**（零分母边界）。
  - 故障类型：`Cat-1 水电` 4 单（`O1,O2,O5,O8`）；`Cat-2 空调` 3 单（`O3,O4,O7`）；`Cat-3 网络` 1 单（`O6`）。
  - 统一关联 `sla_rule version = 1`（`URGENT`: 15m/120m；`HIGH`: 60m/480m；`NORMAL`: 240m/2880m）。
- **工单明细（用于 SLA 达标率与 9 项指标全量精确手算）**：
  1. `O1`（校区 A / `Cat-1` / `HIGH` 60m,480m）：`COMPLETED`（1 轮通过）；`dispatch_record` 同 `request_id=R1` 尝试 2 次后 `ASSIGNED`（`AUTO`）；接单耗时 **10m（达标）**，维修耗时 **120m（达标）**；物料出库 `2 * 50.00 = 100.00`，退库 `0`；评价 `(5,5,5)` = 5.0 星。
  2. `O2`（校区 A / `Cat-1` / `HIGH` 60m,480m）：`COMPLETED`（第 1 轮返修，第 2 轮通过）；`request_id=R2`（`AUTO` 第 1 轮）、`request_id=R3`（`AUTO` 第 2 轮）；接单耗时 **20m（达标）**、**40m（达标）**；维修耗时 **60m（达标）**、**180m（达标）**；物料出库 `4 * 25.00`，退库 `1 * 25.00` → 净成本 `75.00`；评价 `(4,4,4)` = 4.0 星。
  3. `O3`（校区 A / `Cat-2` / `NORMAL` 240m,2880m）：`COMPLETED`（1 轮通过）；`MANUAL` 人工派单（不计自动派单分母）；接单耗时 **30m（达标）**；维修耗时 **100m（达标）**；未评价（不阻塞关闭）；无领料。
  4. `O4`（校区 A / `Cat-2` / `HIGH` 60m,480m）：`PROCESSING`（维修中）；`request_id=R4`（`AUTO`）`ASSIGNED`；接单耗时 **90m（超时，不达标）**；维修尚未结束（不计入已结束维修阶段）。
  5. `O5`（校区 A / `Cat-1` / `NORMAL`）：`CANCELLED`（不计完成率分母，无已结束派单/维修阶段）。
  6. `O6`（校区 A / `Cat-3` / `NORMAL`）：`REJECTED`（不计完成率分母）。
  7. `O7`（校区 B / `Cat-2` / `NORMAL`）：`TO_ASSIGN`；`request_id=R5`（`AUTO`）无候选失败 `NO_CANDIDATE`。
  8. `O8`（校区 B / `Cat-1` / `URGENT` 15m,120m）：`COMPLETED`（1 轮通过）；`request_id=R6`（`AUTO`）`ASSIGNED`；接单耗时 **15m（压线达标）**，维修耗时 **300m（超时，不达标）**；评价 `(3,3,3)` = 3.0 星。

### 4.3 手工算术基准值（全校区汇总基准，全部锁定无待定项）

| 指标 | 手工计算公式与推导 | 手工基准值 |
|---|---|---:|
| **报修总量** | `O1 ~ O8` 共 8 单 | `8` |
| **完成率** | `COMPLETED(O1,O2,O3,O8) = 4` ÷ 非取消/非驳回(`O1,O2,O3,O4,O7,O8 = 6`) | `66.67%` (`4/6`) |
| **故障类型分布** | `Cat-1 水电: 4 (50.00%)`；`Cat-2 空调: 3 (37.50%)`；`Cat-3 网络: 1 (12.50%)` | `4 / 3 / 1` |
| **自动派单成功率** | 成功 `request_id(R1,R2,R3,R4,R6 = 5)` ÷ 自动请求 `request_id(R1..R6 = 6)`（`R1` 重试去重计 1 次；`O3` 为 `MANUAL` 不计） | `83.33%` (`5/6`) |
| **平均接单耗时** | `(10 + 20 + 40 + 30 + 90 + 15) / 6` 已结束接单轮次 | `34.17 分钟` (`2050 秒`) |
| **平均维修耗时** | `(120 + 60 + 180 + 100 + 300) / 5` 已完工维修轮次（不含 `TO_ACCEPT`） | `152.00 分钟` (`9120 秒`) |
| **SLA 达标率** | 已结束接单阶段(6 个中 5 个达标，仅 `O4` 超时) + 已结束维修阶段(5 个中 4 个达标，仅 `O8` 超时) = `9 / 11` | `81.82%` (`9/11`) |
| **返修率** | 有 `passed=0` 的唯一工单(`O2 = 1`) ÷ 有验收记录的唯一工单(`O1,O2,O3,O8 = 4`) | `25.00%` (`1/4`) |
| **满意度（样本量）** | `(5.0 + 4.0 + 3.0) / 3`，样本量 `3` | `4.00 星` (`n=3`) |
| **材料净成本** | `100.00 + 75.00` | `175.00 元` |
| **校区 A 子集核对** | `LOGISTICS_ADMIN` 仅管辖校区 A（`O1~O6`）：总量 `6`、完成率 `75.00% (3/4)`、故障分布 `Cat-1:3 / Cat-2:2 / Cat-3:1`、返修率 `33.33% (1/3)`、满意度 `4.50 (n=2)`、材料成本 `175.00 元` | 按校区过滤子集验证 |
| **校区 C 零分母边界** | `campus_id = 3` 无工单 | 总量 `0`，比率类均返回 `null` |
| **Fail-Closed 越权边界** | `LOGISTICS_ADMIN` 传入 `allowedCampusIds = []` 查总览；或仅管辖校区 A 却请求 `campusId = 2` | 空集合查得 `0/null`（绝不返回 8 单）；越界返回 `403` |

### 4.4 实验对比记录（MySQL 8.0.44 实测）

| 指标 | 手工基准值 | MySQL 8.0.44 直接查询结果 | `AnalyticsMapperIT` (MySQL 8.0.44) | 偏差 |
|---|---:|---:|---:|---:|
| 报修总量 | `8` | `8` | `8` | `0` |
| 完成率 | `66.67%` | `66.67%` | `66.67%` | `0` |
| 故障类型分布 (`Cat-1/2/3`) | `4 / 3 / 1` | `4 / 3 / 1 (50/37.5/12.5%)` | `4 / 3 / 1 (50/37.5/12.5%)` | `0` |
| 自动派单成功率 | `83.33%` | `83.33%` | `83.33%` | `0` |
| 平均接单耗时 | `34.17 分钟` | `34.17` | `34.17` | `0` |
| 平均维修耗时 | `152.00 分钟` | `152.00` | `152.00` | `0` |
| SLA 达标率 | `81.82% (9/11)` | `81.82%` | `81.82%` | `0` |
| 返修率 | `25.00%` | `25.00%` | `25.00%` | `0` |
| 满意度（样本量） | `4.00 (n=3)` | `4.00 (n=3)` | `4.00 (n=3)` | `0` |
| 材料净成本 | `175.00 元` | `175.0000` | `175.00` | `0` |
| 校区 A 子集核对（单校区过滤） | `总量6 / 完成75% / 返修33.33% / 成本175` | `6 / 75.00%` | `6 / 75.00% / 33.33% / 175.00` | `0` |
| Fail-Closed 空集合 / 越界校区测试 | 0 泄漏 / `403` | — | `total=0, cost=0.00 / 403` | `0` |

---

## 5. 实验五（EXP-M4-05）：通知统一 `event_key` 去重与模拟停机水位线补扫恢复实验

### 5.1 实验目的
验证站内消息子系统在**实时事件与定时补扫并发/重叠**时不产生重复通知，且在定时任务**长时间停机（如 2 小时）后重启**时能够通过单调 `order_flow.id` 水位线自动追平全部遗漏消息。

### 5.2 实验步骤
1. **场景 A（统一 `event_key` 去重）**：
   - 执行一次验收提交（事务内调用 `notificationService.publish("order:301:v6:ACCEPT_RESULT", ...)` 并在 `AFTER_COMMIT` 写入 1 条通知）。
   - 紧接着手动触发 `OrderFlowNotificationCompensator.compensateMissedNotifications()` 扫描包含该 `order_flow(orderId=301, version=6, action=ACCEPT_RESULT)` 的批次。
   - 断言 `notification` 表中 `(event_key='order:301:v6:ACCEPT_RESULT', receiver_id=W1)` **仅有 1 条记录**。
2. **场景 B（模拟停机 2 小时重启恢复）**：
   - 在补偿器停止运行状态（不启动定时任务），用 M2 替身提供 10 条带历史时间戳的流转（模拟停机期间实时通知曾失败丢失）。
   - 重启 `OrderFlowNotificationCompensator`（首次初始化回溯 7 天水位线，按批大小推进 `stableFlowWatermark`）。
   - 再连续触发 2 次补偿扫库。
3. **场景 C（MVCC 迟提交事务空洞恢复）**：
   - 在 `T0` 时刻用 M2 替身模拟并发事务的可见顺序：先提供 `flow_id = 1002`，暂缓提供 `flow_id = 1001`。
   - 执行 `compensateMissedNotifications()`：因处于 30s 安全滞后窗口内，仅补发 `1002`，**`stableFlowWatermark` 不越过安全滞后门限**。
   - 提交 `flow_id = 1001`，通过 `MutableTestClock.advance(Duration.ofSeconds(35))` 后再次执行补偿器。
   - 断言 `1001` 与 `1002` 均已生成通知，且各自仅有 1 条（0 漏发、0 重复）。

### 5.3 实验结果记录（MySQL 8.0.44 + Stub 实测）

| 验证项 | 预期目标 | 实测结果 | 结论 |
|---|---|---|---|
| 场景 A：实时 `AFTER_COMMIT` + 补扫后同事件通知条数 | `1` 条（0 重复） | `1` 条（回滚事务 `0` 条） | 通过 |
| 场景 B：模拟停机 2 小时期间 10 条丢失流转重启补齐率 | `10 / 10 (100%)` | `10 / 10` | 通过 |
| 场景 B：补齐后再连续执行 2 次扫库新增重复条数 | `0` | `0`（总条数保持 `10`） | 通过 |
| 场景 C：MVCC 迟提交空洞（`1002` 先提交、`1001` 迟提交）补全率与重复数 | `1001/1002` 各 `1` 条，重复 `0` | `501/502` 各 `1` 条，水位线推进至 `1002` | 通过 |

---

## 6. 实验证据归档目录结构

```text
docs/experiments/M4/
├── README.md                                  # 本实验手册（含 MySQL 8.0.44 实测结果）
├── mysql8/
│   ├── 00_init_m4_mysql8_env.sql              # 隔离实验库 dhu_fix_m4_test 与前置表初始化
│   ├── 01_seed_m4_golden_data.sql             # EXP-M4-04 黄金种子数据集
│   ├── 02_verify_m4_mysql8_queries.sql        # MySQL 8 直接 SQL 核对脚本
│   ├── exp-m4-01.ps1 … exp-m4-05.ps1         # 五项独立实验入口
│   └── run_mysql8_experiments.ps1             # 初始化或串行运行五项实验
├── logs/
│   ├── mysql8/<run-id>/                       # 新版脚本的独立运行日志与 SQL 快照
│   ├── exp-m4-00-acceptance-transaction.log   # AcceptanceTransactionIT (MySQL 8.0.44)
│   ├── exp-m4-01-02-sla-idempotency-race.log  # SlaIdempotencyIT (MySQL 8.0.44)
│   ├── exp-m4-03-audit-order-masking.log      # AuditTransactionIT (MySQL 8.0.44)
│   ├── exp-m4-04-analytics-golden-failclosed.log # AnalyticsMapperIT (MySQL 8.0.44)
│   └── exp-m4-05-notification-watermark.log   # NotificationCompensationIT (MySQL 8.0.44)
└── sql-snapshots/
    └── exp-m4-04-golden-check.txt             # MySQL 8.0.44 黄金数据集直接 SQL 核对快照
```
