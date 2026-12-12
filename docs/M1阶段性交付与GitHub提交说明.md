# M1 阶段性交付与 GitHub 提交说明

核对日期：2026-12-10。项目：DHU Fix 校园智能报修与工单协同管理系统。负责人范围：M1 系统架构、安全与基础服务。当前分支：`feature/m1-stage-delivery`；已推送阶段提交 `c44f4727d47de554afed973f6e0f2239190f8dfb`。本次 B1 替换基于该提交及 ZIP 中保留的 A1/A2/A4 未提交修改开展；本文件更新不代表 B1 已提交。

本文是当前状态入口；历史按时间的过程记录见[交付记录](m1-delivery-record.md)。`c44f472` 为已推送阶段提交；A1/A2/A4 的本地修改仍未提交，`frontend/package.json` 的既有本地差异仍不纳入本次文件服务替换。B1 本次仅修改上传存储相关代码、配置、测试和文档，不暂存、提交或推送。ZIP 归档曾将部分文本文件换行转换为 CRLF，交付时按 Git 基线恢复文本换行，仅以实际内容差异为准。

## 1. 交付结论与证据等级

交付为“部分模块独立完成、部分基础能力可联调”，不是 M1-01 至 M1-07 全量完成。正式依据为[总体契约](../DHU-Fix-系统设计与四人开发分工.md)§5、§9及[M4补充评审稿](../DHU-Fix-M4-跨模块接口补充契约.md)；后者第7节仍为待确认，不将评审提案当成冻结接口。

| 模块 | 代码状态 | 自动化证据 | 真实环境 / 浏览器证据 | 尚缺能力 |
|---|---|---|---|---|
| M1-01 | 工程基础及健康检查已实现 | HealthInfrastructure 9、StartupFailure 4、StartupIntegration 1，2026-12-07报告均0失败/错误/跳过 | 历史真实MySQL连接、后端启动、匿名Liveness/Readiness 200 | 全系统环境编排和真实部署验证；不重复建设健康检查 |
| M1-02 | 核心认证、注册、改密及账号级退出已实现，整体部分完成 | AuthIntegration 20（12-08），JWT Filter 26、Token 1（12-07），均通过 | 既有数据库BCrypt登录、JWT/Bearer、真实/me和SYS_ADMIN及403浏览器证据 | 用户/角色管理接口、注册边界、TTL响应一致性；不等于Refresh生命周期 |
| M1-03 | 已完成约定的独立维护能力 | 独立验收198项H2；最新Catalog增3项后，现有相关8类报告为201项，不是本次重跑 | 隔离MySQL19项、最终CRUD及删除/重复删除404浏览器验收 | G1增量身份/校区范围及消费者联调；最新整合页面仍需手动复验 |
| M1-04 | 已切换为 LocalDisk 本地私有磁盘适配器；图片验证、元数据及补偿保留，整体部分完成 | 历史 MinIO 方案48项不作为本次本地适配器测试证据；新增本地存储专项测试，尚待本机 Maven 运行 | 尚未完成用户 Windows 目录 ACL、真实本地上传和文件 MySQL 事务手动验收 | 完整生产FileStorageService Bean、绑定/解绑、业务授权读取、清理及多实例共享存储 |
| M1-05 | 统一响应、MVC/Security异常、Axios及认证前端已实现，整体部分完成 | GlobalExceptionHandler 43（12-08）；上一开发批次8文件129个不同前端用例通过 | 既有登录、个人、安全、目录及部分页面渲染证据；最新导航/Tab未宣称通过浏览器验收 | traceId全链路、共享前端壳规范、前端未知路由兜底 |
| M1-06 | 未实现 | 无Redis/Refresh/Lua/AOP生产实现验证 | 无真实Redis验收 | 缓存与失效、刷新轮换、单设备/单Token撤销、限流及持久化登录安全设计 |
| M1-07 | 图片安全处理、纯内存缩略图及OpenAPI已实现，整体部分完成 | Thumbnail 24、图片18；OpenApi开启/关闭各1，12-07通过 | 历史Swagger临时开启、恢复默认关闭及健康200验收 | 缩略图持久化/授权、未绑定清理、Docker Compose及真实部署 |

证据路径：`backend/target/surefire-reports/TEST-*.xml`及对应txt是当前机器的已有运行产物，已忽略，不应为了提交混入源码。表中日期按报告文件时间核对，XML未提供统一timestamp，不能解释成同一次完整套件。原始验收文档必须保留，避免仅有未提交的本机target证据。

上一开发批次：后端十类207项通过后，Catalog由24增至27并重跑，去重210项通过（201项目录+9项文件控制/配置），失败/错误/跳过0；日志 `backend/target/m1-main-navigation-tests.log` 与 `m1-parent-enabled-tests.log`。最终Catalog报告时间12-08 14:15:09。前端129项为 locationPresentation7、locationParents7、accountMenu8、m1Endpoints13、http33、authGuard32、auth Store17、m1Pages12，来自分批定向运行。此前compile/test-compile、typecheck/build均通过，构建有既有chunk体积告警。本次没有重跑，亦不把历史测试数相加成全项目通过数。

## 2. 已实现范围及明确边界

### M1-01 工程、数据库及健康

- Spring Boot 3.3.4、JDK17、MyBatis-Plus3.5.7，Mapper XML真实SQL；使用现有Hikari数据源和Spring事务，不另建连接池。
- `health/DatabaseHealthProbe.isReady()`借池连接做JDBC `isValid(2)`，无业务写入；`DatabaseStartupCheck`失败时阻止正常完成启动，不伪装依赖正常。
- 匿名 `GET /api/health/liveness`检查应用存活，与数据库独立；`GET /api/health/readiness`结合应用就绪及数据库连接，返回200/503、必要status，不泄露连接信息。
- JWT缺失/过短在构造时明确失败；数据库错误与配置错误不能靠关闭检查掩盖。没有Actuator依赖，健康为现有Controller实现。
- [开发部署说明](development-and-deployment.md)记录启动、环境变量及人工迁移核对；Swagger `API_DOCS_ENABLED=false`默认关闭。没有一键完整环境编排。

### M1-02 认证、账号安全和前端身份

- 登录为数据库查询与BCrypt matches，签发含subject/userId和auth_version的JWT；Filter校验签名、issuer、有效期、用户存在/启用及版本，GrantedAuthority和Actor.roles来自数据库。
- 已排除默认内存用户自动配置；没有额外启用表单/Basic链路。生产使用IdentityServiceImpl；DevActorProvider保留、默认关闭，不允许在生产开启造成第二身份实现。
- `POST /api/auth/register`仅分配REPORTER；`POST /api/auth/login`返回accessToken/expiresInSeconds；`GET /api/auth/me`返回userId、username、displayName、roles。不接受前端伪造Actor。
- `PUT /api/users/me/password`从SecurityContext确定本人、校验原BCrypt、新密码后同事务更新哈希和auth_version；`POST /api/auth/logout`同事务递增版本。先锁已有档案再锁账号，旧Token失效，退出影响该用户既有会话，不是单Token撤销。
- 前端Pinia纯内存Token；登录后/me成功才建立完整身份；刷新/关闭后重新登录。登录、注册、个人信息和账号安全页面均调用真实接口。无资料编辑接口，不显示假保存。
- 未实现用户/角色管理HTTP、Refresh Token和持久化登录。已有Mapper并不代表角色管理业务入口已交付；未来禁用/角色变更必须同步遵守档案锁及auth_version协议。

### M1-03 字典与人员目录（已独立交付）

- 位置固定三级：校区、楼栋、末级报修地点；末级包含房间/公共区域。有效报修位置必须目标及整条祖先链ENABLED、层级正确、根无父级。故障类别存在且ENABLED才有效。
- 查询、详情、批量、分页、创建、改名、启停已实现；名称去首尾空格、1至64字符，故障类别全局重名禁止，位置同父重名禁止，停用项参与重名。创建默认ENABLED、验证父级层级及启用状态；改名不改变ID/父级/层级/状态。
- 字典创建和改名共用SERIALIZABLE、全范围SELECT FOR UPDATE及同事务检查/写入；MySQL1213最多5次完整事务重试，不用Java synchronized替代。此协议不能保护绕过它的外部写入；没有宣称数据库已有名称唯一索引。未实施自定义排序。
- 维修档案关联已有启用且具有数据库WORKER角色的账号，user_id唯一；档案ID数据库生成，显式capacity、active_count=0、on_duty=false、可空base_location_id，不创建账号或自动授权。
- 目录查询、在岗/容量、有效二级楼栋基准修改/清空、技能0至100查询/添加/修改/删除、三级有效服务区域查询/添加/删除均已交付；维护先锁档案，不修改负载或账号关联。
- 候选筛选复验账号启用、WORKER、在岗、技能、区域及容量；校区/楼栋/末级覆盖语义保留，多区域去重，distanceMeters=null，qualityScore按原契约中性80，由M2补充M4质量数据。
- 容量预留/释放MANDATORY，工单→档案锁序，多档案升序，条件UPDATE、防超载/负数、调用方失败整事务回滚；M2负责同工单重复释放防护。
- 本地历史验收原件保留，不纳入本次Git提交；198项H2、19项隔离MySQL（8.0.44/InnoDB/REPEATABLE-READ），以及真实浏览器CRUD、技能/区域删除成功、旧页面重复删除404和最终两条测试关联为0的摘要见本文§5.4。此前允许的测试数据操作不等于本轮授权操作正式库。
- 最新前端为三个Tab：**位置字典 / 故障类别 / 维修人员目录**；不是三个独立校区/楼栋/末级Tab。位置Tab内有创建校区、创建楼栋、创建报修地点三个入口及级联选择；展示上级名称、状态、异常提示，不修复历史数据。
- 系统首页沿用M3Layout，仅追加左侧一级“基础服务”，保留四项业务菜单；M1内部个人信息、账号安全、SYS_ADMIN目录，支持返回原业务工作台。不是顶部链接或第二首页。
- 最新整合页面的技能、区域手动复验仍需启用WORKER账号及对应隔离档案。原验收保留的数据是历史事实，本轮未连接数据库，不能断言当前仍可用；缺数据不撤销此前独立验收结论，也不能伪造本轮通过。

### M1-04 文件基础与接口交付状态

- 当前唯一生产存储适配器为 `LocalDiskObjectStorageClient`：根目录由 `FILE_STORAGE_ROOT` 配置，默认 `./var/private-files`，位于Web静态资源目录之外；随机对象键严格限制为 `uploads/{64位小写十六进制}.{jpg|png}`。
- 写入采用同目录临时文件与原子移动；读取使用不跟随符号链接的文件通道；POSIX环境限制目录0700/文件0600，Windows需部署者限制目录ACL。当前面向单实例，不保证多节点共享。
- MinIO SDK依赖、配置类、适配器和专用测试已从当前源码删除；不再需要 `MINIO_*` 环境变量或外部对象存储服务。
- FileUploadService禁止已有事务；FileMetadataWriter独立REQUIRES_NEW，元数据提交成功再返回；失败按随机Key补偿删除，补偿再失败留ERROR追踪事件，不等于自动清理。
- `ReadableObjectStorageClient` 通过本地适配器提供私有文件流读取，不是业务授权Service；不能只凭fileId生成私有文件访问URL。
- `FILE_STORAGE_ENABLED=false`默认关闭时控制器不注册，已登录上传得到404属于预期关闭行为；匿名仍可能先被Security401拦截。启用后使用本地私有目录，不依赖外部对象存储。
- 前端选图和ObjectURL预览是本地行为；`/files/upload`仅是SYS_ADMIN测试页次级入口，上传API并未被改成管理员专用。没有真实上传成功验收。
- **完整生产FileStorageService Bean、业务授权读取、绑定/解绑、自动清理、缩略图对象持久化及授权访问仍缺失**。M2/M3暂不能把接口声明当成可注入的完整实现。
- 详见必须保留的[文件集成指南](M1-file-service-integration-guide.md)。不公开磁盘路径，不虚构完整生产 `FileStorageService` Bean、绑定、授权读取或自动清理已完成。

### M1-05 响应、异常、HTTP及前端壳

- `ApiResponse<T>(int code,String message,T data)`、`PageResult<T>(List<T> records,long total,long page,long size)`；成功code200，成功null、二进制下载保留既有语义。
- MVC参数/JSON/未知资源/方法及媒体类型等异常明确映射；BusinessException非法code回退HTTP及body500；不把所有IllegalArgumentException变400或数据库错误变503。
- Security EntryPoint401、DeniedHandler403；JWT查询DataAccessException503、其他真实服务器异常500，不把基础设施故障误判凭证401；未知异常不返回SQL/堆栈。
- 唯一Axios `api/http.ts`统一注入Bearer、data解包，安全解析JSON Blob错误并保留AxiosError和response上下文，非JSON Blob安全失败；403/409/429/500/503不误清登录态。并发401去重，旧会话401不能清新会话。
- 目前前端能提取已有错误body里的traceId，但服务端没有统一生成、可信头校验、请求级Filter、MDC写入/清理及统一响应头传播；这不等于traceId全链路完成。
- 主菜单及角色守卫保留M4 meta.roles，M3不额外加角色限制；其他成员页面菜单隐藏、重复提示及完整共享壳仍由所属成员/G1共同处理。

### M1-06 安全生命周期（未实现）

未见Redis依赖、客户端、字典缓存/失效、Refresh签发存储/刷新/轮换/重复使用检测、单设备/单Token撤销、Redis Lua或AOP限流生产实现。M4的限流SPI和src/test替身不是M1实现。M1-02账号级auth_version撤销不算本模块完成。

**必须保留最终待办**：待Refresh生命周期、轮换、撤销和安全传输完成后，重新设计持久化登录体验，评估HttpOnly、Secure、SameSite Cookie等方案，不提前冻结技术；补充刷新、关闭重开、退出、Token过期/撤销及账号禁用测试。当前仍仅Pinia内存，不改变存储。

### M1-07 图片与交付设施

JDK ImageIO/Graphics2D安全重编码、去EXIF、1600px及纯内存默认320px缩略图已实现；不裁剪、不放大小图，JPEG RGB/PNG ARGB，解码前像素检查，无缩略图HTTP/元数据/对象写入。

SpringDoc2.6.0自动扫描启用Controller，Bearer JWT方案，公共健康/注册/登录匿名标记，默认关闭、UI不持久保存授权。历史开启/恢复关闭及53操作/46路径是当时快照，不是当前恒定数量；本轮未运行应用重扫。缩略图持久化、未绑定清理、完整Docker Compose及真实部署待完成。

## 3. A / B / C 后续任务

本节A/B/C是任务规划，**不同于补充契约M1-A/B/C编号**。本次仅盘点，不实施。

### A：M1可独立推进（需另批授权）

| 目标 | 现场状态和依据 | 涉及模块 | 新DDL | 其他成员确认 | 优先级 |
|---|---|---|---|---|---|
| 注册服务端边界 | RegisterRequest只有NotBlank、密码最小8；未约束username64/displayName100及密码UTF-8≤72。前端校验不能替代后端；改密已有72字节校验，不重复开发 | M1-02 DTO/AuthController及测试 | 否 | 不需跨模块接口；保持现有请求结构 | P1 |
| 登录有效期一致性 | AuthController构造LoginTokenVO时写死900；JwtTokenService从JWT_ACCESS_TTL_SECONDS读取。配置改动后可能不一致 | M1-02及测试 | 否 | 不改VO字段 | P1 |
| Token配置边界核验 | 现有构造校验密钥长度；ttlSeconds仅long注入，未见正数/溢出上限校验，登记定向测试和校验 | M1-02安全配置 | 否 | 无跨成员依赖 | P2 |
| 前端未知路由兜底 | router/index.ts只聚合路由，未见catch-all；已登录错误地址可能空白 | M1-05公共路由/页及测试 | 否 | 修改共享路由前列出影响，保留业务路由 | P2 |
| 用户/角色管理范围评估 | 总体契约有/admin/users、/admin/roles，但当前未实现；不是人员档案搜索接口的缺陷 | M1-02安全管理 | 评估后确定，不能擅增表 | 管理操作范围及并发/撤销规则需用户明确批准 | P2 |
| 提交前SQL检查 | 01_system.sql尾部USE dhu_fix仍在，见§5.5；package.json已由用户决定排除，不再是待确认项 | M1交付 | 不新增 | 仅移除USE语句须另行批准，本轮未改SQL | P1 |

已排除的伪待办：当前 `LocalDiskStorageConfig` 条件启用时注册5MiB文件/6MiB请求MultipartConfigElement，与5MiB业务限制一致；无需再“补缺失multipart配置”。用户Windows目录ACL和真实文件系统写入属于B类验证。

### B：环境、服务与测试资源

| 任务 | 依赖 / 当前证据 | 执行边界 |
|---|---|---|
| 本地私有目录、上传/读取底层与故障补偿 | 本地适配器代码及专项测试已写入，尚未运行Maven和用户Windows目录验收 | 不公开静态目录；Windows ACL须由部署者限制；单实例，不等于多节点共享 |
| 文件元数据MySQL事务验证 | H2提交补偿不证明真实MySQL网络/提交未知结果 | 隔离库及显式授权，不用正式库 |
| Redis环境与连接策略 | 当前无现成项目Redis接入证据 | 不安装/启动服务；环境准备后另批实施M1-06 |
| Docker Compose及真实部署 | 未见Compose/Dockerfile；环境编排文件设计可独立准备，运行验收需授权基础设施 | 不在本轮安装Docker/WSL或启动依赖 |
| 最新整合页面/多尺寸复验 | 最新左栏、Tab及长文本需浏览器；技能/区域需合法WORKER与档案 | 测试环境负责人/小组准备授权隔离数据；不归责M3，不自动给SYS_ADMIN/现有账号授WORKER |
| 真实MySQL新增父级停用校验复验 | 最新3用例为H2，早前MySQL19不包含此次增量 | 原字典事务协议保留，不能将旧MySQL报告冒充新校验真库验收 |

### C：其他成员和G1

| 契约编号 / 依赖 | 精确提案 / 当前等价情况 | 为什么阻塞 / 需要谁提供 |
|---|---|---|
| M1-A | `OptionalLong findUserIdByWorkerId(long workerId)`：WorkerDirectoryService尚无；管理员Worker DTO虽含userId，但权限、历史停用查询和返回语义不等价 | G1冻结包路径/缺失语义；M4需通知真实账号，不可用workerId代替userId |
| M1-B | `AdminScopeService`中的`List<Long> listCampusIds(long userId)`：无M1真实授权查询；Actor仍仅3字段 | G1确认管理员校区授权数据来源/权限/必要DDL，空集合不是全局权限 |
| M1-C | `List<Long> listAdminUserIdsByCampus(long campusId)`：M1未实现 | G1冻结有效管理员/去重/空列表语义及授权源，M4通知不可回退全校广播 |
| M1-D | RateLimit包/属性/SpEL/失败行为、Clock、审计事务顺序、公共权限与前端壳、traceId | 当前已有M4ClockAndSchedulingConfig的UTC Clock，不重复Bean；M4审计外层顺序及全局公共规范需联合冻结 |
| M2附件绑定/解绑及查询 | WorkOrderAttachmentService只声明attach；当前没有真实生产实现及完整归属可见性闭环 | M2提供fileId→工单/用途/轮次/可见性查询及真实attach；解绑签名未冻结，不自行发明 |
| M2/G1文件状态、补偿与清理协议 | 初始UNBOUND已落库，后续状态/过期/绑定并发协议未冻结 | 确认同DB事务、锁序及清理竞争后才能实现生产绑定/删除，不反写M2表 |
| M4/G1追踪与日志 | 统一生成/可信请求头/MDC/清理/响应及前端关联缺失 | 不能仅在Controller加traceId，需覆盖Security Filter401/403/503；协议先确认 |
| M3/M4消费者联调 | 身份基础已接入ActorAccessor；目录管理是SYS_ADMIN接口，不等价普通维修人员自查/校区管理员授权 | 对新增需求走所属成员/G1，不为了联调绕过权限或直接跨Mapper |

M4目前的 `modules/notification/spi/IdentityDirectoryGateway.java`已声明映射、校区范围、管理员查询，但生产源码未找到实现；仅 `src/test/.../TestIdentityStub.java`实现。它是消费方端口，不是M1-A/B/C已经交付。其默认resolveCampusIdByLocationId透传也不能证明真实根校区解析；本次仅记录，不修改M4。

## 4. 可直接交付给成员的公共能力

以下均从源码提取。Service跨模块协作不应改为直接调用Mapper，也不新增HTTP RPC体系。路径均相对仓库根目录。

| 消费方 | 能力 / 精确签名 | 代码路径 | 当前状态及注意事项 |
|---|---|---|---|
| 全员 | `Actor requireActor()`，IdentityService extends CurrentActorProvider | backend/src/main/java/com/dhu/fix/modules/system/contracts/IdentityService.java；common/contract/CurrentActorProvider.java；实现service/impl/IdentityServiceImpl.java | 已实现；M3/M4 Controller已有ActorAccessor消费链；M2真实联调未见证据。只读可信SecurityContext与数据库，不反序列化客户端Actor |
| 全员 | `Actor(Long userId, Set<String> roles, boolean system)` | backend/src/main/java/com/dhu/fix/common/contract/Actor.java | 已提供；system=true仅服务端，HTTP不能自带；无allowedCampusIds字段 |
| M2 | `boolean isValidLocation(long id)` | backend/src/main/java/com/dhu/fix/modules/system/contracts/DictionaryService.java；实现service/impl/DictionaryServiceImpl.java，mapper/DictionaryMapper.java及resources/mapper/system/DictionaryMapper.xml | 已实现，待M2消费者联调；仅启用三级完整链有效，不接受校区/楼栋直接报修 |
| M2 | `boolean isActiveCategory(long id)` | 同上DictionaryService/Impl/XML | 已实现，待M2联调；不存在/停用false，数据库故障不是false资格结果 |
| M2 | `List<WorkerCandidate> findEligible(long categoryId,long locationId)` | backend/src/main/java/com/dhu/fix/modules/system/contracts/WorkerDirectoryService.java；实现service/impl/WorkerDirectoryServiceImpl.java；mapper/WorkerProfileMapper.java及XML | 已实现，待M2联调；候选只是查询快照，不等于已预留 |
| M2 | `boolean lockAndReserve(long workerId,long categoryId,long locationId)` | 同上WorkerDirectoryService/Impl/Mapper | 已实现，待M2联调；MANDATORY，先工单锁，再档案锁，锁后复验；无资格/无容量false，异常不伪装false |
| M2 | `void release(long workerId)` | 同上WorkerDirectoryService/Impl/Mapper | 已实现，待M2联调；MANDATORY，零负载/不存在409；M2工单锁内防同单重复释放，业务失败整事务回滚 |
| M3 / M4管理端 | `PageResult<CatalogModels.Worker> list(Long id,String keyword,String status,Boolean onDuty,Long baseLocationId,int page,int size,Actor actor)` | backend/src/main/java/com/dhu/fix/modules/system/service/WorkerManagementService.java；controller/WorkerDirectoryController.java；mapper/CatalogMapper.java及XML | 真实数据库目录已提供，SYS_ADMIN；HTTP GET /api/admin/workers，参数名workerId；不是普通WORKER列表接口。返回workerId和userId分别独立，无password_hash。未见M3/M4业务直接调用该Service证据，待消费者联调 |
| M4 | 管理读模型 `CatalogModels.Worker(long workerId,long userId,String username,String displayName,String status,boolean workerRole,Long baseLocationId,String baseLocationName,Long campusId,boolean onDuty,int capacity,int activeCount)` | backend/src/main/java/com/dhu/fix/modules/system/dto/CatalogModels.java | 已提供管理信息，不能替代M1-A历史映射/校区授权，未冻结的接口不混入完成表 |
| 全员前端 | GET /api/dictionaries/{type}；GET /api/dictionaries/{type}/{id}；GET /api/dictionaries?types=… | backend/src/main/java/com/dhu/fix/modules/system/controller/DictionaryController.java；frontend/src/api/system.ts | 已提供；type仅locations/fault-types，size≤100，page≥1；需登录。活跃列表仍须最终报修校验，不以UI下拉代替Service |
| 全员 | `ApiResponse<T>(int code,String message,T data)`；`PageResult<T>(List<T> records,long total,long page,long size)` | backend/src/main/java/com/dhu/fix/common/result/ApiResponse.java、PageResult.java；exception/GlobalExceptionHandler.java | 已实现，多模块已使用；错误HTTP与code一致；成功null及文件下载保持原语义；traceId暂缺 |
| 全员前端 | `request<T>(config: AuthRequestConfig): Promise<T>`；默认导出http实例 | frontend/src/api/http.ts | 唯一axios.create，M3/M4 API已有导入消费；自动data解包/原AxiosError/Blob兼容；认证回调由main注册，Token不持久化 |
| M2 / M3上传前端 | `uploadImage(file: File): Promise<FileInfo>` | frontend/src/api/files.ts；HTTP POST /api/files/upload | 已提供函数和条件启用HTTP，待环境及消费者真实联调；模块关闭404；不能据此声称完整FileStorageService Bean/绑定授权已可用 |

WorkerCandidate字段精确为 `(long workerId,long userId,int capacity,int activeCount,Integer distanceMeters,int proficiency,int qualityScore,Instant lastAssignedAt)`。没有完整生产FileStorageService实现，故不将其三个冻结声明列为已完成Service。其签名和后续使用示例保留在文件集成指南。

## 5. GitHub提交前只读审查

### 5.1 创建前现场Git基线与创建后核验

- 分支 `feature/m4-quality`，上游 `origin/feature/m4-quality`；本地远程引用比较为ahead0/behind0。**未fetch**，不能证明远程服务器此刻没有新提交。
- origin为 `https://github.com/JYLIEU/dhu-fix.git`，未含URL认证信息。分支HEAD提交为M4质量/SLA/审计/分析交付，其父提交包含M3库存；这是其他成员功能分支，按共享集成工作区谨慎处理，不能把整条历史当M1成果。
- 整理前14个已跟踪修改、138个未跟踪文件，共152项；已暂存0项。新增本文后为14个修改、139个未跟踪，共153项（未删除文档）；交付记录原本已未跟踪。工作区不干净是已有成果未提交，不是本次新改了153个文件。
- `git diff --stat`只覆盖跟踪修改：14文件、315新增/21删除；不包含138/139个未跟踪文件。必须把新增Service、Mapper、独立Schema、测试、迁移和文档纳入人工文件清单，不能只看diff stat。
- 最近5提交依次：c5ae216 M4；70b1d31 M3库存；faa5098 README；0d035fc gitignore；b19bb9f初始工程。
- 此前文档审查已执行只读：branch --show-current、branch -vv、status --short、status --porcelain=v1 -uall、diff --stat、diff --name-status、diff --cached --name-status、ls-files --others --exclude-standard、log -5 --oneline --decorate、diff --check；另检查忽略产物、远程脱敏和上游引用。该次没有暂存/提交/推送/分支修改；本批已授权的分支创建及当前停止点见§5.2。

### 5.2 当前分支及上传状态

- 已执行 `git switch -c feature/m1-stage-delivery`，从当前c5ae216创建，未使用origin/main。当前M1、原M4引用均为 `c5ae21612203a0ae18d5a4ba0e41542559c90755`。
- 分支切换后立即逐项比对153个未提交文件的SHA-256及porcelain状态：全部一致，无丢失，无暂存；随后仅更新本文及交付记录以反映实际状态。
- 当前完整项目包含M3/M4已经提交的必要代码，以及已明确批准的公共接入增量，不再采用“凡他人路径全部排除”的旧策略。
- **当前149项已暂存（136新增、13修改）**，与§5.3路径清单一致。frontend/package.json经用户明确决定保留本地未暂存；package-lock.json相对HEAD及暂存区均无修改。实际上传仍为0，无新Commit ID，未发布远程分支。
- 01_system.sql已暂存原版本；固定USE风险经本轮只读核对仍存在，具体依据、兼容边界和待批准最小方案见§5.5。未执行SQL或修改该文件。
- 拟定一次提交信息为 `feat: deliver DHU-FIX current project stage`，拟推送目标仅 `origin/feature/m1-stage-delivery`；不推送main或M4、不合并。已完成逐路径暂存及cached stat/name-status/check；本批只同步两份正式文档并重新暂存，不执行提交或推送。
- 暂存阶段已检查149项工作区及暂存内容，强模式命中为FileModuleConfigurationTest中的故意非法测试URL，未发现真实凭据泄露证据；不是Git全历史安全审计。排除的历史原件及package.json均保留本地。

### 5.3 当前完整项目阶段的提交清单（最新有效）

本次以**当前HEAD c5ae216完整项目**为基础，不从main重建空壳。M3/M4既有已提交代码、公共Actor/RoleCodes/ActorAccessor、业务路由、契约与锁文件等随父提交完整保留；无需重复暂存未改变的文件。下面是相对该基线的153项差异，分为**149项已暂存、1项package.json本地保留排除、3项历史归档排除**。共4项不暂存，当前没有新增文件归属待确认；149是暂存数，实际上传仍为0。

清单仅列精确路径，禁止 `git add .`、目录全量暂存或将其他新出现文件自动归为M1。当前目标分支为 `feature/m1-stage-delivery`，已从c5ae216创建并切换，原M4引用不变；新分支尚无阶段提交。

#### 已暂存：公共构建与运行说明（3项）

- `.env.example`
- `README.md`
- `backend/pom.xml`

#### 已暂存：M1后端及运行配置（71项）

- `backend/src/main/java/com/dhu/fix/DhuFixApplication.java`
- `backend/src/main/java/com/dhu/fix/common/exception/GlobalExceptionHandler.java`
- `backend/src/main/resources/application.yml`
- `backend/src/main/java/com/dhu/fix/config/OpenApiConfig.java`
- `backend/src/main/java/com/dhu/fix/health/DatabaseHealthProbe.java`
- `backend/src/main/java/com/dhu/fix/health/DatabaseStartupCheck.java`
- `backend/src/main/java/com/dhu/fix/health/HealthController.java`
- `backend/src/main/java/com/dhu/fix/modules/files/config/FileStorageProperties.java`
- `backend/src/main/java/com/dhu/fix/modules/files/config/LocalDiskStorageConfig.java`
- `backend/src/main/java/com/dhu/fix/modules/files/contracts/FileInfo.java`
- `backend/src/main/java/com/dhu/fix/modules/files/contracts/FileStorageService.java`
- `backend/src/main/java/com/dhu/fix/modules/files/controller/FileController.java`
- `backend/src/main/java/com/dhu/fix/modules/files/controller/FileUploadExceptionHandler.java`
- `backend/src/main/java/com/dhu/fix/modules/files/entity/FileMetadata.java`
- `backend/src/main/java/com/dhu/fix/modules/files/mapper/FileMetadataMapper.java`
- `backend/src/main/java/com/dhu/fix/modules/files/service/FileMetadataWriter.java`
- `backend/src/main/java/com/dhu/fix/modules/files/service/FileUploadService.java`
- `backend/src/main/java/com/dhu/fix/modules/files/service/ImageValidationService.java`
- `backend/src/main/java/com/dhu/fix/modules/files/service/ThumbnailService.java`
- `backend/src/main/java/com/dhu/fix/modules/files/storage/LocalDiskObjectStorageClient.java`
- `backend/src/main/java/com/dhu/fix/modules/files/storage/ObjectStorageClient.java`
- `backend/src/main/java/com/dhu/fix/modules/files/storage/ReadableObjectStorageClient.java`
- `backend/src/main/java/com/dhu/fix/modules/system/config/InitialAdminBootstrap.java`
- `backend/src/main/java/com/dhu/fix/modules/system/contracts/DictionaryService.java`
- `backend/src/main/java/com/dhu/fix/modules/system/contracts/IdentityService.java`
- `backend/src/main/java/com/dhu/fix/modules/system/contracts/WorkerCandidate.java`
- `backend/src/main/java/com/dhu/fix/modules/system/contracts/WorkerDirectoryService.java`
- `backend/src/main/java/com/dhu/fix/modules/system/controller/AuthController.java`
- `backend/src/main/java/com/dhu/fix/modules/system/controller/CredentialController.java`
- `backend/src/main/java/com/dhu/fix/modules/system/controller/DictionaryController.java`
- `backend/src/main/java/com/dhu/fix/modules/system/controller/WorkerDirectoryController.java`
- `backend/src/main/java/com/dhu/fix/modules/system/controller/WorkerProfileCreationController.java`
- `backend/src/main/java/com/dhu/fix/modules/system/dto/CatalogModels.java`
- `backend/src/main/java/com/dhu/fix/modules/system/dto/LoginRequest.java`
- `backend/src/main/java/com/dhu/fix/modules/system/dto/PasswordChangeRequest.java`
- `backend/src/main/java/com/dhu/fix/modules/system/dto/RegisterRequest.java`
- `backend/src/main/java/com/dhu/fix/modules/system/dto/WorkerAreaAdd.java`
- `backend/src/main/java/com/dhu/fix/modules/system/dto/WorkerBaseLocationChange.java`
- `backend/src/main/java/com/dhu/fix/modules/system/dto/WorkerProfileCreate.java`
- `backend/src/main/java/com/dhu/fix/modules/system/dto/WorkerSkillRequests.java`
- `backend/src/main/java/com/dhu/fix/modules/system/entity/CampusLocation.java`
- `backend/src/main/java/com/dhu/fix/modules/system/entity/FaultCategory.java`
- `backend/src/main/java/com/dhu/fix/modules/system/entity/SysRole.java`
- `backend/src/main/java/com/dhu/fix/modules/system/entity/SysUser.java`
- `backend/src/main/java/com/dhu/fix/modules/system/entity/WorkerArea.java`
- `backend/src/main/java/com/dhu/fix/modules/system/entity/WorkerProfile.java`
- `backend/src/main/java/com/dhu/fix/modules/system/entity/WorkerSkill.java`
- `backend/src/main/java/com/dhu/fix/modules/system/mapper/CatalogMapper.java`
- `backend/src/main/java/com/dhu/fix/modules/system/mapper/CredentialMapper.java`
- `backend/src/main/java/com/dhu/fix/modules/system/mapper/DictionaryMapper.java`
- `backend/src/main/java/com/dhu/fix/modules/system/mapper/SysUserMapper.java`
- `backend/src/main/java/com/dhu/fix/modules/system/mapper/WorkerProfileMapper.java`
- `backend/src/main/java/com/dhu/fix/modules/system/service/CredentialService.java`
- `backend/src/main/java/com/dhu/fix/modules/system/service/DictionaryCatalogService.java`
- `backend/src/main/java/com/dhu/fix/modules/system/service/DictionaryWriteService.java`
- `backend/src/main/java/com/dhu/fix/modules/system/service/WorkerManagementService.java`
- `backend/src/main/java/com/dhu/fix/modules/system/service/WorkerProfileCreationService.java`
- `backend/src/main/java/com/dhu/fix/modules/system/service/impl/DictionaryServiceImpl.java`
- `backend/src/main/java/com/dhu/fix/modules/system/service/impl/IdentityServiceImpl.java`
- `backend/src/main/java/com/dhu/fix/modules/system/service/impl/WorkerDirectoryServiceImpl.java`
- `backend/src/main/java/com/dhu/fix/modules/system/vo/CurrentUserVO.java`
- `backend/src/main/java/com/dhu/fix/modules/system/vo/LoginTokenVO.java`
- `backend/src/main/java/com/dhu/fix/security/JwtAuthenticationFilter.java`
- `backend/src/main/java/com/dhu/fix/security/JwtTokenService.java`
- `backend/src/main/java/com/dhu/fix/security/SecurityConfig.java`
- `backend/src/main/resources/mapper/files/FileMetadataMapper.xml`
- `backend/src/main/resources/mapper/system/CatalogMapper.xml`
- `backend/src/main/resources/mapper/system/CredentialMapper.xml`
- `backend/src/main/resources/mapper/system/DictionaryMapper.xml`
- `backend/src/main/resources/mapper/system/SysUserMapper.xml`
- `backend/src/main/resources/mapper/system/WorkerProfileMapper.xml`

#### 已暂存：已确认的跨成员公共集成（2项）

- `backend/src/test/resources/application-mysql-m4.yml`
- `frontend/src/layouts/M3Layout.vue`

#### 已暂存：后端测试及独立Schema（33项）

- `backend/src/test/resources/application-test.yml`
- `backend/src/test/java/com/dhu/fix/common/exception/GlobalExceptionHandlerTest.java`
- `backend/src/test/java/com/dhu/fix/config/OpenApiDisabledTest.java`
- `backend/src/test/java/com/dhu/fix/config/OpenApiEnabledTest.java`
- `backend/src/test/java/com/dhu/fix/health/HealthInfrastructureTest.java`
- `backend/src/test/java/com/dhu/fix/health/HealthStartupFailureTest.java`
- `backend/src/test/java/com/dhu/fix/health/HealthStartupIntegrationTest.java`
- `backend/src/test/java/com/dhu/fix/modules/files/FileControllerTest.java`
- `backend/src/test/java/com/dhu/fix/modules/files/FileModuleConfigurationTest.java`
- `backend/src/test/java/com/dhu/fix/modules/files/FileStorageServiceTest.java`
- `backend/src/test/java/com/dhu/fix/modules/files/ImageValidationServiceTest.java`
- `backend/src/test/java/com/dhu/fix/modules/files/LocalDiskObjectStorageClientTest.java`
- `backend/src/test/java/com/dhu/fix/modules/files/ThumbnailServiceTest.java`
- `backend/src/test/java/com/dhu/fix/modules/system/CatalogManagementTest.java`
- `backend/src/test/java/com/dhu/fix/modules/system/DictionaryMysqlConcurrencyTest.java`
- `backend/src/test/java/com/dhu/fix/modules/system/DictionaryServiceTest.java`
- `backend/src/test/java/com/dhu/fix/modules/system/WorkerAreaManagementTest.java`
- `backend/src/test/java/com/dhu/fix/modules/system/WorkerBaseLocationTest.java`
- `backend/src/test/java/com/dhu/fix/modules/system/WorkerCapacityTransactionTest.java`
- `backend/src/test/java/com/dhu/fix/modules/system/WorkerDirectoryServiceTest.java`
- `backend/src/test/java/com/dhu/fix/modules/system/WorkerProfileCreationTest.java`
- `backend/src/test/java/com/dhu/fix/modules/system/WorkerProfileMysqlTest.java`
- `backend/src/test/java/com/dhu/fix/modules/system/WorkerSkillManagementTest.java`
- `backend/src/test/java/com/dhu/fix/security/AuthIntegrationTest.java`
- `backend/src/test/java/com/dhu/fix/security/JwtAuthenticationFilterTest.java`
- `backend/src/test/java/com/dhu/fix/security/JwtTokenServiceTest.java`
- `backend/src/test/resources/schema-auth-credentials-h2.sql`
- `backend/src/test/resources/schema-catalog-h2.sql`
- `backend/src/test/resources/schema-dictionary-h2.sql`
- `backend/src/test/resources/schema-files-h2.sql`
- `backend/src/test/resources/schema-m1-auth-h2.sql`
- `backend/src/test/resources/schema-worker-create-h2.sql`
- `backend/src/test/resources/schema-worker-directory-h2.sql`

#### 已暂存：M1前端及公共接入（23项）

- `frontend/src/App.vue`
- `frontend/src/api/http.ts`
- `frontend/src/main.ts`
- `frontend/src/router/index.ts`
- `frontend/src/api/auth.ts`
- `frontend/src/api/files.ts`
- `frontend/src/api/system.ts`
- `frontend/src/composables/useAccountMenu.ts`
- `frontend/src/composables/useLocationParents.ts`
- `frontend/src/layouts/M1Layout.vue`
- `frontend/src/router/authGuard.ts`
- `frontend/src/router/modules/m1-auth.ts`
- `frontend/src/router/modules/m1-system.ts`
- `frontend/src/stores/auth.ts`
- `frontend/src/types/auth.ts`
- `frontend/src/utils/locationPresentation.ts`
- `frontend/src/views/auth/AccountSecurityView.vue`
- `frontend/src/views/auth/LoginView.vue`
- `frontend/src/views/auth/ProfileView.vue`
- `frontend/src/views/auth/RegisterView.vue`
- `frontend/src/views/files/FileUploadView.vue`
- `frontend/src/views/system/DirectoryManagementView.vue`
- `frontend/src/views/system/M1HomeView.vue`

#### 已暂存：正式交付及当前运行文档（5项）

- `docs/M1-file-service-integration-guide.md`
- `docs/M1-frontend-manual-test-guide.md`
- `docs/M1阶段性交付与GitHub提交说明.md`
- `docs/development-and-deployment.md`
- `docs/m1-delivery-record.md`

#### 已暂存：前端测试（8项）

- `frontend/src/api/__tests__/http.spec.ts`
- `frontend/src/api/__tests__/m1Endpoints.spec.ts`
- `frontend/src/composables/__tests__/accountMenu.spec.ts`
- `frontend/src/composables/__tests__/locationParents.spec.ts`
- `frontend/src/router/__tests__/authGuard.spec.ts`
- `frontend/src/stores/__tests__/auth.spec.ts`
- `frontend/src/utils/__tests__/locationPresentation.spec.ts`
- `frontend/src/views/__tests__/m1Pages.spec.ts`

#### 已暂存：M1正式迁移源码（不执行）（4项）

- `sql/migrations/01_system.sql`
- `sql/migrations/01b_dictionary.sql`
- `sql/migrations/01c_worker_directory.sql`
- `sql/migrations/01d_file_metadata.sql`

#### 此前四项文件的最终选择

| 路径 | 实际用途 / 归属证据 | 当前建议 |
|---|---|---|
| `sql/migrations/01_system.sql` | M1系统用户/角色/关联表和角色种子；尾部USE在DDL和种子之后，不能负责前面建表的选库 | 已暂存原版本；仅移除USE的提案和兼容边界见§5.5，未经批准不修改、不执行 |
| `frontend/src/layouts/M3Layout.vue` | M3所属主布局；唯一差异是用户明确批准的首页左栏基础服务菜单一行 | 必要M1入口集成，已纳入暂存，明确归属M3，不计为M1独立业务开发；其他菜单/业务未改 |
| `backend/src/test/resources/application-mysql-m4.yml` | M4测试profile；用户此前明确批准只在两份测试YAML补测试JWT，当前仅对应7行 | 必要M1安全接入后的跨模块测试配置，已纳入暂存；test-only不进生产，明确归属M4测试配置，不计为M1独立业务开发 |
| `frontend/package.json` | 唯一增量是vue-demi/esbuild精确版本allowScripts；添加者仍无充分证据；当前npm11.20默认非严格策略并不依赖此字段才能运行脚本 | **用户已决定保留本地、不暂存、不提交**；依赖和脚本未变，package-lock.json无修改，不再作为待确认项 |

package.json是公共依赖声明；本次遵循用户明确的排除决定，不删除、还原或部分暂存其本地修改。暂存版本保留HEAD基准内容；新增测试及源码不因此被遗漏。

#### 不上传但本地完整保留的历史文件（3项）

- `docs/m1-03-acceptance-report.md`：历史独立验收原件，关键环境和结果已摘要入§5.4。
- `docs/M1-final-independent-task-inventory.md`：临时/历史任务盘点，当前能力及A/B/C以本文为准。
- `docs/M1-frontend-design-consistency.md`：历史设计与视觉过程，当前操作和交付所需信息已在核心文档。

不删除、不移动、不改写归档文件，不改.gitignore隐藏它们；提交后留在本地未跟踪列表是正常策略。

#### 其他成员、敏感及本地文件边界

- **其他成员新增差异**仅上述M3菜单、M4测试配置两项，均有明确批准及集成理由；M3/M4已提交业务代码随c5ae216父提交继承，不重复认领或剔除。M2契约已有内容保留，不新造实现。
- 正式总体设计与补充接口评审材料、公共开发文档在当前基线已跟踪且无差异，随完整项目保留；G1仍待确认的提案不改成冻结。
- 历史截图/过程日志、IDE文件、target报告/dump、node_modules、dist、数据库备份/本地业务数据、真实.env/密钥均不上传。本次非忽略候选中未发现额外此类临时文件；.idea、backend/target、frontend/node_modules、frontend/dist已忽略。
- src/test中的独立H2 Schema、合成账号/存储替身和MySQL测试源代码是可复现测试设施，已列入候选；不是上传本地数据库内容、真实业务数据或真实密码。
- .env.example是空凭据配置说明而非个人.env；测试专用JWT限src/test，不复制生产。当前扫描未发现真实凭据泄露证据，不宣称完成Git全历史/二进制秘密审计。

### 5.4 文档引用与验收证据摘要

对外文档只链接白名单中的核心文档或仓库已跟踪的正式材料；本地归档文件仅作为本机路径名称说明，**不提供依赖它们才能理解结论的链接**。

M1-03历史独立验收为2026-12-07至12-08：8类H2测试198项、真实隔离MySQL测试19项（DictionaryMysqlConcurrencyTest12、WorkerProfileMysqlTest7），失败/错误/跳过均0。MySQL8.0.44、InnoDB、REPEATABLE-READ，严格限定 `dhu_fix_m1_concurrency_test`，不以H2代替真实锁语义。字典同名并发及完整事务重试、档案同账号并发唯一、维护与容量锁竞争和回滚已验证；没有声称证明任意外部写程序安全。

历史浏览器在独立5174→8082隔离链路验证创建档案、基准修改/清空、技能添加/改熟练度/删除、区域添加/删除、成功刷新及失败保留输入。最终技能/区域成功删除和旧标签页再次删除404均由真实页面操作及Network确认；两条临时重建关联最终为0，其他档案、账号、字典核验值保持不变。期间曾遇Token过期401，重新登录后继续，没有把拒绝当成功。未输出密码/Token。

上述历史通过**不扩大为当前最新导航/Tab整合页面通过**，亦不证明当前仍有可用WORKER验收数据。B1已替换为本地磁盘存储，但本次未运行Maven，未在用户Windows环境完成真实文件写入/ACL验收，也未完成文件MySQL事务、完整FileStorageService Bean、绑定和授权读取；最近新增3项父级停用H2校验不包含在历史19项MySQL中。

### 5.5 01_system.sql数据库选择检查（只读，待批准）

- 仓库7份sql/migrations迁移中，只有01_system.sql含USE；其他迁移使用未限定库名的表名，依赖SQL客户端执行前选定数据库。03/03b还明确要求已合并迁移追加式管理，本次不修改其他成员SQL。
- development-and-deployment.md约定操作者人工确认/创建数据库并按顺序执行迁移；仓库无Flyway/Liquibase和统一自动迁移入口，应用启动不会自动执行这些文件。**SQL执行连接的默认库由操作者/客户端选库负责**，例如连接时指定数据库或在执行迁移前显式选库；未选库即执行建表不能靠尾部USE补救。
- application.yml的DB_NAME或SPRING_DATASOURCE_URL负责应用JDBC连接，不会自动替独立mysql客户端/IDE SQL控制台选择数据库，二者需部署方保持一致。
- 01_system.sql:1–12先建表及插入角色，:14才USE dhu_fix，随后是SHOW TABLES和SELECT。因此该语句不为此前DDL提供数据库上下文，反而在执行末尾切换会话库；若起始库是隔离库，可能使随后的查询或继续执行的其他脚本转到dhu_fix。不同部署库名不存在dhu_fix时还会在表已建立后报错。
- docs/experiments/M4/mysql8中的USE dhu_fix_m4_test是专用隔离实验脚本，不是正式迁移统一选库方式；不移除或修改这些语句。本次未运行实验脚本。
- **建议方案：仅删除01_system.sql中独立的USE dhu_fix;一行**，其余DDL、字段、索引、角色种子、SHOW/SELECT和执行顺序全部不变。在文档既定“先选目标库再执行”的方式下，不改变建表/种子结果，核验查询也留在同一目标库。
- 兼容边界：仓库未发现依赖这条尾部USE串联其他正式迁移的自动执行器；无法证明仓库外人工操作完全没有这种依赖。若有人依赖隐式末尾切库，应改为在客户端显式选库。因用户要求事先确认，**本轮原SQL工作区和暂存区均保持不变，风险尚未消除**。
- 本轮不执行SQL、不连接任何数据库、不新增测试结果。该建议不会自动执行；需用户明确批准后才能改这一行并重新暂存SQL。

## 6. 文档策略、验收入口与最终边界

- GitHub只保留运行、维护、协作和当前阶段交付所需的核心文档；本地历史证据不删除、不移动、不改写，本轮不修改.gitignore以“隐藏”它们。
- 历史报告、临时盘点及重复设计记录从本次推荐提交范围排除；其文件仍会显示未跟踪，这是有意保留，不是待全量暂存。
- 本文和交付记录保留必要验收摘要、真实环境与局限，移除指向不上传历史文件的Markdown链接，读者无需本地报告也能理解交付状态。
- 当前操作入口见[前端手动指南](M1-frontend-manual-test-guide.md)，运行配置见[开发部署说明](development-and-deployment.md)，M2/M3后续接入见[文件服务指南](M1-file-service-integration-guide.md)。
- 远程main曾确认指向faa5098，但最新授权已明确改为基于当前c5ae216完整工作区，故本次创建M1分支不依赖origin/main，不继续抓取/重建main基线。
- 本批只读审查迁移并更新本文、交付记录，重新暂存两份文档；149项暂存文件范围保持不变，不修改业务源码/配置/测试/SQL，不连接数据库/MinIO/Redis。尚未commit、push、merge，历史归档和package.json仍本地保留，原M4 HEAD未变；此前获准fetch/分支操作是历史步骤，不冒充本批执行。
