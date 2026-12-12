# B2：Spring AOP + JVM 单实例限流实现说明

## 交付内容

- `RateLimit`：限流注解，声明 key 参数、窗口秒数参数、最大次数参数。
- `RateLimitAspect`：Spring AOP 环绕切面，使用 `ConcurrentHashMap.compute` 对每个 key 原子更新滑动窗口。
- `JvmUrgeRateLimitGateway`：实现现有 `UrgeRateLimitGateway` SPI，并将现有催办限流调用接入 AOP。
- `RateLimitAspectTest`：覆盖首次放行、窗口内拒绝、窗口边界、用户/工单隔离、并发竞争、多次配额及 fail-closed 参数异常。

## 保持的业务契约

`UrgeServiceImpl` 不需要修改，仍在确认工单可催办且存在接收人后调用：

`checkAndConsume(userId, orderId, 1800, 1)`

因此限流 key 仍是 `userId + orderId`，每个用户对同一工单 30 分钟内最多成功消费一次配额。无接收人时不会消耗配额；限流拒绝返回 429；限流器异常 fail closed 返回 503。

M4 测试中的 `@Primary InMemoryUrgeRateLimitStub` 保持优先级，不会被生产适配器替换。

## 算法和限制

- 算法：滑动窗口；每个 key 保存窗口内的请求时间戳。
- 并发：同一 key 的状态更新在 `ConcurrentHashMap.compute` 内原子执行。
- 清理：每 256 次请求进行一次过期状态清理，避免长期不再访问的 key 无限积累。
- 2026-12-11 修复：周期清理按各 key 记录的保留窗口计算截止时间，不再用当前时间
  直接删除请求时间戳；不同 key 的窗口互不影响。同 key 的消费与清理均通过
  `compute` / `computeIfPresent` 原子执行。清理由每 256 次成功消费触发，非后台定时任务。
- 新增回归覆盖第 256 次消费触发清理后有效配额仍拒绝重复请求、过期 key 移除及
  不同窗口隔离、多次配额中过期与有效记录共存时只清理过期部分。
- 范围：仅当前 JVM / 单个应用实例；多实例部署时每个实例拥有独立计数，不等价于 Redis 分布式限流。
- 持久性：应用重启后计数清空。
- 本次不改 Redis、数据库、M2 派单锁、JWT 或催办业务流程。

## 验证步骤

在 IDEA Maven Execute Maven Goal 中，工作目录设为 `D:\DHU-FIX\backend`，先运行：

`-Dtest=RateLimitAspectTest test`

然后运行：

`-Dtest=NotificationCompensationIT test`

第二项用于确认 M4 测试的 `@Primary` 限流替身仍然工作。最后再运行全量 `Lifecycle -> test` 回归。

本补丁生成时未在用户项目环境运行 Maven；必须以用户 IDEA 的测试结果作为验收证据。

## 2026-12-11 清理缺陷修复验证

本次使用本机 JDK 17.0.20.1 和现有 Maven，在 backend 目录离线执行
`-Dmaven.repo.local=D:\maven-repository -o -Dtest=RateLimitAspectTest -Dsurefire.reportNameSuffix=b2-cleanup-20261211-r1 test`。
实际结果为 9 项通过，失败 0、错误 0、跳过 0，BUILD SUCCESS。
报告使用独立后缀 `b2-cleanup-20261211-r1`，不覆盖历史同名测试报告。
测试通过真实 Spring AOP 代理调用计数逻辑；只用可控 Clock 推进时间，未模拟核心限流器。
本次没有重新运行 NotificationCompensationIT 或全量测试，不将历史通过结果当作本次新结果。
