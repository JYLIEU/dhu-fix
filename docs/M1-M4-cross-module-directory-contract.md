# M1 与 M4 身份、校区和地点目录契约

2026-12-13，基于 `b9a8ae7` 工作区。M1-A/B/C/E 的正式接口和生产适配器已提供。部署时先准备授权表，再开放涉及校区权限的业务。此次没有在 MySQL 上执行迁移或填充授权。

## 1. M4 如何调用

在现有消费方注入 `com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway`。生产实现为 [M4IdentityDirectoryAdapter](../backend/src/main/java/com/dhu/fix/modules/system/service/impl/M4IdentityDirectoryAdapter.java)，由 M1 维护。M4 无需访问 M1 Mapper，也不要将测试配置的优先替身带入生产。

以下 Java 路径以 `backend/src/main/java/com/dhu/fix/modules/system/` 为基准，XML 以 `backend/src/main/resources/mapper/system/` 为基准。

| 能力 | M1 方法 | 实现及查询 |
|---|---|---|
| M1-A | `contracts/WorkerDirectoryService.java` 的 `OptionalLong findUserIdByWorkerId(long workerId)` | `service/impl/WorkerDirectoryServiceImpl.java`，`WorkerProfileMapper.xml#selectUserIdByWorkerId` |
| M1-B | `contracts/AdminScopeService.java` 的 `List<Long> listCampusIds(long userId)` | `service/impl/AdminScopeServiceImpl.java`，`AdminScopeMapper.xml#listCampusIds` |
| M1-C | `contracts/AdminScopeService.java` 的 `List<Long> listAdminUserIdsByCampus(long campusId)` | 同一实现，`AdminScopeMapper.xml#listAdminUserIdsByCampus` |
| M1-E | `contracts/DictionaryService.java` 的 `OptionalLong resolveCampusId(long locationId)` | `service/impl/DictionaryServiceImpl.java`，`DictionaryMapper.xml#findLocationNode` |

M4 网关的前三个方法同名同义。第四个方法保留现有 `long resolveCampusIdByLocationId(long locationId)`。无法解析时抛出 `BusinessException(409)`，调用方应停止选取接收人，不使用原地点编号或全校范围兜底。

### 业务调用约定

- 催办、返修、验收和超时通知使用工单快照中的维修档案 ID 查询 `worker_profile.user_id`。例如档案 101 对应账号 2001。档案不存在、输入非正或没有有效映射时返回空。停用和离岗不影响历史身份映射，发送资格应单独判断。
- 发给后勤管理员前先解析工单地点，再以根校区 ID 查询接收人。返回值是去重、升序的用户 ID。没有接收人时不得全校广播。
- 数据范围查询先判断可信 Actor 是否拥有 SYS_ADMIN。否则只有 LOGISTICS_ADMIN 能使用本人的实际授权，指定校区超出范围时拒绝，无筛选且范围为空时返回空结果。不能省略范围条件后执行全量查询。
- SYS_ADMIN 的全局管理、统计和审计能力来自角色。目录不为此生成虚拟授权记录。业务状态、验收本人等限制仍由对应业务模块执行。

## 2. 数据模型与管理 API

[01g_sys_user_campus.sql](../sql/migrations/01g_sys_user_campus.sql) 依赖 01_system 和 01b_dictionary。只创建 `sys_user_campus`，不修改 worker_profile，不初始化业务授权。

| 字段 | 含义 |
|---|---|
| `user_id BIGINT` | 后勤管理员的 sys_user.id |
| `campus_id BIGINT` | 根校区 campus_location.id |
| `created_by BIGINT` | 可信 SYS_ADMIN 的 sys_user.id |
| `created_at DATETIME(3)` | 注入 Clock 提供的创建时间，按 UTC 处理 |

联合主键为 `(user_id, campus_id)`，反查索引为 `(campus_id, user_id)`。三个 ID 均有外键。外键保证引用存在，根层级和启用状态由服务锁定校验及 INSERT SELECT 再次约束。两向有效查询都联查账号、角色和校区，排除停用、角色缺失和非根节点。管理列表保留原始关系以便撤销。停用或失去角色不会删除授权，恢复资格后原授权重新生效。需要永久撤权时调用 DELETE。

[AdminScopeController](../backend/src/main/java/com/dhu/fix/modules/system/controller/AdminScopeController.java) 通过 ActorAccessor 获取身份，[AdminScopeManagementService](../backend/src/main/java/com/dhu/fix/modules/system/service/AdminScopeManagementService.java) 再校验真实 SYS_ADMIN。三个接口均要求认证，普通后勤管理员不可管理本人或他人授权。未登录返回 401，权限不足返回 403。

| HTTP | 路径 | 语义 |
|---|---|---|
| GET | `/api/admin/campus-grants` | 可选查询参数 userId、campusId，默认全部。data 为 CampusGrant 数组，含 userId、campusId、createdBy、createdAt |
| PUT | `/api/admin/campus-grants/{userId}/{campusId}` | 无请求体。仅允许启用且具备 LOGISTICS_ADMIN 的账号及启用根校区。账号不存在 404，目标无效 400。重复请求保留原创建人和时间 |
| DELETE | `/api/admin/campus-grants/{userId}/{campusId}` | 无请求体。关系不存在仍成功。允许撤销已停用或失去角色的旧关系 |

写操作成功返回 HTTP 200 和统一 ApiResponse。创建人不从客户端绑定。授权事务按账号、角色、根校区、现有授权的顺序加锁，联合主键保证唯一性。撤销按复合键删除。

## 3. 历史地点与新建选择

01b_dictionary 现行约束只允许 1 校区、2 楼栋、3 末级地点。历史解析沿 parent_id 迭代向上，要求每次 level 减一，只有 level=1 且 parent_id 为空才返回根节点。非正 ID、缺行、断链、循环、跳级、异常根节点均返回 OptionalLong.empty()。不按启用状态过滤历史地点。

新工单仍调用 `DictionaryService.isValidLocation(long id)`，要求三级地点及其楼栋、根校区均启用。H2 额外构造四级、五级验证解析器，不改变 MySQL 层级约束。M4 查询通知接收人时仍要求根校区启用。

## 4. M1-D 现有公共能力

以下路径以 `backend/src/main/java/com/dhu/fix/` 为基准。

| 能力 | 源码和边界 |
|---|---|
| 身份 | `modules/system/contracts/IdentityService.java` 的 `Actor requireActor()`，`modules/system/service/impl/IdentityServiceImpl.java` 验证当前认证、账号状态、auth_version 并读取角色。Controller 复用 `common/actor/ActorAccessor.java` |
| Actor | `common/contract/Actor.java` 的 `Actor(Long userId, Set<String> roles, boolean system)`。不接受请求体提供的身份 |
| 限流 | `common/ratelimit/RateLimit.java`、`RateLimitAspect.java`。现有 `modules/notification/service/impl/JvmUrgeRateLimitGateway.java` 提供 `void checkAndConsume(long userId, long orderId, long windowSeconds, int maxCount)`，单 JVM 催办限流为 1800 秒 1 次，超限 429 |
| 异常 | `common/exception/GlobalExceptionHandler.java` 将 BusinessException 业务码转换为 HTTP 错误和 ApiResponse |
| traceId | `modules/audit/aspect/OperationLogAspect.java` 优先使用 MDC 的 traceId，否则为审计生成 UUID。尚未发现统一的请求级 MDC 写入与清理机制，不能保证全链路共享 traceId |
| 时间与事务 | `modules/dispatch/config/M2ClockConfig.java` 和 `modules/sla/config/M4ClockAndSchedulingConfig.java` 按缺失条件提供 UTC Clock。授权写操作复用 Spring 事务和 MyBatis 数据源 |
| 登录 | 仓库根目录下 `frontend/src/stores/auth.ts` 使用 Pinia 内存令牌，`frontend/src/router/authGuard.ts` 处理未登录跳转。页面刷新后重新登录 |

## 5. 测试与限制

新增 [CampusDirectoryIntegrationTest](../backend/src/test/java/com/dhu/fix/modules/system/CampusDirectoryIntegrationTest.java)，复用人员目录 H2 测试结构，单独加载 [m1-campus-scope-h2.sql](../backend/src/test/resources/m1-campus-scope-h2.sql)。测试专用数据不得导入正式数据库。

2026-12-13 使用 JDK 17 和 JUnit Platform 直接编译运行当前源码。新增 23 项、相关回归 143 项，共 166 项通过，失败、中止和跳过均为 0。测试覆盖生产网关注入、真实 Mapper 与 H2 SQL、事务及并发重复授权、双向过滤、历史层级及 MockMvc 权限。Controller 测试仅替换当前身份来源，未使用真实 JWT 请求链。

本轮未执行正式迁移、MySQL 联调、完整 Spring Boot 启动或 M4 业务端到端验收。部署后需验证管理授权、撤销和通知接收人，并确认统计与 SLA 空范围不会扩大权限。
