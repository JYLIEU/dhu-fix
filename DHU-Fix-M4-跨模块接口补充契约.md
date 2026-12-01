# DHU Fix｜M4 跨模块接口补充契约

> v1.0 · G1 小组评审稿 · 2026-11-30
>
> 发送对象：M1（系统架构与安全）、M2（工单与智能调度）、M3（维修与物料库存）
>
> 目的：仅补充总体方案第9.2节尚未列明、但 M4 详细设计及联调需要的接口和字段，不重新分工。以下签名为评审提案，确认后由所属成员提供；已有等价接口时直接复用，不重复开发。

## 1. 增量接口清单

| 编号 | 提供方 | 接口或协作事项 | 性质 | 最迟交付 |
|---|---|---|---|---|
| M1-A | M1 | `WorkerDirectoryService.findUserIdByWorkerId` | 新增方法 | G2 验收联调前 |
| M1-B | M1 | `AdminScopeService.listCampusIds` | 新增方法或等价 Actor 字段 | G2 基础统计联调前 |
| M1-C | M1 | `WorkerDirectoryService.listAdminUserIdsByCampus` | 新增方法 | G3 通知/SLA 联调前 |
| M1-D | M1 | `@RateLimit`、Clock、事务顺序、公共权限与前端壳 | 公共契约补充 | G1 定义；G2/G3 联调 |
| M2-A | M2 | `WorkOrderQueryService.findSlaCandidates` | 新增方法 | G3 SLA 联调前 |
| M2-B | M2 | `WorkOrderQueryService.findFlowIdWatermarkSince`、`listFlowsAfter` | 新增方法 | G3 通知联调前 |
| M2-C | M2 | `DispatchService.reassignExpired` 稳定命令标识与结果重放 | 已有接口增强（审查建议） | G3 SLA 联调前 |
| M2-D | M2 | `OrderSnapshot`、历史 SLA 快照、统计字段及前端插槽 | 已有契约补充 | G1 定义；G2/G3 联调 |
| M3-A | M3 | `MaintenanceQueryService.listRecords`、`InventoryQueryService.cost` | 已有接口及字段确认 | G2/G3 联调前 |
| M4-A | M4 | `EvaluationQueryService.workerQualitySummary` | M4 新增对外方法，供 M2 使用 | G1 定义；G3 联调前 |

G1 先冻结接口签名、DTO、枚举和字段，真实实现可按节点交付。无需等待其他成员完整开发；M4 可在 `src/test` 使用测试替身。

## 2. M1：身份、权限和公共基础服务

### M1-A 维修人员档案 ID 转用户 ID（新增）

在现有 `WorkerDirectoryService` 中新增：

```java
OptionalLong findUserIdByWorkerId(long workerId);
```

- 输入 `worker_profile.id`，返回对应 `worker_profile.user_id`（即 `sys_user.id`）；不存在返回 `OptionalLong.empty()`，禁止用 0 或 workerId 代替。
- 用途：验收、返修、催办及超时重派通知。历史停用档案仍需支持映射，接收通知资格按账号状态确定。
- 验收：workerId=101、userId=2001 时，通知必须发送给 2001；映射异常不能导致误发，M4 负责补偿处理。

### M1-B 后勤管理员校区数据权限（新增或等价能力）

```java
public interface AdminScopeService {
    List<Long> listCampusIds(long userId);
}
```

- 从服务端真实授权关系查询管理员管辖校区根节点 ID；无授权返回空集合，不能解释成全局权限。
- `SYS_ADMIN` 全局访问通过可信角色判断；`LOGISTICS_ADMIN` 只能访问实际授权校区。客户端 campusId 不代表授权。
- 如果 M1 的 Actor 已包含可信的 `allowedCampusIds`，可以复用，无须新建服务。校区下拉框优先复用现有字典 API。
- 验收：仅管辖 A 的管理员查 B 返回403；空权限集合不得返回全校统计。

### M1-C 查询校区后勤管理员（新增）

```java
// 按开发指南 G1-6 放在 WorkerDirectoryService；也可统一归入 AdminScopeService
List<Long> listAdminUserIdsByCampus(long campusId);
```

- 返回指定校区有后勤权限且启用的 `sys_user.id` 去重列表，无接收人返回空集合，不能回退为全校广播。
- 用于待审核、待派单、返修催办、超时告警和重派失败。M4 负责消息正文、去重与异常处理。
- 验收：校区 A 告警不发送给仅负责校区 B 的管理员。

### M1-D 公共契约补充

| 事项 | 需要 M1 确认的内容 |
|---|---|
| `@RateLimit` | 实际包名、属性及 SpEL 规则。M4 提案 `key`、`windowSeconds=1800`、`maxCount=1`，按认证用户 ID + 工单 ID 限流。若用 `#actor`，被切方法须有可信 Actor 参数或从安全上下文获取。明确固定窗口与真实30分钟冷却的区别，建议后者；超频429，Redis 不可用503。 |
| `IdentityService.requireActor()` | 已有接口，确认包路径与 `Actor(userId, roles, system)`；系统 Actor 只由服务端构造。 |
| 统一异常与追踪 | 统一 JSON、HTTP 400/401/403/404/409/429/503/500、MDC traceId 的写入和清理；429 建议提供 Retry-After 或剩余冷却时间。 |
| Clock 与事务 | 公共 UTC Clock Bean 只定义一次，明确 `TimeClockConfig` 归属；事务拦截器保持默认 `Ordered.LOWEST_PRECEDENCE` 或统一等价顺序，保证 M4 审计切面在事务外层。 |
| 校区与故障分类字段 | 确认 `campus_location(id,parent_id,level,name)`、根校区解析方式及 `fault_category(id,name)`。若含楼层等超过三级结构，不应固定两次 JOIN 猜测校区；建议冗余 campus_id 或明确层级查询。 |
| 前端公共壳 | M1 预留顶栏 `NotificationBell`、引入 M4 路由模块、共享登录身份/角色/校区范围和 Axios 错误处理。M4 自行实现消息组件，不改 M1 安全过滤器及登录壳。 |

## 3. M2：工单状态、调度及流转记录

### M2-A SLA 候选工单批量查询（新增）

在已有 `WorkOrderQueryService` 增加：

```java
List<SlaOrderCandidate> findSlaCandidates(
    String status, Instant deadlineBeforeOrNull, int page, int size);

public record SlaOrderCandidate(
    long orderId, long campusId, Long reporterId, Long workerId,
    String status, int repairRound, long version,
    Instant phaseStartedAt, Instant deadline
) {}
```

以上在开发指南原提案上补齐提醒及接收人所需字段。分页形式可采用 M2 已有规范，但需稳定排序、完整分页，不得永远只扫第一页。

| 状态 | 查询条件 | M4 处理 |
|---|---|---|
| `ASSIGNED` | deadline <= now | 接单超时，调用 M2 重派 |
| `PROCESSING` | deadline <= now | 维修超时，仅提醒 |
| `TO_ASSIGN` | phaseStartedAt 起每满4h，deadline 可空 | 提醒校区后勤管理员 |
| `TO_ACCEPT` | phaseStartedAt 起每满24h，deadline 可空 | 提醒报修人 |

- 若普通编辑也增加 version，请确认独立稳定 `phaseVersion`；周期提醒键应同时包含阶段标识和窗口序号。
- 确认首次派单前 repairRound 是否为0，若为0，M4 调整 `sla_event` 轮次约束（验收表仍≥1）。
- 只读接口仅供内部系统任务；M4 发出提醒前复核当前状态，M2 执行重派时最终校验版本和 deadline。
- 验收：临界时间正确、终态不返回、分页无遗漏、不会处理已进入下一阶段的旧事件。

### M2-B 工单流转补偿查询（新增）

```java
// 在现有 WorkOrderQueryService 增加
long findFlowIdWatermarkSince(Instant since);
List<OrderFlowView> listFlowsAfter(long scanFrom, int limit);

public record OrderFlowView(
    long id, long orderId, long version, int repairRound,
    String action, String fromStatus, String toStatus,
    Long actorUserId, Long oldWorkerId, Long newWorkerId,
    Instant occurredAt, String reason
) {}
```

- `findFlowIdWatermarkSince` 返回回溯起点之前的游标（可为0），不能跳过首条候选记录；`listFlowsAfter` 按 `id > scanFrom ORDER BY id ASC LIMIT ...` 分页读取已提交记录。若采用不保证此排序语义的 ID 策略，G1 另定扫描键。
- `order_flow` 与工单状态同一事务提交，保持 `(order_id,version)` 唯一、历史不覆盖。M2 提供足以恢复历史接收人的信息（必要时补充 reporterId、campusId 或接收人快照），避免用当前指派人员代替历史接收人。
- 统一流转通知事件键：`order:{orderId}:v{version}:{action}`。实时通知和补扫使用同一接收人规则、模板与事件键。M4 负责通知持久化及唯一键去重。
- **审查补充建议：**30秒滞后+最近50个 ID 回扫不能保证任意迟提交不漏发。保留上述接口，M4 可在约定数据保留范围内定期从起点完整分页复核，或由全组采用持久未投递事件方案。7天仅为首次加速回溯口径，不代表任意停机恢复保证；不引入 Kafka/RabbitMQ。
- 验收：实时+补扫不重复；停机2小时恢复；低 ID 迟提交超过30秒、超过50个后续 ID 仍可补齐。非 order_flow 产生的 SLA/催办通知由 M4 自身保证可靠性，不转嫁给 M2。

### M2-C 超时重派命令幂等与结果恢复（已有接口增强）

总体方案已有 `DispatchService.reassignExpired(long id,long expectedVersion,Actor actor)`。为处理“M2 已提交重派、M4 事件更新失败”的问题，建议增加稳定命令标识：

```java
DispatchResult reassignExpired(
    long orderId, long expectedVersion, String commandId, Actor actor);
```

- `commandId` 由 M4 使用稳定的 `sla_event.event_key`；重复调用同一命令必须返回首次已提交的结果（含 workerId、orderVersion），而不是先按旧版本返回冲突。M2 在业务事务内保存命令与结果，或提供等价的结果查询机制；两种方式选一，不重复建设。
- 同命令 ID 不同参数须拒绝。工单状态、容量、版本及流转记录仍由 M2 管理。

| outcome | 含义 |
|---|---|
| `ASSIGNED` | 成功分配（含结果重放）；M4 记录 REASSIGNED 并幂等通知 |
| `CONFLICT` / `ALREADY_ACCEPTED` | 其他操作实际已抢先成功；M4 记录 SKIPPED_CONFLICT |
| `MAX_RETRY_EXCEEDED` | 已达到权威重派上限；M4 记录 ESCALATED |
| `NO_CANDIDATE` | 无候选人，明确最终状态（建议 TO_ASSIGN）及容量释放规则；M4 通知管理员 |
| 瞬时异常 | M4 退避重试同一命令，不伪造结果 |

- 连续自动重派上限暂定2次，由 M2 在工单锁内唯一权威维护。正常接单、授权人工重新派单、正式返修后的重置规则在 G1 确认；建议沿用开发指南的三类重置提案。M4 不再独立计数阻断合法命令。M4 的事件失败重试上限3次与业务重派上限2次是不同概念。
- 验收：并发接单与重派只有一个合法结果；跨轮累计达到上限不得再次重派；M2 成功但 M4 落库失败后能够恢复原结果。

### M2-D 现有契约与历史统计字段补充

以下不另建重复服务：

| 事项 | 需要 M2 确认的内容 |
|---|---|
| `requireVisible` / `lockForBusiness` / `transition` | 原总体方案已列明，确认包路径、状态枚举、OrderSnapshot 字段、ACCEPT_RESULT/REQUEST_REWORK 动作。M2 状态写入与 M4 验收记录共享 MySQL 事务，使用 REQUIRED/MANDATORY，不独立提交。 |
| 完成后评价 | `COMPLETED` 后保留最终维修人员档案 ID，或提供等价查询；验收通过释放容量，但不能丢失被评价人员身份。 |
| 历史 SLA 快照（建议采用方案 A） | 在 `order_flow` 或等价阶段记录中保留阶段开始/结束时间、phase_deadline、规则版本、维修轮次及阶段类型。进入 ASSIGNED/PROCESSING 时保存快照，退出时可关联到历史阶段。不能用当前 repair_order.sla_rule_version 反推全部历史。未冻结前历史 SLA 指标暂不展示为有效数据。 |
| `repair_order` | 确认 `id,reporter_id,worker_id,category_id,location_id,priority,status,version,repair_round,phase_started_at,deadline,sla_rule_version,created_at`。 |
| `dispatch_record` | 确认 `order_id,request_id,outcome,dispatch_mode`；dispatch_mode 为新增或等价字段，区分 AUTO/MANUAL/CLAIM，不与算法 strategy 混用；自动派单成功率按唯一 request_id 去重。 |
| `order_flow` | 确认 `id,order_id,version,repair_round,action,occurred_at` 及历史阶段快照。 |
| 前端嵌入 | M2 工单详情页提供 M4 质量操作插槽，Props：`orderId,status,version,repairRound,reporterId,currentUserId,currentUserRoles`；M4 发出 `state-changed` 后 M2 刷新工单及流转历史。提供工单详情与人工调度路由供通知/SLA 跳转。若 BIGINT 超 JS 安全整数，统一使用字符串传输。 |

验收：M2 状态转换失败时验收记录同步回滚；不评价仍可完成；不同规则版本的历史 SLA 计算正确；前端依据真实新状态刷新可用操作。

## 4. M3：维修与库存（已有接口确认，无须新增业务接口）

总体方案已经列明以下查询方法，M4 直接复用：

```java
// MaintenanceQueryService
List<RepairRecordView> listRecords(long orderId, Actor actor);
// InventoryQueryService
BigDecimal cost(long orderId, Actor actor);
```

| 确认项 | M4 需要的内容 |
|---|---|
| `listRecords` | 返回 recordId、repairRound、workerId、progress、diagnosis、measures、startedAt、finishedAt；历史轮次保留，按轮次排序，服务端校验权限。维修前后照片优先复用原有工单附件接口。 |
| `cost` | BigDecimal 元，已出库历史金额减退库金额，未出库为零，不含人工费用及当前浮动单价。 |
| `repair_record` | id、order_id、repair_round、worker_id、started_at、finished_at；finished_at 为提交维修结果时间，不含待验收时间。 |
| `material_request` | id、repair_record_id、status；明确 ISSUED 与部分/全部退库后的状态口径，避免统计漏掉退库后的已出库单。 |
| `material_request_detail` | request_id、material_id、quantity、returned_qty、issue_unit_price；确认净用量及历史出库单价。 |
| `stock_record` | 如用于交叉核对，确认 material_id、request_detail_id、movement_type、quantity_delta、unit_price 的正负号及历史价格口径。 |

验收：多物料、部分/全部退库、未出库、多轮维修场景的统计成本与 M3 cost 一致。M4 只读统计，不写库存或维修表。

## 5. M4 向其他成员提供的新增契约

以下由 M4 自己实现，不转嫁给其他成员：

```java
// EvaluationQueryService 原 workerQuality(long) 保留
WorkerQualitySummary workerQualitySummary(long workerId);

public record WorkerQualitySummary(
    OptionalInt qualityScore, long validEvaluationCount
) {}
```

- 质量分为五星制有效评价均分×20并取整，实际有效范围20–100；无评价返回 empty、样本量0，由 M2 暂按80分处理；低样本平滑规则 G1 确认。M4 不决定派单权重。
- 已有 `SlaRuleService.resolve`、`NotificationService.publish` 保留，M4 提前提供最小实现供 M2 及 P0 验收联调，不等全部 P1 页面完成。
- `@OperationLog`、`@PerformanceMonitor` 由 M4 定义，各成员自行接入关键业务方法。未读数量 API、未评价 `200 + null` 响应由 M4 实现，M1/M2 仅负责宿主页面对接。

## 6. 全组共同确认的规范（不是新增接口）

| 事项 | 建议 |
|---|---|
| 公共类型 | Actor、OrderSnapshot、TransitionCommand、DispatchResult、OrderAction 的包路径与字段统一。新增 DTO 放接口所有者的 contracts，禁止复制同名不同结构。 |
| 主键与外键 | M4 SQL 暂定 BIGINT AUTO_INCREMENT、跨模块逻辑外键、operation_log.target_id VARCHAR(64)，G1 确认最终规范。 |
| 时间与统计 | MySQL UTC、前端 Asia/Shanghai；看板按工单创建时间筛选，工单/轮次/调度请求分别统计。 |
| 权限 | SYS_ADMIN 修改全局 SLA 及查看全局审计；LOGISTICS_ADMIN 只读 SLA 规则、仅本校区统计/异常工单。 |
| 模块边界 | M4 仅写自身业务表；跨模块只读聚合与约定补查允许；状态写入走 M2，库存走 M3，认证走 M1。新增技术表需共同评审。 |
| 接口形式 | 模块化单体内部 Java Service，不额外建设 HTTP RPC/微服务；测试替身只在 src/test，正式运行使用真实 Bean。 |

## 7. G1 确认记录（请组员反馈）

| 负责人 | 请确认 | 状态 |
|---|---|---|
| M1 | M1-A/B/C 方法或等价实现；M1-D 公共规范、校区及前端壳 | 待确认 |
| M2 | M2-A/B 查询 DTO 与分页；M2-C 幂等命令及重派上限；M2-D 历史 SLA 快照、状态及页面插槽 | 待确认 |
| M3 | M3-A 已有方法、字段及材料净成本口径 | 待确认 |
| M4 | 质量摘要、SLA/通知/审计接口、测试及联调适配 | 待确认 |
| 全员 | 主键、包路径、权限、时间、事务规范 | 待确认 |

请各成员回复：**同意 / 已有等价实现（附文件路径和签名）/ 建议修改（附替代方案与理由）**。G1 确认接口定义；实现后提供实际文件、必要 SQL 和测试证据。未确认前不擅自修改其他成员代码或执行全组数据库迁移。

## 8. 依据及边界说明

- 总体方案：《DHU-Fix-系统设计与四人开发分工.md》第8、9.1–9.4、10.3节（此前对话中生成的原始文档内容）。
- 最新 `m4-development-guide(1).md` v1.1-g1.1-draft：第4.1–4.3、5.1–5.5、6.6、7.3、9.1节 G1-1 至 G1-11。
- `README(2).md`：五项实验；`04_quality(1).sql`：六张表及约束。
- 稳定 commandId、完整补扫/历史接收人恢复、阶段版本与提醒窗口区分、ID 精度处理等为本轮根据先前审查整理的建议，不是已批准的新契约。签名中的返回类型和 DTO 补充字段亦待确认。没有检查其他成员实际源码或运行测试，不宣称接口已经实现。评审后同步更新总体契约及 M4 开发指南。
