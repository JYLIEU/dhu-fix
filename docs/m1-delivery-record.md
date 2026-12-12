# M1 交付记录

## B1 文件存储替换：MinIO → 本地私有磁盘（2026-12-10，待本机测试验收）

- 基线来自用户上传的 `DHU-FIX.zip`：分支 `feature/m1-stage-delivery`，HEAD `c44f4727d47de554afed973f6e0f2239190f8dfb`。本次在独立副本修改，不覆盖用户本地工作区；保留 ZIP 中已有 A1/A2/A4 未提交差异和 `frontend/package.json` 本地差异，不暂存、提交或推送。
- 删除 MinIO Java SDK 依赖、`MinioStorageConfig`、`MinioObjectStorageClient` 和 MinIO 专用测试；新增 `LocalDiskStorageConfig`、`LocalDiskObjectStorageClient`，作为当前唯一生产存储适配器。`.env.example`、`application.yml` 改用 `FILE_STORAGE_ROOT`，默认 `./var/private-files`；移除 `MINIO_*` 变量。
- 保留 `ObjectStorageClient` / `ReadableObjectStorageClient` 内部端口、`FileInfo`、`FileStorageService` 声明、`POST /api/files/upload` 路径、`ApiResponse` 结构、`file_metadata` 表及 Mapper；没有修改 SQL/DDL，也没有修改 M2/M3/M4 业务实现。
- 本地适配器仅接受 `uploads/{64位小写十六进制}.{jpg|png}` 随机对象键；写入先落同目录临时文件再原子移动，不支持原子移动则失败关闭；读取不跟随符号链接；删除幂等。POSIX目录/文件权限分别限制为0700/0600；Windows等不支持POSIX权限的环境需要部署者将 ACL 限制为后端运行账户。目录默认位于Web静态资源之外，`.gitignore` 排除本地私有文件目录。
- 保留原JPEG/PNG真实内容校验、5MiB原始大小、像素上限、重新编码去元数据、1600px最长边、可信Actor owner、独立上传事务、MySQL元数据和失败补偿。multipart仍为单文件5MiB/请求6MiB。
- 新增/更新测试：新增 `LocalDiskObjectStorageClientTest`（写入/读取/删除/路径穿越/媒体类型/缺失对象/符号链接/权限），更新 `FileModuleConfigurationTest`（默认关闭、配置缺失失败关闭、启用后注册本地适配器）。原 `FileStorageServiceTest` 的H2事务与补偿替身测试保留。**当前执行环境没有 Maven，尚未运行本次 Java 编译/JUnit；不得将 ZIP 中旧 `target/surefire-reports` 记为本次通过。**
- 仍未实现完整 `FileStorageService` 生产 Bean 的 `bind/accessUrl`、M2附件归属查询/绑定事务、授权读取HTTP、解绑、过期清理和缩略图持久化；这些依赖M2/G1协议，不能用本地文件读取接口冒充业务授权。当前本地存储面向单实例，不提供多节点共享保证。
- 已更新文件服务集成指南、运行说明、总体设计、README及M1阶段文档；对M2/M3的通知要点是：不再安装/配置MinIO，不直接依赖存储适配器，继续只面向冻结的 `FileStorageService` 契约；完整生产Bean交付前不要直接注入使用。


## A类第一批：A1注册边界与A2登录TTL一致性（2026-12-08）

- 工作分支feature/m1-stage-delivery，开发基线为已推送c44f4727d47de554afed973f6e0f2239190f8dfb。本轮未暂存、提交、推送或切换分支；原package.json本地修改和三份历史归档保留。项目中未找到实体CLAUDE.md/AGENTS.md，遵循用户提供的开发规范。
- 生产变更仅RegisterRequest.java、AuthController.java、JwtTokenService.java。DTO对username/displayName设64/100的Bean Validation长度上限，三字段拒绝null及仅Unicode空白的内容，密码保留最小8的既有字符长度校验，并按getBytes(StandardCharsets.UTF_8).length限制72字节。派生校验方法用JsonIgnore排除，测试确认JSON仍仅三个原字段；不新增HTTP请求字段。未裁剪、修改密码或改变BCrypt；校验发生在Controller写库/编码前，400错误不包含原密码。
- JwtTokenService增加getAccessTtlSeconds()直接返回现有配置字段，AuthController不再独立返回固定900；JWT签发和expiresInSeconds同源。未新增配置绑定类或改application.yml；VO字段、/api/auth/register/login/me路径、REPORTER角色、auth_version和Token内存方案保持兼容。
- 测试修改AuthIntegrationTest.java、JwtTokenServiceTest.java；新增AuthConfiguredTtlIntegrationTest.java。真实Boot/MockMvc/BCrypt/MyBatis/JWT链路仅连接独立H2，配置TTL=1234验证响应与exp-iat一致并继续调用/me；缺省TTL由独立Spring上下文验证900，默认900登录链路也断言实际有效期。
- AuthIntegrationTest由20增至50项，新增正常/64/65用户名、100/101显示名、72/73字节ASCII和多字节密码、空值/ASCII及Unicode空白、缺字段/非法JSON、密码不泄露、注册后REPORTER登录/me。原越权注册测试同时提交SYS_ADMIN和WORKER，数据库仍仅REPORTER；原改密/退出/身份隔离/RBAC回归保留。
- 本轮首轮4类75项运行中74通过、1失败：当前NotBlank实现未拒绝全角空格用户名。保留400断言，改用NotNull+Unicode非空白Pattern，并新增NBSP/显示名/密码空白边界；未降低断言。之后AuthIntegrationTest 50项及自定义TTL 1项分别通过；补齐JsonIgnore保持DTO字段后，最终合跑两类51项全部通过。JwtAuthenticationFilterTest 26、JwtTokenServiceTest 2在本轮首轮已通过，相关生产代码之后未再改，不重复运行。最终去重79个用例通过，失败/错误/跳过0；其中新增32项，不是同一命令跑出的79项，也不是历史结果。
- 命令均使用指定JDK17、IDEA Maven3.9.11、-Dmaven.repo.local=D:\maven-repository及离线-o：先-Dtest=AuthIntegrationTest,AuthConfiguredTtlIntegrationTest,JwtTokenServiceTest,JwtAuthenticationFilterTest test；再定向重跑受影响的AuthIntegrationTest及AuthConfiguredTtlIntegrationTest。日志位于忽略的backend/target/m1-a1-a2-tests.log、m1-a1-tests-recheck.log、m1-a2-tests-recheck.log；最终-Dtest=AuthIntegrationTest,AuthConfiguredTtlIntegrationTest test在m1-a1-a2-final.log记录51项通过，BUILD SUCCESS（20:49:24），初次失败日志保留。
- Maven test生命周期实际执行compile与test-compile：211个生产源文件、45个测试源文件编译成功。没有运行全项目测试、安装依赖或前端构建；本轮不修改前端。
- 验收限制：未重启实际后端、未做浏览器或真实MySQL验证。建议在隔离环境重启后烟测注册边界及登录响应；TTL异常配置的正数/溢出校验仍属后续A3，不在本批实施。没有SQL迁移/真实数据库操作，不修改M2/M3/M4、文件、Redis、DDL、依赖或锁文件。最终范围和空白检查在交付前核对。

## 提交前最后文档同步与迁移只读检查（2026-12-08，最新状态）

本节覆盖下文历史阶段的“package待确认、未暂存”等过程状态，不删除旧记录或改写原测试结果。

- 当前分支feature/m1-stage-delivery，HEAD仍为c5ae21612203a0ae18d5a4ba0e41542559c90755；原feature/m4-quality HEAD未变化。149项已按明确路径暂存（136新增、13修改），尚未commit、push、merge。
- frontend/package.json已由用户明确决定保留本地、未暂存；package-lock.json相对HEAD及暂存区均无修改。原149项白名单之外没有新增暂存文件，已无新文件归属待确认。
- M3Layout.vue一行基础服务菜单、application-mysql-m4.yml测试JWT增量均已纳入，标明M3布局/M4测试配置归属和用户授权，不算M1独立业务开发；两者之外未修改其他成员业务。
- 三份历史原件仍保留本地、未暂存：m1-03-acceptance-report.md、M1-final-independent-task-inventory.md、M1-frontend-design-consistency.md。IDE/产物/日志/真实环境配置不上传；.env.example是空凭据样例。
- 迁移只读检查：7份正式迁移只有01_system.sql含USE；其USE dhu_fix位于建表和角色种子之后，不能为前面DDL选库。其余迁移依赖执行连接先选目标库；应用DB_NAME/JDBC URL不替SQL客户端选库。部署文档约定人工迁移，未发现自动迁移执行器。M4实验中的USE测试库是隔离实验逻辑，不修改。
- 建议仅删除01_system.sql的USE dhu_fix;一行，不动DDL/种子/其他查询。在先选目标库的既有方式下不改变表和角色结果；若仓库外操作依赖尾部切库，需改为显式选库。**用户尚未批准SQL修改，本轮SQL原文件及暂存内容均保留，未执行SQL或连接数据库，迁移风险仍在**。详细依据及提案见[正式说明](M1阶段性交付与GitHub提交说明.md)§5.5。
- 本轮仅更新正式说明与本记录，并按用户要求重新暂存这两份文档。没有新测试/构建运行，不将既有测试结果改写为本轮通过；最终暂存范围、工作区一致性和空白检查在交付前核对。

## 当前完整项目独立分支与上传准备（2026-12-08，最新有效）

本节覆盖此前main基点、146项白名单/4项暂缓及“其他成员路径一律排除”的阶段方案。最新授权以当前完整项目c5ae216为基础保留已有集成成果，不重新克隆、不从main重建。

- 已创建并切换feature/m1-stage-delivery，初始HEAD=c5ae21612203a0ae18d5a4ba0e41542559c90755。原feature/m4-quality仍指向同一提交，没有覆盖其分支引用；无stash/reset/clean。
- 切换前后153项未提交差异（14个跟踪修改、139个未跟踪）的状态、文件SHA-256逐项一致；没有丢失、复制、删除或自动暂存。随后只更新正式阶段说明及本记录以反映分支与清单状态。
- [正式说明](M1阶段性交付与GitHub提交说明.md)§5.3为完整精确路径清单：149项建议上传、1项待确认、3项历史归档排除。Java/Mapper/XML/前端/路由/独立测试/迁移/配置/核心文档完整列入，基线已提交的公共依赖和M3/M4代码由父提交保留，不重复认领。
- 四项复核：01_system.sql归M1系统迁移，当前运行需要，纳入候选但固定USE dhu_fix尾部风险保留且未改/未执行；M3Layout单行基础服务菜单、M4测试profile JWT增量均有用户明确批准，是必要公共集成，纳入候选并标明归属。
- frontend/package.json唯一增量为allowScripts两项，历史仅记为既有用户修改；具体添加来源/原因及本次上传意图未充分确认。根据用户“归属不明先停止”的指令，**未暂存任何文件、未提交或推送**，实际上传0文件、无新Commit ID；不能把候选149项说成已上传。
- 三份历史原件仍本地保留、不上传；IDE/产物/日志/本地数据库/真实密钥仍排除。src/test的合成夹具和独立Schema属于必要测试源码，不等于真实本地数据库数据。
- 拟提交信息为feat: deliver DHU-FIX current project stage，拟目标仅origin/feature/m1-stage-delivery。待用户明确package.json“原样纳入”或“保留本地排除”后，才逐路径暂存并复核cached stat/name-status/check；本轮停止在该确认点，不擅自决定。

## GitHub文档提交策略调整（2026-12-08，当前有效）

本节覆盖下文此前“全部保留进入候选提交”的含义：保留本地文件不等于纳入GitHub提交。原有开发历史与测试结论不删除。

- 优先提交正式阶段说明、本记录、文件服务集成指南、运行说明；当前前端手动操作指南仍作为有效维护文档纳入白名单，并已改用正式说明作为验收摘要入口。正式总体设计和接口材料保留已跟踪版本，不重复添加或擅改G1状态。
- 本地归档、不纳入本次提交：docs/m1-03-acceptance-report.md、docs/M1-final-independent-task-inventory.md、docs/M1-frontend-design-consistency.md，以及历史截图/过程/日志和构建产物。不删除、不移动、不修改这三份历史原件，也不改.gitignore。
- [阶段性交付说明](M1阶段性交付与GitHub提交说明.md)第5.3节现为明确的146项建议白名单、4项暂缓、3项本地归档排除，按当前153项差异互斥分类。暂缓为01_system.sql、frontend/package.json、M3Layout.vue、application-mysql-m4.yml；两项跨成员集成不混入M1独立提交。排除系统SQL/主导航集成意味着完整可部署交付仍有依赖，不能把白名单本身宣称为完整构建验收通过。
- 第5.4节已吸收M1-03历史关键证据：2026-12-07至12-08、H2 198、隔离MySQL19（8.0.44/InnoDB/REPEATABLE-READ）、CRUD及技能/区域删除成功/重复删除404、最终两条临时关联为0；未扩大成最新整合页面通过，也未把本次文档操作说成新测试。
- 移除本记录和正式说明中指向不提交历史原件的链接；历史文件名可作为本地归档标识保留，GitHub读者只需当前提交文档即可理解结论。当前操作指南改为引用正式说明。
- 此前按授权fetch成功，远程查询确认默认main及HEAD faa50981ced2394f1f78f6105cffbbd5d654c41a；原分支仍feature/m4-quality，M1目标分支尚未创建。当前origin仅抓取M4的配置未改；本次停止于提交清单审批，不自动切换或暂存。
- 本次仅更新三份当前文档；三份历史原件哈希均未变化，366个非文档文件哈希无变化、无删除。核心文档本地链接及未提交历史引用排除检查、146项白名单路径/去重检查和空白检查通过；不运行测试/构建、SQL或外部服务，不执行git add/commit/push/merge。

## 截至本次阶段性交付的总体状态（2026-12-08）

最新对外说明及完整Git文件分类见[M1阶段性交付与GitHub提交说明](M1阶段性交付与GitHub提交说明.md)。本节是文档整理批次，不是新的业务开发或测试执行；下列证据均为既有报告/验收，不累计成一次新套件。

| 模块 | 最新状态 | 依据与剩余边界 |
|---|---|---|
| M1-01 | 工程与健康已实现，真实部署/编排部分完成 | Boot3.3.4/JDK17、MyBatis/XML、Hikari与事务、启动检查、匿名Liveness/Readiness；已有健康9+启动失败4+启动集成1通过及真实运行200 |
| M1-02 | 核心认证、安全账号操作已实现，整体部分完成 | 数据库BCrypt/JWT/角色/版本、注册REPORTER、/me、改密与账号级退出；已有20+26+1测试；用户/角色管理、注册后端边界与TTL响应一致性未收尾，不等于Refresh完成 |
| M1-03 | 已完成独立交付范围，消费者/G1联调待确认 | 本地独立验收原件保留，不上传；正式阶段说明§5.4保留198项H2、19项隔离MySQL及最终CRUD/删除/重复删除404摘要；最新Catalog新增3项后27项通过，相关H2现有201项；不抹去原198证据 |
| M1-04 | 已切换本地私有磁盘适配器，图片验证/元数据/补偿保留，整体部分完成 | 历史MinIO方案48项不作为本次本地适配器测试证据；本次专项测试待本机Maven运行 | 尚未完成Windows目录ACL、真实本地上传、文件MySQL事务和完整FileStorageService Bean/绑定授权/清理验收 |
| M1-05 | 公共响应/异常/HTTP与M1前端已实现，整体部分完成 | ApiResponse/PageResult、MVC与Security异常、唯一Axios/Blob/并发401会话隔离；全局异常43、最近前端129项既有证据；traceId全链路及共享壳待确认 |
| M1-06 | 未实现 | Redis缓存/失效、Refresh及轮换/单Token撤销、Lua/AOP限流未提供；M1-02版本撤销和M4测试SPI不能算此模块完成 |
| M1-07 | 内存图片处理及文档已实现，整体部分完成 | 图片18、缩略图24、OpenAPI开关各1既有测试，历史Swagger真实开启/恢复默认关闭；缩略图持久化、清理、Compose及真实部署未完成 |

最新前端：既有M3首页左栏新增唯一一级“基础服务”，不在顶部、不另建首页；M1内部个人信息/账号安全/SYS_ADMIN目录，右上返回原业务工作台。目录三个Tab实际为位置字典/故障类别/维修人员目录；校区、楼栋、末级地点是位置创建的三个业务按钮及级联表单，不误写成三个独立Tab。最新整合页面仍需按[手动指南](M1-frontend-manual-test-guide.md)复验；技能/区域需要启用的WORKER测试账号和档案，由测试环境负责人或小组准备，不自动授权、不归责M3。历史隔离验收已通过与当前测试数据可用性分开记录。

### A/B/C后续任务与对外交付

- A类（独立）：注册服务端长度/BCrypt字节边界、登录VO有效期与实际JWT TTL一致性、TTL配置边界、前端未知路由兜底、用户角色管理范围评估。multipart已存在5MiB/6MiB配置，不重复列为缺失。
- B类（环境）：本地私有目录Windows ACL与真实上传验收、文件MySQL事务、Redis替代方案、部署运行环境、授权WORKER隔离数据及最新页面/多尺寸浏览器复验；MinIO已从当前实现移除。
- C类（成员/G1）：M1-A真实workerId→userId映射、M1-B校区授权、M1-C校区管理员查询、M1-D限流/Clock事务/追踪/前端壳；M2附件归属、绑定/解绑、可见性及清理并发协议。M4 IdentityDirectoryGateway只是生产SPI声明，真实实现未提供，测试Stub不能替代。
- M2可注入DictionaryService两个校验及WorkerDirectoryService候选/预留/释放；容量方法MANDATORY、先工单锁再档案锁、同单释放幂等归M2。M3/M4已有ActorAccessor→CurrentActorProvider真实身份消费链；SYS_ADMIN可使用管理目录DTO中的独立workerId/userId，但不能当成M1-A历史映射或LOGISTICS_ADMIN范围服务。全员复用响应/异常/PageResult及唯一Axios。精确签名、路径和待消费者联调标记见正式说明第4节。
- Access Token仍仅Pinia内存。第2B安全刷新、轮换、撤销完成后，持久化登录体验重新评估与实现及完整浏览器生命周期测试仍为明确待办，不提前决定Cookie技术。

### 本次文档整理与提交前审查

- 仅新增正式阶段说明和更新本记录；未删除文档。两份候选inventory/design仍含原始分批测试、视觉检查证据且有引用，未满足完整迁移/无依赖删除条件；不为减少数量抹去证据，最新状态以正式说明为准。
- 现场分支feature/m4-quality、上游origin/feature/m4-quality，本地引用ahead0/behind0，未fetch；HEAD为M4提交，不擅自更换分支。整理前14个修改、138个未跟踪，新增说明后139个未跟踪，暂存0项；完整153项分类见正式说明，不把其他成员提交历史归为M1。
- 已发现提交前应复核：01_system.sql末尾硬编码USE dhu_fix及人工SHOW/SELECT；frontend/package.json既有allowScripts来源；M3Layout菜单单行与application-mysql-m4.yml测试JWT增量单列跨成员集成。均保留，不擅改代码、SQL或配置，不建议全量暂存。
- 生产配置与样例使用环境引用/空凭据；模式扫描命中为测试合成值或空表单/校验规则，未发现真实密钥泄露证据，不是完整历史秘密审计。target、node_modules、dist、IDE配置均被忽略，日志/报告保留本机，不混入推荐提交范围。
- 已执行用户列出的只读Git命令；未连接数据库/MinIO/Redis、未运行测试或构建、未修改业务源码/配置/测试/迁移、未安装依赖。366个非文档文件哈希与本轮开始一致，无删除；两份新增/更新文档的本地Markdown链接检查通过。新增说明末尾空行已修正后复核空白，不用历史测试冒充本轮新通过。

## M1首页左侧入口、字典展示及文件交付修正（2026-12-08）

本节按用户最新入口要求覆盖下节前批的顶部入口、独立基础服务首页及五项内部菜单描述，保留历史记录作为过程证据。

### 实际变更文件

- 导航：frontend/src/App.vue、layouts/M3Layout.vue、layouts/M1Layout.vue、router/authGuard.ts、router/modules/m1-system.ts、composables/useAccountMenu.ts（均在frontend/src下）。
- 页面：frontend/src/views/system/DirectoryManagementView.vue、views/auth/ProfileView.vue、views/files/FileUploadView.vue；新增frontend/src/utils/locationPresentation.ts。
- 前端测试：frontend/src/views/__tests__/m1Pages.spec.ts、router/__tests__/authGuard.spec.ts、composables/__tests__/accountMenu.spec.ts；新增frontend/src/utils/__tests__/locationPresentation.spec.ts。
- 经用户单独批准的后端最小修复：backend/src/main/java/com/dhu/fix/modules/system/service/DictionaryWriteService.java，以及backend/src/test/java/com/dhu/fix/modules/system/CatalogManagementTest.java。
- 文档：本记录、M1-frontend-manual-test-guide.md、M1-frontend-design-consistency.md、M1-final-independent-task-inventory.md；新增M1-file-service-integration-guide.md（均在docs下）。合计21个本轮变更文件，无删除文件。

### 实际实现与边界

- 首页由现有M3Layout和inventory.routes.ts控制，没有独立菜单配置。仅在其四项原菜单后追加一项“基础服务”，与维修任务、物料目录、领用与库存、入库与流水并列；没有修改既有业务菜单或页面。App顶部基础服务链接移除，用户名菜单保留当前账号、账号安全、退出。
- /m1及旧/m1/home重定向个人信息，不新增第二首页；旧M1HomeView源文件保留但不挂载。无有效回跳时回到既有/maintenance/tasks。M1品牌DHU Fix，侧栏220px，内部仅个人信息、账号安全、管理员字典与人员目录；返回业务工作台保留经过站内及权限校验的原业务路径。
- 字典/人员以三个Tab分区；创建校区、楼栋、报修地点有独立按钮及级联父级选择，继续发送原name/level/parentId DTO。位置列表显示上级名称、类型和异常提示，通过原管理分页接口补充停用历史上级名称，不修复或删除历史数据。人员创建、技能、区域、基准、在岗容量的业务语义不变。
- 经追加批准，在原字典创建事务内复验父级及祖先ENABLED；新增3项停用父级/祖先测试，不改签名、表结构或改名语义。最终复核移除本轮重复写入的同义检查后重跑27项通过，无断言放宽。
- 文件测试页只作为SYS_ADMIN个人页次级入口，原上传HTTP仍允许已认证用户，并非新增管理员上传API限制。完整FileStorageService生产Bean、绑定、业务授权读取仍未实现，未用底层读取/签名冒充授权。新增集成指南明确M2/M3真实接口与依赖。

### 本轮真实验证

- 后端定向十类测试先运行207项，全部通过；CatalogManagementTest由24项增至27项后重跑全部通过。去重合计210个不同用例通过，失败0、错误0、跳过0；不将重跑重复累计。最终Catalog定向命令为Maven离线模式、现有D盘仓库、JDK17，BUILD SUCCESS（14:15:09）；compile与test-compile随生命周期执行成功。
- 前端相关8个测试文件分批完成，最终不同用例129项通过：locationPresentation7、locationParents7、accountMenu8、m1Endpoints13、http33、authGuard32、auth Store17、m1Pages12。首轮1项失败来自Element菜单SSR本身不生成href，测试改为仅替换菜单项渲染、继续断言真实模板传入路径；不是生产组件替身，也未放宽路径/权限断言。最终相关重跑通过。
- 最终npm run typecheck、npm run build通过；保留现有大chunk告警，不调低检查标准。无依赖安装、package/lock变更。git diff --check及本轮未跟踪变更文件的独立空白检查通过；哈希比对无文件删除，无范围外业务文件变化。
- 当前隔离预览5174→8082：后端PID22376，liveness实际200；使用既有测试管理员仅登录并做GET /api/files/upload探针，实际404。结合文件模块显式关闭、Controller条件注册及class早于启动时间，判定为上传路由未启用，不归因于MinIO故障；未发上传POST或连接MinIO。MinioStorageConfig已具备5MiB单文件/6MiB请求multipart Bean，纠正前批仅依据application.yml作出的默认1MiB推断。
- 当前后端11:17启动，晚于旧FileController编译、早于本轮字典状态修复；手动验收新增后端校验前须由负责人重启已核实的隔离环境。未将编译结果冒充已运行实例结果。本轮最新左栏、Tab及多尺寸渲染尚待按手动指南浏览器验收，历史截图不能替代。
- 既有文件和模块哈希比对无删除；除获准M3导航单行及上述后端两文件，其余M2/M3/M4和认证业务未改。未执行正式SQL、迁移或业务数据写入，未操作真实MinIO/Redis，无Git提交、推送、合并或分支切换。

### 后续依赖

M2附件归属/可见性及绑定事务、G1状态/清理并发协议、真实MinIO联调、Redis及Refresh生命周期仍待独立批次。Access Token继续只存Pinia内存；第2B生命周期、轮换、撤销与安全传输完成后，仍必须重新评估并实现持久化登录体验，包括HttpOnly/Secure/SameSite等方案及刷新、关闭重开、退出、过期和撤销测试，本轮不提前实施。

## M1前端交互与视觉优化（2026-12-08）

- 新增/m1/home基础服务首页，无有效业务回跳时登录默认进入；合法且授权的M3/M4站内回跳仍优先。左侧保留个人信息/账号安全/上传/管理员目录/业务工作台；品牌与内容栏可回首页。
- 原账号入口实际归属共享App.vue，已取得用户明确补充批准，仅替换其导航区域为基础服务首页链接＋真实用户名下拉，保留router-view。四项菜单为个人信息、安全、退出、切换；退出复用现有服务端接口/Store，切换只清内存进入登录，不声称服务端撤销；处理中防重复操作。
- 注册入口居中，颜色/字号/卡片沿用M4与Element风格，无新UI依赖。新增M1HomeView；新增useAccountMenu及专项测试。
- 位置创建移除父节点ID加减输入：校区只填名称，楼栋先选校区，末级地点按校区→所属楼栋→名称。通过新API适配函数复用GET /api/dictionaries/locations?page&size及parentId；未改后端。根查询可能混合层级，按真实分页加载并过滤启用根校区，不把第一页当全集；楼栋按校区查询并复验level/parentId。选择变化清空下级，以版本检查隔离旧请求，查询失败可重试，保存失败保留选择；POST仍用原name/level/parentId DTO，改名不变。
- 新增useLocationParents及7项单测，覆盖三级父级选择、过滤、分页、切换清空、慢查询隔离、重置及重试。未硬编码松江/延安路校区，避免将未冻结的名称范围当作生产数据。
- 上传API仅为404配置专属文案“上传服务当前未启用或地址不可用（404），请联系管理员确认文件模块状态。”；公共http增加可选按HTTP状态覆盖文案，保留原AxiosError、status与response.data，不复制实例、不改变401隔离和其他模块默认错误语义。弹窗仅一次，页面同文持久说明并保留预览，不做MinIO真联调。
- 本轮最终不同用例118项通过：LocationParents7、AccountMenu7、m1Endpoints13、m1Pages10、authGuard31、http33、auth Store17。首轮115项中5项因测试更新命令目录写错而仍预期旧默认路径失败；已仅将默认落地页同步为本次新契约，权限/安全回跳断言保留，并新增合法业务回跳优先验证；相关目标重跑通过。SSR补z-index provider，不弱化断言或重复累计通过数。
- typecheck/build通过，保留既有大chunk告警；本轮无后端变更，不重复运行无关后端套件。最终源文件与未跟踪文件空白检查另行执行。
- 真实原生Chrome检查：登录无redirect实际到/m1/home，居中注册链接、四项用户名下拉、真实校区及其楼栋查询、三级位置表单可见。未保存字典、执行改密或服务端退出。上传404实点检查在系统文件选择框处受桌面输入焦点干扰，暂缓；测试PNG仅在忽略的backend/target生成，未冒充业务上传。自动化验证404文案与原错误保留，不冒充真实浏览器上传通过。
- 浏览器使用仅本机5174→8082独立预览，显式核对既有dhu_fix_m1_concurrency_test及实例；初始化/调度/文件模块关闭，仅查询，不执行SQL迁移或正式业务写入，不连接MinIO/Redis。新增/修改文件及手动步骤已同步三份M1前端文档。
- 保护M3/M4/G1、后端、数据库结构及既有未提交修改；本批停止，不进入Redis/Refresh/traceId/文件绑定授权，无Git提交、推送或合并。

## M1最终独立盘点、前端完善及手动验收准备（2026-12-08）

- 新增三份独立交付：M1-final-independent-task-inventory.md（01至07能力/证据/阻塞）、M1-frontend-manual-test-guide.md（启动、角色、逐页步骤、Network、失败与清理）、M1-frontend-design-consistency.md（M4视觉依据及本轮范围）。不把历史测试作为本轮结果，不重复实施M1-03。
- 新增/register，真实POST /api/auth/register，只发送username/password/displayName，public策略不带Bearer；前端确认密码及长度校验，失败保留输入，成功回登录，不自动生成角色或身份。后端用户角色管理HTTP尚缺，未制作假页面。
- 新增/account/profile，以既有GET /api/auth/me显示真实userId/username/displayName/roles；支持加载、错误说明及重新查询，服务端错误不误清身份。无资料更新接口，不制作假保存。
- 新增/files/upload及api/files.ts，真实POST /api/files/upload，FormData只含file，所有者由后端身份确定。5MiB/JPEG/PNG前置反馈，本地ObjectURL原图预览与及时释放；返回FileInfo只显示fileId/mediaType/实际存储size，不生成公共URL。无绑定/读取/删除/缩略图HTTP，不假实现；MinIO未准备则只验收空态/配置提示。
- 新增仅供M1使用的M1Layout，参考M4的230px深色侧栏、60px顶栏、20px内容间距、Element默认卡片和蓝色主色；小屏顶部菜单、表格最低列宽/组件内横滚、弹窗可视宽度限制。M4Layout及其业务组件/数据只读，不复制demoOrder身份。
- 登录加注册入口；账号安全使用同风格卡片，改密失败保留表单，退出失败不追加重复弹窗；目录只改展示，新增加载失败提示、统一Empty、搜索栏换行、人员列最低宽度。不改既有字典/技能/区域/容量/档案业务语义。
- 本轮实际前端5类98项通过：接口适配11、真实组件SSR结构7、路由30、HTTP33、认证Store17，失败0；SSR ID provider修正后只重跑7项通过，不重复累计。没有安装依赖或使用生产Mock；SSR不代替浏览器交互。
- 本轮实际后端AuthIntegrationTest20+FileControllerTest5+GlobalExceptionHandlerTest43=68项通过，失败/错误/跳过0，BUILD SUCCESS；只使用现有H2/MockMvc设施，没有重复运行全套M1-03或其他成员测试。compile/test-compile在Maven test生命周期实际执行通过。
- typecheck、最终build通过，保留已有大chunk警告。基线SHA256对比确认后端、M3/M4、App/公共HTTP/Store、迁移和配置未改，既有文件未删除；只修改M1前端、测试及文档。git diff --check与新增文件空白检查另行执行。
- 真实Chrome约1536×900已对照M4并查看登录、注册空表单校验、个人信息真实SYS_ADMIN、安全、上传空态、目录及创建弹窗（不保存）。未执行注册写入/密码变更/退出撤销/对象上传，更多尺寸/长文本和完整新交互按指南待用户手动验收；工具截图直接展示，没有伪造截图路径。
- 临时前端5174代理隔离后端8082；只读确认dhu_fix_m1_concurrency_test及实例，使用既有测试账号，不写正式库或隔离业务数据。关闭管理员初始化、M4调度、文件模块、文档、开发身份；不连接MinIO/Redis。不创建新外部服务，不执行迁移。
- 已登记后端边界：注册DTO长度/BCrypt字节约束待定向收尾，登录VO固定900与可配置TTL需一致；Servlet multipart默认限制可能早于业务5MiB拒绝，手动指南列出隔离配置核对。以上不在本轮擅自改后端。
- 继续保留：G1 traceId/校区范围/映射及限流规范，M2文件授权/绑定/清理协议，真实MinIO联调、缩略图持久化、Compose、角色管理、Redis与Refresh生命周期。M1-06完成后必须重新设计安全持久化登录体验，评估HttpOnly/Secure/SameSite及轮换撤销，并测试刷新/关闭/重开/退出/禁用；当前Token仍只在Pinia内存。
- 本轮到此停止，交用户按指南手动验收，不自动进入Redis、MinIO或跨模块开发，无Git提交/推送/合并/切换。

## M1-03第四批：维修人员档案创建与全模块验收（2026-12-07至2026-12-08）

- 2026-12-08限定清理：只连接隔离库并核验DATABASE()/实例，展示档案89的技能8（验收水暖75分）及区域1（验收校区）后，在单事务中锁定和验证恰好两条，精确删除各1条，剩余0后提交；档案89、账号20、类别8、位置1均保留。此项数据库清理不计为浏览器成功删除。
- 随后按明确补充批准，再次核验隔离库及账号/类别/区域条件，仅临时重建相同技能(89,8,75)和区域(89,1)各1条。管理员浏览器分别删除并出现“技能已删除”“服务区域已删除”，列表自动刷新No Data。另一个预加载旧列表的管理员标签页分别重复删除，Chrome Network实测均404，页面分别提示“维修人员技能不存在”“服务区域关联不存在”；失败后仍可重新查询恢复为空，不破坏登录态或页面。首次旧Token过期401后重新登录才继续，未将401算成删除成功。
- 最终目标关联各0，全表技能/区域恢复操作前0；档案89仍为用户20/容量3/负载0/不在岗/基准空。8张隔离表前后CHECKSUM一致，账号、角色、档案、字典及其他测试数据保留。本次只更新两份验收文档并执行git diff --check，没有连接正式库、修改源码、重新运行历史自动化/构建或执行Git提交/推送/合并。完整浏览器、MySQL、自动化证据分列于验收报告；最后删除验收已完成，等待最终验收。

- 新增 `WorkerProfileCreate`、`WorkerProfileCreationService`、`WorkerProfileCreationController`；新增独立H2 Schema、创建专项测试和受显式环境开关保护的隔离MySQL测试。修改CatalogModels、CatalogMapper及XML、system.ts、DirectoryManagementView.vue、本记录；完整证据见 `docs/m1-03-acceptance-report.md`。
- `GET /api/admin/workers/accounts`仅SYS_ADMIN，支持keyword/page/size，只返回启用且具有数据库WORKER角色、未建档账号的userId/username/displayName/status，不选择密码字段。`POST /api/admin/workers`独立DTO仅userId/capacity/baseLocationId，返回生成的workerId；不自动建账号或授权。
- capacity显式必填非负JSON整数，无默认容量；初始active_count=0、on_duty=false，技能/区域空，基准位置允许NULL，非空复用有效二级楼栋规则。页面创建成功刷新目录、失败保留输入，使用既有公共Axios和内存Token。
- 创建使用独立REPEATABLE_READ事务，拒绝加入外层事务：先INSERT未提交新档案取得行/唯一索引锁，再锁账号及角色复核，最后校验可选基准位置并提交，失败完整回滚。不采用空索引间隙锁升级，不反向获取已有档案锁，不改变工单→档案协议。唯一约束最终防重复；重复异常回滚后仅确认真实关联存在才409；其他数据库错误传播，死锁最多5次完整事务。
- 本轮完整M1-03 H2回归198项通过（创建19、字典29、目录24、技能29、区域29、基准18、候选28、容量22），失败/错误/跳过0。真实MySQL8.0.44隔离库测试19项通过（字典12、人员7），失败/错误/跳过0；同/不同账号并发各20轮、唯一约束、档案维护与容量行锁竞争及回滚通过，不将循环计为额外测试。
- 真实MySQL仅使用获批 `dhu_fix_m1_concurrency_test`，每次连接核对库名、URL及实例UUID。仅建立/写入隔离测试表，不执行正式迁移或修改正式库。字典测试观察到23次死锁重试，与档案测试分开记录；未声称覆盖任意外部写入程序或所有锁范围。
- 后端compile、test-compile为BUILD SUCCESS；前端typecheck、build通过（保留已有chunk警告），git diff --check通过。浏览器独立5174→8082实例只连隔离库，已验证创建档案89、目录刷新、基准楼栋修改/清空、技能添加40→修改75、重复添加保留输入、服务区域添加，以及上述补充删除/404验收。REPORTER携带管理目录回跳登录后被引导至普通工作台，未进入管理目录；后端401/403由自动化另行验证，不把自动化替代为浏览器证据。
- 保留现有分支和全部未提交修改，不修改M2/M3/M4业务、认证或Token方案，不新增数据库迁移。G1映射/校区范围、M2工单级释放幂等和调用方联调仍是既有边界；不自动进入其他模块。

## M1-03第三批：维修人员服务区域维护（2026-12-07）

### 文件与接口

- 新增WorkerAreaAdd.java、WorkerAreaManagementTest.java；修改WorkerDirectoryController.java、WorkerManagementService.java、CatalogModels.java、CatalogMapper.java及XML、frontend/src/api/system.ts、DirectoryManagementView.vue和本记录。共2个新增、8个既有文件修改。源码哈希核对确认既有基准位置/技能方法、候选Mapper及实现、认证、SQL迁移和其他成员源码未改。
- `GET /api/admin/workers/{workerId}/areas`返回ApiResponse<List<Area>>，Area仅locationId/name/level/parentId/status/valid，按locationId排序。历史关联即使位置缺失或上级停用也显示，valid反映完整层级链有效性，不把无效关联伪装成可接单区域。
- `POST /api/admin/workers/{workerId}/areas`仅接收WorkerAreaAdd(Long locationId)；`DELETE /api/admin/workers/{workerId}/areas/{locationId}`使用路径ID。写入返回原ApiResponse<Void>，人员身份取可信Actor，不从请求体接收userId/角色/system或其他档案字段。
- 全部SYS_ADMIN权限；未登录401、非管理员403、缺档案404、无效ID/无效或停用位置400、重复添加409、删除不存在关联404。删除已有关联仍遵循本批有效位置要求；无效历史关联只读展示，未擅自添加历史清理例外。

### 层级、事务与页面

- 按已有规则允许level1校区、level2楼栋、level3末级位置；校区覆盖全部有效末级、楼栋覆盖下属有效末级、末级仅自身。新增验证目标启用，且相应父/祖父启用、层级匹配，根校区parent_id必须NULL；其他层级、断链和非法根关系均拒绝。
- 写入在同一事务内先锁worker_profile，再锁定读取位置链及关联并执行INSERT/DELETE。复用工单→档案既有顺序，不取得工单锁；保留worker_area组合唯一约束，仅明确DuplicateKeyException映射重复409，不吞掉其他数据库异常。业务或SQL失败回滚整个事务。
- 区域SQL不写worker_profile、sys_user、角色、worker_skill，不改active_count/capacity/on_duty/user_id或base_location_id。基准位置和区域独立，不自动互相补写，不改变WorkerDirectoryService候选筛选SQL或签名，也不实施G1映射接口。
- 现有管理页面新增仅SYS_ADMIN可见区域入口，显示区域ID/名称/层级/有效性，复用已有启用位置字典API搜索及每页100条加载更多；仅有效层级链可选，保存由服务端复验。支持添加和确认删除，成功提示后重新查询，写入失败保留输入。
- 使用既有Axios、认证及权限机制；查询通过版本及人员ID防止旧结果覆盖，新写入成功但重新查询失败时阻止继续写并提供重新查询入口。未改前两批表单业务语义。

### 本轮实际验收

- 使用JDK17、现有IDEA Maven及D:\maven-repository，离线运行 `-Dtest=WorkerAreaManagementTest,WorkerSkillManagementTest,WorkerBaseLocationTest,CatalogManagementTest,WorkerDirectoryServiceTest,WorkerCapacityTransactionTest test`：150项通过，失败0、错误0、跳过0，BUILD SUCCESS。区域专项29；技能29、基准位置18、目录24、候选28、容量事务22回归，未运行完整测试套件。
- 区域测试使用独立H2 m1_areas及既有M1 Schema，写入前核对URL；覆盖三个操作401/403、缺档案和workerId/userId不同、三级有效区域、缺失/停用/非法层级/断链、重复409与真实唯一约束、删除及缺关联404、多区域、伪造身份字段无效、完整事务回滚、并发相同添加仅一次成功，以及与容量写入双方向锁等待。
- 原候选服务直接用于验证校区/楼栋/末级覆盖和跨校区区域，多级重叠仅返回一个人员，删除全部覆盖后不再返回候选；原SQL未改。完整档案、角色、技能快照验证区域增删不改变其他数据，基准楼栋没有被自动写入区域。
- compile、test-compile均BUILD SUCCESS；前端npm run typecheck、npm run build通过，保留既有大chunk及其他成员编译警告，没有新增依赖。
- git diff --check通过；没有执行正式SQL、连接正式数据库、迁移或真实业务数据写入，无Git提交/推送/合并/分支切换，保留此前全部未提交修改。

### 遗留边界

- H2只提供基础并发验证，未宣称完成真实MySQL锁、死锁及并发字典启停验收。未重启当前后端或进行真实浏览器添加/删除验收，新接口需要运行实例加载本批代码。
- 本批不包含维修人员档案创建或无效历史区域清理规则；未自动进入下一批。

## M1-03第二批：维修人员技能维护（2026-12-07）

### 文件与接口

- 新增WorkerSkillRequests.java（独立添加/修改DTO及字段专用整数反序列化器）、WorkerSkillManagementTest.java。修改WorkerDirectoryController.java、WorkerManagementService.java、CatalogModels.java、CatalogMapper.java及XML、frontend/src/api/system.ts、DirectoryManagementView.vue和本记录；共2个新增、8个既有文件修改。
- `GET /api/admin/workers/{workerId}/skills`：ApiResponse<List<Skill>>，Skill为categoryId/categoryName/categoryStatus/proficiency；稳定按categoryId排序，停用或缺失字典关联仍可展示，不伪造类别名称。
- `POST /api/admin/workers/{workerId}/skills`：请求categoryId/proficiency；`PUT /api/admin/workers/{workerId}/skills/{categoryId}`：请求仅proficiency；`DELETE`使用同一路径。写入返回原ApiResponse<Void>。workerId来自路径，修改/删除的categoryId来自路径，不接受账号、角色、system、负载或其他档案字段。
- 四项操作均需SYS_ADMIN；匿名401、非管理员403、缺档案404、非法参数或无效/停用类别400、重复添加409、缺失技能修改/删除404。同值熟练度更新成功且不制造冲突。proficiency为0–100整数，0仍表示具备资格；小数、数字字符串、null、越界及整数溢出由字段专用处理/Bean校验拒绝为400，不改全局Jackson或认证配置。

### 事务、并发与前端

- 每个写方法在事务内先复用worker_profile SELECT FOR UPDATE，再锁类别、读取技能当前状态并写入，保持档案→类别→技能顺序；延续工单→档案锁协议，不取得或修改工单。删除缺失项优先返回404；真正删除已有技能仍要求类别启用，符合本批有效类别要求。
- 重复检查与INSERT在同一事务，保留worker_skill(worker_id,category_id)唯一约束；只对DuplicateKeyException映射重复409，不把其他数据库故障当成重复或资格不符。新findWorkerId为M1管理Mapper的存在性查询，不是G1人员转用户ID接口。
- 技能SQL只操作worker_skill，不修改worker_profile任何字段、user_id、账号、角色、区域或负载，不自动授予WORKER。当前业务操作只影响此后候选资格，不直接改动已分配工单或释放容量。
- 管理页新增仅SYS_ADMIN展示的技能入口；显示类别、状态和熟练度，支持添加、修改、确认删除，0–100整数校验，复用公共Axios。启用类别选项复用现有字典API，按100条分页加载更多，未新增类别业务。
- 成功提示后重新查询技能；写入失败保留输入。写入成功但刷新失败时保留输入并禁止继续写，提供重新查询按钮；查询通过版本和人员ID检查防止旧结果覆盖后来选择。停用类别现有技能可见但写操作禁用，不冒充已经提供停用类别清理规则。

### 本轮真实验收

- JDK17、现有IDEA Maven及D:\maven-repository，离线执行 `-Dtest=WorkerSkillManagementTest,WorkerBaseLocationTest,CatalogManagementTest,WorkerDirectoryServiceTest,WorkerCapacityTransactionTest test`：121项通过，失败0、错误0、跳过0，BUILD SUCCESS。技能专项29；基准位置18、目录24、候选28、容量事务22回归。未运行完整测试套件。
- 专项使用独立H2 m1_skills及既有M1 Schema，写入前检查URL；覆盖四操作401/403、缺档案及workerId/userId区别、技能查询含停用状态、类别缺失/停用、0/100边界、越界/小数/字符串/溢出拒绝、重复409、修改/同值更新、删除及重复删除404、伪造字段无效、全部技能写入外层事务回滚。
- 并发测试验证同一技能两个添加恰有200和409；双方向验证技能与容量事务共用档案行锁，等待后提交不覆盖彼此数据，active_count不变。另以完整档案、角色及区域快照验证技能增改删不产生其他写入。H2仅基础验证，不宣称真实MySQL并发验收。
- compile、test-compile通过；npm run typecheck、npm run build通过，保留既有大chunk警告。没有安装依赖或更改其他模块编译警告。
- git diff --check通过，源码哈希确认只涉及本批技能文件；没有新增迁移、执行正式SQL或真实数据库写入，没有改动JWT、Token存储、工单业务、G1接口或其他成员代码，保留feature/m4-quality及既有未提交修改，无提交/推送/合并。

### 遗留边界

- 未重启当前后端或进行真实浏览器保存验收，新接口需运行实例重新加载本批代码。前端本批验证为类型检查与构建；真实MySQL并发及人工浏览器验收另行安排。
- 服务区域、档案创建及停用类别历史技能清理政策不在本批；本批结束停止，不自动进入下一阶段。

## M1-03第一批：维修人员基准位置维护（2026-12-07）

### 本轮文件与接口

- 新增 `backend/src/main/java/com/dhu/fix/modules/system/dto/WorkerBaseLocationChange.java`、`backend/src/test/java/com/dhu/fix/modules/system/WorkerBaseLocationTest.java`。
- 修改WorkerDirectoryController.java、WorkerManagementService.java、dto/CatalogModels.java、CatalogMapper.java、mapper/system/CatalogMapper.xml、frontend/src/api/system.ts、frontend/src/views/system/DirectoryManagementView.vue和本记录。共2个新增、8个既有文件修改；对本轮开始时的源码哈希核对，其他成员源码、既有认证/字典/容量接口、SQL和配置未改变。
- `GET /api/admin/workers/base-locations?keyword=&page=1&size=20`：返回ApiResponse<PageResult<BaseLocation>>；BaseLocation仅id/name/campusId/campusName。仅提供启用校区下的启用二级楼栋，根校区必须无父级；按校区ID、楼栋ID稳定排序，支持楼栋或校区名称搜索，size最大100。
- `PUT /api/admin/workers/{workerId}/base-location`：独立WorkerBaseLocationChange(Long baseLocationId)，正数或null；显式null用于清空。返回既有ApiResponse<Void>。workerId只取自路径，不能通过请求体篡改其他档案；原WorkerChange及既有PUT /api/admin/workers不变。
- 两接口均使用可信Actor和SYS_ADMIN校验。匿名401、非管理员403；不存在的档案404；位置不存在、停用或层级链不合法400；无效参数400；更新受影响行数异常409。异常沿用现有公共格式。

### 事务与数据边界

- 写方法开启事务，先复用WorkerProfileMapper.selectForUpdate锁定档案，再使用锁定读取验证楼栋和父校区当前状态，最后UPDATE基准位置及updated_at。验证和更新属于同一事务，不依赖旧查询快照或前端选项。
- 目标必须level=2、ENABLED；父级必须存在、level=1、ENABLED且parent_id IS NULL。NULL清空无需位置查询。DictionaryService.isValidLocation仍仅表达三级报修地点有效性，未修改其语义。
- 更新SQL不包含user_id、active_count、on_duty、capacity、last_assigned_at或created_at；不更新账号、工单、技能、服务区域。没有执行迁移或增加字段。
- 继续遵循工单→档案的已有顺序，本接口不取得工单锁、不调用工单业务；位置锁在档案锁之后。档案锁持有至事务结束，与现有在岗/容量维护串行。真实MySQL锁范围、字典并发启停及死锁场景未在本批实机验收，不以H2证明其完整锁语义。

### 前端

- 复用/admin/system/directory，人员行新增仅SYS_ADMIN可见的基准位置按钮。弹窗展示当前楼栋及ID，使用后端有效楼栋选项，标签含校区、楼栋和ID；支持远程搜索、每页100项及加载更多，避免只显示第一页。
- 允许清空，提交显式null；选择值进行正整数安全校验。保存期间禁用编辑/关闭，失败保留选择，HTTP层统一提示；成功关闭弹窗、提示并重新加载人员目录。选项查询通过版本标记防止旧搜索结果覆盖新查询。
- 使用现有公共Axios和Pinia可信角色，不新增HTTP实例、不改变Token存储。没有修改其他成员页面或公共路由规则。

### 本轮验收

- JDK17、现有IDEA Maven及D:\maven-repository，离线定向执行 `-Dtest=WorkerBaseLocationTest,CatalogManagementTest,WorkerDirectoryServiceTest,WorkerCapacityTransactionTest test`：92项通过，失败0、错误0、跳过0，BUILD SUCCESS。新增18项；目录24、候选28、容量事务22项回归。未运行完整测试套件。
- 新测试采用独立H2数据库m1_base_location和既有M1测试Schema，写入前断言连接URL；覆盖管理员成功、客户端伪造字段无效、匿名/非管理员、缺档案、workerId与userId不同、缺位置、停用楼栋/父级、一级/三级目标、缺失父级、父级非法层级/父关系、清空与重复清空、查询分页搜索、参数/JSON错误及外层事务失败完整回滚。
- 双方向锁测试：基准位置事务先持锁、容量更新等待；容量事务先持锁、基准位置更新等待。释放后两项更新均保留，active_count始终不变，账号关联、技能、区域和其他档案字段未被基准位置请求改写。H2仅为基础验证，不宣称完成真实MySQL并发验收。
- 后端compile、test-compile通过；前端npm run typecheck、npm run build通过，保留既有大chunk警告。未安装依赖，未改变其他模块既有编译警告。
- git diff --check通过，分支feature/m4-quality和全部此前未提交修改保留；无Git提交、推送或合并。没有连接正式数据库、执行正式SQL或迁移，没有修改真实业务数据或连接MinIO。

### 遗留与交付边界

- 未重启当前开发后端，运行实例须重新加载本批代码后才提供新接口；没有以编译成功冒充真实浏览器写操作验收。本批前端验证为类型检查及构建，未进行真实浏览器保存验收。
- 本批仅基准位置，不包含档案创建、技能/区域维护、G1人员映射及校区管理员数据范围；不自动进入后续批次。

## M1-07真实运行验收与纯内存缩略图（2026-12-07）

### 第一阶段：真实运行验收，先完成后再开发

- 核实旧PID2588为IDEA启动的com.dhu.fix.DhuFixApplication，JDK17、backend/target/classes；检查时HTTP工作线程均等待，调度线程亦等待，无正在执行请求的迹象。通过IDEA停止旧实例，没有结束其他项目进程。
- 复用现有IDEA环境变量中的本机MySQL/JWT配置，不输出凭据。使用现有IDEA Bundled Maven和JDK17启动同一主类；临时环境API_DOCS_ENABLED=true，INITIAL_ADMIN_ENABLED/FILE_STORAGE_ENABLED/DEV_ACTOR_ENABLED=false，通过程序参数关闭M4调度，避免初始化、对象存储及定时业务写入。没有修改IDEA运行配置文件或生产配置。
- 首次离线spring-boot:run因已有运行插件的传递依赖未缓存失败；获准后沿用central和既有仓库下载依赖并成功启动，不新增pom依赖。开启验收实例PID25344，启动及池初始化成功，无默认内存密码警告、无启动失败，真实MySQL连接健康。
- 开启时匿名HTTP结果：/api/health/liveness 200 UP；/api/health/readiness 200 UP；/v3/api-docs 200；/v3/api-docs.yaml 200；/swagger-ui/index.html 200。健康体仅code/message/data.status，不泄露连接详情。真实规范53个HTTP操作、46条路径、4匿名及49Bearer操作，方案http/bearer/JWT符合预期。
- 原生Windows Computer Use在真实Chrome打开Swagger，页面成功渲染DHU-FIX API和各Controller列表；登录/注册/健康操作没有授权锁标记，受保护操作有标记。打开Available authorizations，显示bearerAuth(http,Bearer)和空输入框；未输入或展示真实Token，未使用Try it out执行业务操作。
- 完成浏览器检查后停止已确认的临时实例，环境改为API_DOCS_ENABLED=false并重启。停止前路径检查因Maven参数文件启动而无法从命令行匹配目录，安全退出，未误停进程；随后结合记录的PID、主类、JDK、8080监听及启动日志确认目标后才停止。
- 最终运行实例PID39016，Maven后台启动，非IDEA原Run控制台管理；启动和MySQL池正常，无生成密码警告。关闭后匿名GET JSON、YAML及Swagger UI均401，两项健康探针仍200；Chrome刷新Swagger实际显示401 JSON。文档开关已恢复，未遗留匿名文档暴露。管理员初始化、调度与文件模块在此验收运行实例继续关闭。
- 运行证据保存在忽略目录backend/target/m1-runtime-swagger-on.log、m1-runtime-swagger-on-error.log、m1-runtime-swagger-off.log、m1-runtime-swagger-off-error.log。日志供本机排障，不作为凭据交付或提交内容。

### 第二阶段：纯内存生成

- 新增backend/src/main/java/com/dhu/fix/modules/files/service/ThumbnailService.java和对应src/test/java/com/dhu/fix/modules/files/ThumbnailServiceTest.java，更新本记录；源码变更严格为这3个文件。哈希核对其余源码、SQL、pom、配置及前端均未变化。
- 复用实际ProcessedImage(byte[] content,String mediaType,String extension)，提供createThumbnail(source)默认320及createThumbnail(source,int maxEdge)，显式尺寸只允许1–320。等比例缩小、不裁剪、不放大；round后至少1像素，极端比例受像素离散限制，不声称数学比例无限精确。
- 使用JDK ImageIO/Graphics2D，无新增依赖；JPEG新RGB画布，PNG新ARGB画布并保留透明度。重新编码不复制EXIF或PNG文本元数据，返回真实输出字节、image/jpeg+.jpg或image/png+.png；不修改输入字节。
- 输入是现有安全处理链输出，解码前再次检查格式/标签一致性、宽高不超过1600及像素总量不超过1600²；输入字节上限为1600²×8，以容纳安全重编码后可能大于原始5MiB的PNG，限制额外解码成本。PNG检查CRC/IEND，解码警告和损坏内容安全拒绝。空值、非法尺寸及超限返回明确BusinessException。
- 不接入现有上传流程、存储、HTTP、Mapper或数据库；没有注册完整FileStorageService生产实现，没有公开访问能力。纯服务Bean不依赖MinIO，也不等于持久化功能已完成。

### 本轮测试与边界

- JDK17、现有Maven仓库，先定向运行ThumbnailServiceTest和ImageValidationServiceTest。原图片回归18项通过；首轮缩略图21项中1项失败，原因为测试用小于0.5像素误差判断极端竖图，遗漏最低1像素规则。输出本身为预期1×320。
- 将该辅助断言改为max(1,round(originalDimension×ratio))的精确等值校验，保留独立CSV预期尺寸，并增加颜色分量、JPEG截断、1px目标和PNG文本元数据测试；没有扩大容差或放宽业务标准。仅重跑受影响ThumbnailServiceTest，最终24项通过，失败0、错误0、跳过0，BUILD SUCCESS。本轮不同图片用例总计42项通过（24+18），未重复计算。
- 具体输出：JPEG/PNG 800×400→320×160，400×800→160×320；PNG600×600→320×320；JPEG1600×1→320×1，PNG1×1600→1×320；100×50及50×100小图不放大；显式160边输出160×80，显式1边输出1×1。
- compile、test-compile及git diff --check通过，未运行完整测试套件。本轮前端无修改，未重复执行前端构建。
- 未执行正式数据库SQL、迁移或业务数据写入；真实运行只做启动及连接健康验证、文档GET。没有连接真实MinIO、上传对象或产生缩略图元数据，也没有运行定时清理。未提交、推送、合并或切换分支，保留既有未提交修改。
- 缩略图持久化、原图/衍生对象关联、补偿和清理协议、资源授权及前端展示仍未实现，须M2/G1及后续审批；EXIF方向自动纠正不属于本次元数据移除，不宣称已支持。

## M1-07交付设施第一批：OpenAPI与运行文档（2026-12-07）

### 本轮文件

- 新增 `backend/src/main/java/com/dhu/fix/config/OpenApiConfig.java`、`backend/src/test/java/com/dhu/fix/config/OpenApiEnabledTest.java`、`OpenApiDisabledTest.java`和`docs/development-and-deployment.md`。
- 修改backend/pom.xml、backend/src/main/resources/application.yml、security/SecurityConfig.java、.env.example、README.md及本记录。共4个新增、6个既有文件修改。
- 增量哈希核对确认未修改其他成员源码、DTO或Controller，未改变M1-02/03/04业务、前端源码或Token存储方式。保留所有此前未提交工作，分支feature/m4-quality不变。

### OpenAPI与安全

- 当前Boot 3.3.4，根据SpringDoc官方兼容矩阵选择springdoc-openapi-starter-webmvc-ui 2.6.0（https://springdoc.org/v2/faq.html）。自动扫描com.dhu.fix下/api/**的当前启用Controller，声明HTTP Bearer/JWT；登录、注册及两项健康GET明确匿名，其余操作需要认证，不推断角色或绕过业务授权。
- 统一描述ApiResponse、分页、实际错误结构和二进制下载例外。未虚构未实现HTTP接口或traceId字段；接口路径、参数与DTO保持原样。
- API_DOCS_ENABLED默认false，同时控制Swagger UI与API Docs；关闭时安全链拒绝文档路径，开启时仅文档路径允许匿名。生产须保持关闭，显式启用是部署方的受控决定，没有自动识别生产网络的机制。未开启第二种业务登录链路。
- 开启后路径：/swagger-ui.html（跳转/swagger-ui/index.html）、/v3/api-docs、/v3/api-docs.yaml。Swagger persistAuthorization=false，测试验证配置返回false，不把Authorize凭据保存到持久化存储。
- H2完整应用中，文件模块关闭，实际生成53个HTTP操作、46条路径；与RequestMappingHandlerMapping逐项集合比较完全一致。条件关闭的FileController不计入；M2没有HTTP Controller的Java契约不作为可调用接口。未为了文档启动MinIO或填充业务数据。

### 运行说明

- development-and-deployment.md包含实际Java17、Maven3.9.11、Boot/MyBatis/前端依赖版本、当前终端Node26.13.1/npm11.20.0及项目未锁Node版本的事实；说明无Wrapper、无独立启动脚本，并提供现有Maven路径、npm脚本和代理地址。
- 核对现有01/01b/01c/01d、03→03b及04迁移文件，记录人工执行前置、草案与非幂等风险、M2建表缺失和只读核对方法；没有执行迁移，也不将文档顺序冒充已执行记录。
- 说明环境变量、安全管理员初始化、JWT、改密与账号级退出撤销、内存Token、健康检查、MinIO配置及未真实验收边界。根.env仅为清单，必须显式注入，不能仅复制便声称生效。修正README设计文档链接并添加运行说明入口。
- 保留第2B完成后重新评估安全持久化登录的待办。记录既有登录VO expiresInSeconds固定900与可配置JWT TTL存在差异，本批不越界修改认证业务。

### 本轮实际验收

- 首次受限下载不能写D:\maven-repository，获准后Maven从central成功下载SpringDoc及传递依赖；compile和test-compile为BUILD SUCCESS，没有修改仓库地址或安装其他服务。
- JDK17、现有Maven仓库，定向执行OpenApiEnabledTest、OpenApiDisabledTest、AuthIntegrationTest：24项通过（3+1+20），失败0、错误0、跳过0，BUILD SUCCESS。随后加强UI配置及YAML断言，仅重跑受影响方法1项通过；不同用例总数仍24，不重复计数。
- 验证真实文档生成、所有当前API映射一致、Bearer与匿名操作标记、请求及响应Schema、UI和JSON/YAML路径、默认关闭、真实业务仍需认证；未发现测试JWT密钥、数据源URL、passwordHash或MinIO密钥字段泄露到规范。测试中的登录密码与accessToken字段名属于真实接口契约，不是泄露凭据。
- 前端npm run typecheck、npm run build通过；保留既有index/analytics大chunk警告。前端源码未改，没有安装前端依赖或重复运行无关历史测试。
- git diff --check通过。未连接真实MySQL、未运行SQL迁移或正式数据写入、未做MinIO联调、未运行完整后端套件、未重启现有开发服务、未进行Git提交/推送/合并。

### 遗留边界

- 本轮为H2完整应用+MockMvc验证，不等于当前运行进程或生产反向代理的Swagger浏览器验收；上线前须检查有效开关、网络边界与运行端口。
- 文件模块关闭时不会展示上传接口，真实开启及MinIO配置验收仍须另行执行；完整绑定/读取生产Bean与清理依赖仍未完成。M2缺失实现不能靠文档补齐。
- 文档为自动结构扫描与公共说明，业务操作的详细领域说明由所属成员维护，本批不修改其业务文件。traceId、Refresh Token、持久化登录、图片缩略图均未实施。

## M1-05公共基础修复第二批：Blob错误与MVC边界（2026-12-07）

### 实际文件与行为

- 修改 `frontend/src/api/http.ts`、`frontend/src/api/__tests__/http.spec.ts`、`backend/src/main/java/com/dhu/fix/common/exception/GlobalExceptionHandler.java`、`backend/src/test/java/com/dhu/fix/common/exception/GlobalExceptionHandlerTest.java`和本记录，共5个既有文件，无新增文件。源码/测试按本轮开始时哈希比对，其他模块、配置、依赖及既有未提交源码保持不变。
- Blob请求的HTTP错误中，对不超过64KiB、MIME为application/json或application/*+json的Blob读取和解析；Blob没有MIME时使用响应Content-Type。仅接收对象，并按类型提取code、message、traceId，错误对象新增parsedResponseData承载解析结果，traceId沿用既有error.traceId属性。不定义新的traceId格式、请求头或传播契约。
- 保留原AxiosError实例及response、原始response.data Blob、HTTP状态、headers、config和request。不转换成功下载，不用业务code替代真实HTTP状态。非JSON、损坏JSON、读取失败、非对象、字段类型不符或超过限额时安全回退原有错误提示，不产生替代异常。
- 401版本校验与并发去重在异步读取完成后执行，旧会话的Blob解析即使晚于新登录完成，也不能清除新会话；403/409/429/500/503保留会话和真实状态。登录请求和登录阶段/me的现有策略保持不变，Token仍仅在Pinia内存。

### MVC真实复现与修复

- 先只增加真实MockMvc入口：produces=application/json且Accept=text/plain；Controller原生@Min请求参数；@Min返回值约束。首轮3项中2失败、1通过：内容协商最终406但错误体为空，原生输入校验错误返回500，返回值约束错误原本即为500。
- 针对HttpMediaTypeNotAcceptableException新增406映射，显式指定application/json返回既有ApiResponse。该策略在客户端不接受JSON时仍以JSON表达错误，避免错误处理再次协商失败导致空体；不承诺为客户端生成其请求的其他格式。
- 针对HandlerMethodValidationException区分输入与返回值：输入400，返回值500并使用通用消息，不暴露方法、SQL、堆栈或敏感配置。原有Bean/AOP校验、JSON解析、业务异常状态映射及未知异常保持原语义。没有把IllegalArgumentException全部改成400，也没有把数据库异常全部改成503。
- 新增有效参数仍成功的测试，共新增4个MVC用例。测试只启动公共MVC上下文，不加载业务模块或数据源。

### 本轮测试与检查

- 前端运行 `npm run test -- src/api/__tests__/http.spec.ts src/stores/__tests__/auth.spec.ts src/router/__tests__/authGuard.spec.ts`。首轮HTTP测试14项失败，原因是新增测试使用当前Vitest不支持的匹配器，以及在异步adapter赋值前捕获了undefined期望值；Store17项、路由28项通过。随后将断言改为等价的次数/参数检查、等待错误产生后比较实例，没有降低断言或修改生产逻辑来迁就测试。
- 定向重跑HTTP测试33项全部通过；本轮最终不同测试合计78项通过：HTTP33、Store17、路由28，失败0。覆盖JSON Blob 400/401/403/409/429/500/503、成功下载、非JSON、损坏JSON、读取失败、大小限制、problem+json、原错误上下文、并发401及异步读取期间旧会话隔离。
- 首次typecheck因新增测试中request泛型推断为unknown而失败，按预期必失败请求标注request<never>后通过；最终 `npm run typecheck`和`npm run build`均退出0，保留既有index/analytics大chunk警告。未安装或更新依赖。
- 指定JDK17和现有Maven仓库，运行 `mvn -o -Dmaven.repo.local=D:\maven-repository -Dtest=GlobalExceptionHandlerTest test`，43项通过，失败0、错误0、跳过0，BUILD SUCCESS。随后显式执行compile、test-compile，BUILD SUCCESS。编译保留其他模块既有varargs和弃用API警告，未修改这些文件。
- 最终 `git diff --check`通过。未运行完整后端测试、未连接真实数据库、未执行迁移或数据写入、未启动外部服务、未提交/推送/合并，分支保持feature/m4-quality。

### 遗留边界

- Blob错误超过64KiB或没有受支持JSON MIME时不解析，保留原错误；本轮验证为adapter自动化测试，未进行真实浏览器下载故障联调。
- 406JSON错误已由真实MockMvc请求验证；响应已经提交或发生容器层故障不属于本次MVC映射保证范围。
- traceId全链路仍等待G1确认；M4重复提示、角色菜单、预览工作台等不在本批，未修改。第2B完成后重新评估安全持久化登录体验的既有待办继续保留。

## M1-01：健康检查与启动验证收尾（2026-12-07）

### 本轮文件

- 新增生产文件：`backend/src/main/java/com/dhu/fix/health/DatabaseHealthProbe.java`、`DatabaseStartupCheck.java`、`HealthController.java`。
- 新增专属测试：`backend/src/test/java/com/dhu/fix/health/HealthInfrastructureTest.java`、`HealthStartupIntegrationTest.java`、`HealthStartupFailureTest.java`。
- 修改 `backend/src/main/java/com/dhu/fix/security/SecurityConfig.java`，仅匿名放行两个探针GET路径；修改 `backend/src/main/resources/application.yml`，增加现有Hikari池的连接/校验超时；更新本记录。共6个新增文件、3个既有文件修改。
- 未修改pom、认证业务、字典、人员、文件模块、M2/M3/M4或前端。对本轮开始时源码哈希进行比对，原有未提交修改保留。

### 路径、状态与安全

- `GET /api/health/liveness`：使用Spring Boot ApplicationAvailability的LivenessState，不借用数据库连接；正常返回200，BROKEN返回503。
- `GET /api/health/readiness`：要求ReadinessState为ACCEPTING_TRAFFIC且数据库校验通过，否则503。启动未就绪时不额外访问数据库。
- 返回既有ApiResponse结构，例如 `{"code":200,"message":"操作成功","data":{"status":"UP"}}`；故障为503和DOWN，只暴露状态，不提供组件、数据库URL、账号、凭据、环境变量或异常堆栈。
- 未增加Actuator依赖：现有工程和本地仓库未具备Actuator，采用已有Spring Boot可用性状态、MVC及HikariCP完成本轮最小能力；不是标准Actuator端点，也未开放环境或管理详情接口。
- 探针应由部署监控匿名调用，不携带业务Bearer Token。其他路径及方法保留原有认证规则。

### 连接与启动策略

- DatabaseHealthProbe从现有DataSource借用连接，调用JDBC `Connection.isValid(2)`，try-with-resources归还连接；不创建第二连接池，不执行业务表查询或写入。运行期连接异常映射为就绪DOWN，存活状态独立。
- Hikari借用等待默认3000ms，校验超时默认2000ms，分别通过 `DB_CONNECTION_TIMEOUT_MS`、`DB_VALIDATION_TIMEOUT_MS`覆盖；如覆盖，须遵守Hikari参数范围且校验超时小于连接超时。监控建议间隔10–30秒，不进行高频轮询。
- 高优先级ApplicationRunner执行只读连接检查，失败以通用“数据库连接检查失败，请检查数据源配置及数据库可用性”中止启动；不把依赖不可用伪装成应用就绪。不忽略原有数据源配置或JWT校验错误。
- 原有JWT缺失、长度校验、Security和MyBatis初始化机制保持不变。测试验证缺少JWT配置、短密钥、无效数据源配置均拒绝启动；完整H2应用启动验证真实Security与Mapper Bean初始化，并验证健康路径与受保护路径。

### 本轮真实验证

- 使用指定JDK17、IDEA Maven和现有D:\maven-repository，离线执行 `-Dtest=HealthInfrastructureTest,HealthStartupIntegrationTest,AuthIntegrationTest,JwtAuthenticationFilterTest,JwtTokenServiceTest test`；随后执行 `-Dtest=HealthStartupFailureTest test`。
- Surefire报告共61项通过：健康基础9、完整启动1、启动失败4、认证集成20、JWT过滤器26、JWT单测1；失败0、错误0、跳过0。健康测试覆盖连接异常/失效、池连接复用及归还、启动拒绝、存活与就绪区分、安全响应、匿名GET探针以及其他路径仍需认证。原有数据库登录、BCrypt、JWT、角色、改密/退出相关认证回归通过。
- 最终 `mvn -o -Dmaven.repo.local=D:\maven-repository compile test-compile` 为BUILD SUCCESS。未运行完整测试套件；本轮未涉及前端，不执行前端检查。
- H2：专属池复用及完整Spring Boot启动测试通过。没有在H2结果上声称真实MySQL启动或故障切换已验收。
- 真实MySQL：通过IDEA现有本机连接配置，仅执行 `SELECT 1, VERSION(), DATABASE()`，返回 `1 / 8.0.44 / dhu_fix`；无结构或数据写入。首次受限执行返回本地连接权限错误10013，经获准的连接执行成功。这仅证明真实数据库只读连接可用，不等同于新版HTTP探针已在正在运行的进程中生效。
- `git diff --check`通过。没有安装依赖、迁移、正式业务数据写入、应用重启或Git提交/推送/合并。

### 交付边界与待验收

- 新探针须在后端加载本轮代码后才能访问；本轮未重启当前开发服务，未声称真实运行进程的探针已完成HTTP验收。
- 真实MySQL故障注入、连接耗尽与部署平台探针接入未执行；不能据此宣称已完成生产运行验收。连接检查验证连接可用性，不验证所有业务表结构或所有SQL权限。
- M1-01本轮代码与独立验证完成；没有进入M1-05或M1-07，没有新增跨模块接口依赖。

## M1-02 第二批：当前用户改密与服务端退出（2026-12-07）

### 文件与接口

- 新增后端 `modules/system/controller/CredentialController.java`、`dto/PasswordChangeRequest.java`、`mapper/CredentialMapper.java`、`service/CredentialService.java`、`resources/mapper/system/CredentialMapper.xml`；新增独立认证测试补充Schema `src/test/resources/schema-auth-credentials-h2.sql`。
- 修改认证集成测试AuthIntegrationTest.java；新增前端views/auth/AccountSecurityView.vue；修改api/auth.ts、stores/auth.ts、stores/__tests__/auth.spec.ts、router/modules/m1-auth.ts、main.ts和App.vue；更新本记录。共7个新增文件、8个既有文件修改。
- `PUT /api/users/me/password`请求仅oldPassword/newPassword，返回既有ApiResponse<Void>。userId从已认证SecurityContext的JWT Claims获得，忽略客户端额外userId/system等字段，不能修改其他账号。
- `POST /api/auth/logout`受现有JWT链保护，无需客户端userId。事务递增当前账号auth_version，使该账号在此前版本签发的所有Access Token失效，不是仅退出当前设备。失效Token再次退出返回401，不能用无效身份撤销其他凭证。

### 安全与事务

- 不修改AuthController原登录、IdentityServiceImpl、JwtAuthenticationFilter、JwtTokenService、SecurityConfig或已有SysUserMapper/XML。复用BCrypt和已有原子incrementAuthVersion实现，不新增身份提供者、表结构或Redis。
- 新密码沿用注册至少8位要求，并限制UTF-8不超过72字节，拒绝空白。原密码用BCrypt验证，错误返回400且不修改版本，不因输错原密码把当前会话当成无效Token清理。成功时一个条件UPDATE同时更新密码哈希并执行auth_version=auth_version+1，整个方法受事务保护。
- 改密/退出先按workerId升序锁关联worker_profile（普通账号允许没有档案），再SELECT sys_user FOR UPDATE，遵循既有档案→账号锁协议。锁内复验启用状态和JWT版本，拒绝在过滤器通过后等待锁期间已失效的凭证。既有worker_profile表为本项目已有依赖，本轮不改其结构或正式数据。
- 同版本凭证并发改密或退出只有一个能成功；后一个取得锁后返回401。版本SQL本身原子自增，不使用“先读再写回version+1”覆盖并发结果。事务失败时密码和版本一起回滚；不自动重试改密或撤销，避免重复副作用。

### 前端行为

- 新增/account/security认证页面，App公共导航仅在完整登录后显示“账号安全与退出”，不修改M3/M4页面或M1-03/04。页面有原密码、新密码和确认表单，密码类型输入，校验后提交；请求结束清空表单中的密码，不写入浏览器持久化存储。
- Store改密成功后清空内存Token及身份并通过main注册回调导航登录页；400/500等失败保留已有会话，由公共Axios提示。退出先携带当前Bearer请求服务端，finally清除本地身份并导航；请求失败仍抛出错误，页面明确提示服务端撤销结果未确认，不声称撤销成功。
- 清理和导航使用sessionVersion检查，旧会话退出响应不能清除或导航后来建立的新会话。401继续交由已有公共拦截器处理，不增加第二Axios实例或持久化插件。
- 原“logout只清理本地且不请求服务端”的测试因本批正式变更需求改为验证服务端请求先行；原Token/用户清理和禁止持久化断言全部保留，没有为了通过测试降低安全断言。

### 本轮实际测试

- 指定JDK17、IDEA Maven及D:\maven-repository，离线运行 `-Dtest=AuthIntegrationTest,JwtAuthenticationFilterTest,JwtTokenServiceTest test`，首轮46项通过。补充并发改密测试后仅重跑受影响的AuthIntegrationTest，最终20项通过；本轮分次不同测试总计47项：认证集成20、过滤器26、Token单测1，失败/错误/跳过均0，BUILD SUCCESS，compile及test-compile通过。
- 测试覆盖正确/错误原密码、新密码登录、旧密码拒绝、旧Token拒绝、退出的同账号多Token失效、其他账号不受影响、伪造userId不能改他人密码、人员档案ID与用户ID不同、并发退出、并发改密、原子版本自增，以及业务异常引发的真实数据库事务回滚后哈希/版本均保持原值。
- 认证写入测试只使用独立H2：schema-m1-auth-h2.sql加本批schema-auth-credentials-h2.sql，不更改M1-03/04测试Schema，不连接正式数据库。未声称本批已进行真实MySQL锁或浏览器验证。
- 前端定向运行auth Store、HTTP及路由测试：17+16+28，共61项通过；新增退出失败清理、服务端请求、密码修改成败清理、旧退出响应隔离测试。npm run typecheck和npm run build通过；保留既有index/analytics大chunk警告。App新增导航后最终构建再次执行通过，包含类型检查。
- git diff --check通过；未运行完整测试套件，没有数据库迁移、正式数据写入、Git提交/推送/合并。

### 尚未完成

- 当前为账号级Access Token撤销；Refresh Token、单设备/单Token撤销、持久化登录及其他M1-06工作均未实施。M1-06完成后重新评估持久化登录体验的既有待办继续保留。
- 当前页面及并发锁只有自动化/H2证据，真实MySQL与浏览器操作可在后续隔离环境单独验收。未重启用户在用后端、未修改真实用户密码或使真实账号退出。
- 用户/角色管理和禁用写接口仍属后续任务；本批没有扩大为管理他人账号。完成后停止，等待下一批指令。

## M1-04 第二阶段：存储读取基础及契约阻塞（2026-12-07）

- 核对确认已有正式MinioObjectStorageClient和SDK、环境配置、私有桶检查及上传补偿，不重复实现。未发现生产本地存储适配器；FileStorageServiceTest.TestStorage仅在src/test，不提升为生产实现，也没有删除它。Endpoint/Bucket及环境凭据仍沿用原配置，可按部署环境指向MinIO/S3兼容端点；其他存储实现的生产切换本批未新增，不宣称所有S3供应商已联调。
- 新增 `backend/src/main/java/com/dhu/fix/modules/files/storage/ReadableObjectStorageClient.java`，作为独立可选存储读取能力，不破坏已有ObjectStorageClient写入/补偿接口。修改MinioObjectStorageClient实现该接口：open先核实私有桶，再通过真实SDK签名GET返回可关闭的InputStream，无公开URL、无预签名URL；调用方负责在已完成业务授权后使用并关闭流。NoSuchKey转通用404，存储AccessDenied及其他SDK错误转通用503，不向上泄露SDK原始信息。此接口不是资源授权入口，未暴露HTTP读取路径。
- 修改FileMetadataMapper.java和mapper/files/FileMetadataMapper.xml，新增findById，显式映射owner、key、媒体类型、大小、状态和UTC时间。它是M1内部数据访问，不能仅凭查到记录就认为访问已授权；没有返回给客户端对象Key或新增公开元数据接口。
- 修改测试FileStorageServiceTest.java、MinioObjectStorageClientTest.java，覆盖真实Mapper查询实际上传元数据及缺失记录、SDK私有流GET与签名存在、公开桶拒绝读取、缺失对象404、存储权限故障503；后两类错误不混同业务用户授权决定。上传成功/失败、事务提交失败补偿及补偿删除失败日志沿用原实现和测试，未因对象缺失自动删除元数据。
- 本轮先运行5个文件模块测试类45项通过，追加受影响测试后，最终分次不同用例48项通过：ImageValidationServiceTest 18、FileStorageServiceTest 13、FileModuleConfigurationTest 4、MinioObjectStorageClientTest 8、FileControllerTest 5；失败/错误/跳过均0。后端compile、test-compile及最终定向Maven测试BUILD SUCCESS。HTTP拦截替身和H2不代表真实MinIO或MySQL联调。
- 执行npm run typecheck及npm run build，保留既有大chunk警告；未修改前端。git diff --check通过。无真实数据库DDL/DML、迁移、Redis、Token变更或Git提交/推送。
- 本轮执行进程未配置MINIO_ENDPOINT、MINIO_BUCKET、MINIO_ACCESS_KEY、MINIO_SECRET_KEY，没有执行真实MinIO网络联调、创建桶或修改策略，不宣称真实MinIO已验收。

### 尚未实施及M2/G1依赖

- 完整FileStorageService三个方法保持原签名，但仍未注册完整生产Bean。真实上传Bean已存在；不能用抛异常/空实现的bind和accessUrl冒充完整服务。本批只补底层独立能力，文件读取授权、HTTP读取/URL及业务绑定尚未完成，也没有新增对应的业务权限测试来冒充契约已冻结。
- M2目前只有WorkOrderAttachmentService.attach声明，未发现真实实现；还需要fileId到工单归属查询、可信Actor可见性/用途授权，以及附件绑定和解绑规则。M1不读取M2 Mapper，也不以作者身份或SYS_ADMIN角色直接替代业务资源授权。
- 当前file_metadata DDL仅允许UNBOUND，缺少已冻结的绑定状态转换及清理/绑定并发协议。即使数据过期也不能据此贸然启动删除任务。未实现自动清理、定时器、状态抢占、解绑或补偿重试；不把“未运行清理”包装为清理安全测试已通过。
- 后续须由G1/M2确认绑定状态及共享事务、附件映射/授权查询、清理与绑定锁顺序、失败恢复策略，并单独批准必要的数据结构调整。本轮禁止改表，不能在该边界内交付真实绑定闭环。
- 实际变更7个文件：新增ReadableObjectStorageClient；修改MinioObjectStorageClient、FileMetadataMapper、FileMetadataMapper.xml、FileStorageServiceTest、MinioObjectStorageClientTest及本记录。M2/M3/M4、已验收字典/人员及认证代码未修改。本批到此停止，等待验收。

## M1-03 字典创建与改名：独立 MySQL 验证及实施（2026-12-07）

### 本轮文件

- 新增 `backend/src/main/java/com/dhu/fix/modules/system/service/DictionaryWriteService.java`、`backend/src/test/java/com/dhu/fix/modules/system/DictionaryMysqlConcurrencyTest.java`。
- 修改后端 `modules/system/controller/DictionaryController.java`、`dto/CatalogModels.java`、`mapper/CatalogMapper.java`、`resources/mapper/system/CatalogMapper.xml`、`src/test/java/com/dhu/fix/modules/system/CatalogManagementTest.java`、`src/test/resources/schema-catalog-h2.sql`。
- 修改前端 `src/api/system.ts`、`src/views/system/DirectoryManagementView.vue`及本记录。共2个新增文件、9个修改文件。没有修改正式DDL或新增迁移，没有修改M2/M3/M4、人员管理、认证、Token或Redis。

### 接口和业务规则

- 新增 `POST /api/admin/dictionaries/{type}`，type为locations或fault-types。请求 `DictionaryCreate(name,parentId,level)`；故障类别只接受name，位置要求level=1/2/3，一级没有父节点，二级父节点为合法校区，三级父节点为合法楼栋且校区链正确。父节点不存在404，非法层级400，禁止三级再创建下级。未额外要求父节点启用；若父级停用，新建子节点也不会通过已有有效位置查询。
- 新增 `PUT /api/admin/dictionaries/{type}/{id}/name`，请求 `DictionaryRename(name)`；只更新name和updated_at，保留id、父级、层级及状态。两接口均复用ApiResponse<Item>和已有异常映射，并在服务写入前验证SYS_ADMIN。
- 名称去除首尾空白，非空且最多64个Unicode码点；新建默认ENABLED，客户端提交status/id不能改变该规则。故障类别全局查重；位置按parent_id查重，根校区按NULL父级查重。停用项仍参与，改名排除自身。数据库原生name等值比较保留实际字段排序规则，不在Java中强制大小写折叠。
- 前端原维护页增加创建、改名入口及表单；新位置可填写层级和父节点ID，改名只显示名称。校验名称及父级参数，保存时防重复提交，失败保留输入并复用HTTP错误提示；成功后重新查询当前页面。没有自定义排序，没有改动Token或人员维护逻辑。

### 无唯一约束下的锁协议及限制

- 依据MySQL InnoDB next-key锁机制，创建、改名使用同一协议：SERIALIZABLE事务内首先执行无LIMIT的 `SELECT id FROM 对应字典表 ORDER BY id FOR UPDATE`，锁定完整索引范围；随后在同一事务按原排序规则查重、校验及写入，持锁至提交/回滚。空表间隙也由MySQL范围锁保护。
- Spring TransactionTemplate确保每轮尝试使用完整独立事务，不在失败事务内局部重试。仅对MySQL死锁1213/SQLSTATE40001进行最多5次总尝试（首次+4次重试），每次均重新锁定和校验；耗尽或锁竞争错误返回统一409。其他数据库异常不伪装为重名。事务超时15秒，重试日志只记录事件和次数，不记录密码、Token或SQL参数。
- 此服务拒绝加入已有事务的调用，避免调用方外层回滚时字典却已独立提交的误解；管理Controller以独立请求使用。原有冻结的DictionaryService两个方法完全不变。
- 该协议只保护遵守协议的创建/改名程序，不能阻止绕过协议的外部SQL写入；没有宣称数据库已具备名称唯一约束。完整范围锁会短暂阻塞同表写入及需要相同字典行锁的容量资格复验，适用于低频基础目录维护；不得复用于高吞吐业务写入。
- 官方依据：https://dev.mysql.com/doc/refman/8.0/en/innodb-next-key-locking.html 。未使用Java synchronized、Redis、LOCK TABLES或正式数据库结构调整。

### 真实 MySQL 环境与安全边界

- 从项目现有IDEA配置读取连接信息，只向测试子进程环境注入凭据，未输出或保存密码。写入前通过information_schema只读核实本机实例：MySQL 8.0.44，127.0.0.1:3306，server UUID `3719b3ba-c386-11f0-80b6-3e3966526b22`，默认隔离级别REPEATABLE-READ。正式两张字典表为InnoDB、utf8mb4_0900_as_cs。
- 仅创建授权独立库 `dhu_fix_m1_concurrency_test`。其中fault_category、campus_location为同引擎、同排序规则、无名称唯一约束的测试表；m1_transaction_effect只用于证明死锁前已写数据随整个事务回滚，不是新增业务表或迁移。
- 测试显式开关 `M1_MYSQL_CONCURRENCY_TEST=true`，普通测试默认不连接该库。环境参数为M1_MYSQL_TEST_URL、M1_MYSQL_TEST_USER、M1_MYSQL_TEST_PASSWORD、M1_MYSQL_EXPECTED_UUID；密码无源码默认值。URL限定127.0.0.1:3306和精确测试库名，每次获取连接先核对DATABASE()和实例UUID，表引擎、排序规则及测试所有权标记也进行核对，不符即拒绝写入。
- 所有MySQL测试DDL/DML仅作用于该独立库；正式dhu_fix仅进行了实例/表引擎元数据只读核对，没有本轮DDL/DML。测试结束清理上述3表中的测试数据，保留独立库和表以便复现，没有删除或重建正式库。

### 本轮实际验证

- 先完成独立JDBC锁协议探针8项通过，再接入正式Service/Mapper验证；最终 DictionaryMysqlConcurrencyTest 为12项，失败0、错误0、跳过0，BUILD SUCCESS。覆盖空表/非空表同名竞争、不同名称、并发同名改名、不同父节点、NULL根范围、停用项及大小写排序规则、回滚、创建与改名竞争和正式Service多次压力竞争。
- 最终探针记录24次真实MySQL死锁及成功重试；正式DictionaryWriteService也实际触发并成功重试，二者日志分别记录，不把单元测试模拟异常计入真实死锁数。额外事务副作用表证明死锁前写入被完整回滚，重试不会残留失败尝试的数据。
- 空表/非空表竞争探针重复20轮；正式Service通过真实MyBatis XML重复20轮空表同名竞争及不同名称竞争。全程未产生重复名称。实际位置Service验证不同父节点同名可创建，停用项仍冲突，改名后ID、父级、层级和状态不变。
- CatalogManagementTest最终24项通过，含原目录查询/权限/容量回归、新建改名边界、64字限制、停用重名、无效父节点、三级限制、非管理员403、已有事务拒绝、有限重试的每轮回滚单测，以及创建改名后发起新列表查询的数据一致性。H2只用于这些应用层测试，不冒充真实MySQL锁验证。
- 原DictionaryServiceTest本轮29项通过。分次合计65个不同测试通过，失败/错误/跳过0；不是同一条最后命令运行65项。后端compile、test-compile通过。
- Maven使用指定JDK17与既有D:\maven-repository，离线运行相关测试。MySQL测试命令 `mvn.cmd -o -Dmaven.repo.local=D:\maven-repository -Dtest=DictionaryMysqlConcurrencyTest test` 需要上述明确测试环境变量；H2定向 `-Dtest=CatalogManagementTest,DictionaryServiceTest test` 不需要真实数据库凭据。
- 前端 `npm run typecheck`、`npm run build`均通过；保留既有大chunk警告。未进行浏览器创建/改名点击验收，以免向当前前端连接的正式后端写入真实业务数据；没有把类型检查或后端刷新查询测试描述为浏览器实测。
- `git diff --check`通过。未运行完整测试套件，未新增依赖，未更改正式数据库配置或排序字段，未提交、推送、合并。

### 后续与跨模块影响

- 新接口可供M1维护页联调；正式后端需重新启动加载代码，本轮没有重启在用业务实例。建议后续将维护页连接到独立测试后端进行浏览器表单验收，不能直接在正式库创建测试业务数据。
- M2/M3/M4继续按原ID引用字典，改名不改变引用；唯一跨模块运行影响是上述字典范围锁可能使锁定读取短暂等待。G1目录增量接口、自定义排序、Redis、Refresh Token和人员档案空数据均不在本批，未处理。
- 若以后允许其他程序写字典，必须采用相同协议，或单独评审数据库唯一约束；本批没有擅自执行该结构调整。完成后停止，等待验收。

## M1-03 第二阶段：目录查询与维护（2026-12-07）

### 文件及边界

- 新增后端 `modules/system/controller/DictionaryController.java`、`WorkerDirectoryController.java`，`dto/CatalogModels.java`，`mapper/CatalogMapper.java`，`service/DictionaryCatalogService.java`、`WorkerManagementService.java`，`resources/mapper/system/CatalogMapper.xml`。
- 新增 `src/test/java/com/dhu/fix/modules/system/CatalogManagementTest.java`、`src/test/resources/schema-catalog-h2.sql`。测试复用 M1 自身认证测试 Schema，不依赖 M3/M4 Schema；内存库 URL 固定为 jdbc:h2:mem:m1_catalog，写测试夹具前再次校验 URL。
- 新增前端 `src/api/system.ts`、`src/router/modules/m1-system.ts`、`src/views/system/DirectoryManagementView.vue`；修改 `src/router/index.ts` 和 M1 `src/router/__tests__/authGuard.spec.ts`，更新本记录。共12个新增文件、3个既有文件修改。
- 开发前297个既有源码/资源/SQL文件哈希核对，仅上述两个前端文件变化，其余295个保持不变；旧 DictionaryService、WorkerDirectoryService、容量实现及Mapper/XML未修改。M2/M3/M4业务与测试、认证、文件模块及迁移保持原样，无依赖安装、Redis、真实数据库SQL、Git提交/推送。

### 已交付接口

所有路径统一 /api 前缀，返回既有 ApiResponse；列表data为 PageResult(records,total,page,size)，page默认1、size默认20且上限100，非法分页返回400。新接口未替换原Java契约。

| 方法/路径 | 权限与行为 |
|---|---|
| GET /dictionaries/locations 或 /dictionaries/fault-types | 已登录；有效启用字典分页，位置支持parentId，按name、id稳定排序 |
| GET /dictionaries/{type}/{id} | 已登录；有效启用项详情，不存在/停用404 |
| GET /dictionaries?types=locations,fault-types | 已登录；按类型批量返回各自分页，重复类型不重复生成键，非法类型400 |
| GET /admin/dictionaries/{type} | SYS_ADMIN；parentId、status、keyword、page、size筛选，status省略可见停用项 |
| PUT /admin/dictionaries/{type}/{id}/status | SYS_ADMIN；请求status=ENABLED或DISABLED，统一校验、404/403响应 |
| GET /admin/workers | SYS_ADMIN；workerId、keyword、status、onDuty、baseLocationId、page、size筛选，按workerId稳定排序 |
| PUT /admin/workers | SYS_ADMIN；请求workerId、onDuty、capacity，仅更新在岗及容量 |

- 字典类型仅 locations、fault-types，不新增无依据的通用字典表。有效位置列表校验固定三级父链及根节点关系，任意祖先停用不再出现在普通有效字典中；一级/二级用于级联选择，M2报修最终仍须调用 isValidLocation 校验末级。
- 字典写接口本轮仅启停，不新增或改名，因此不创建重复条目；没有自定义排序字段，仅按已有name、id排序。字典新增、改名的唯一性及并发协议仍需补充，本轮没有创建SQL约束或猜测字段。
- 人员VO区分workerId和userId，提供账号、姓名、数据库账号状态、数据库WORKER角色标识、基准楼栋/校区、onDuty、capacity、activeCount；不返回密码哈希、JWT或auth_version。不添加工号等不存在字段，不改账号角色。
- 状态过滤基于sys_user.status；在岗基于worker_profile.on_duty，两者不混用。停用账号可供系统管理员查看，但旧候选服务仍拒绝其接单。LOGISTICS_ADMIN的校区管理范围尚待G1，因此本轮不扩大其管理权限。
- SELECT列表显式指定安全字段，角色采用EXISTS避免多角色产生重复人员，姓名/账号包含查询使用绑定参数LOCATE而非SQL拼接。分页限制结果量；姓名包含搜索仍可能扫描目录，未执行真实MySQL EXPLAIN或声称已证明性能，不擅自增加索引/迁移。

### 事务、容量及前端

- 查询服务使用只读事务；人员维护使用事务，先复用原selectForUpdate锁档案，禁止capacity低于锁定后的active_count，再条件UPDATE，保留active_count。缺档案404，负载冲突409，SQL异常不伪装成资格不符。
- 新管理入口与预留/释放共用档案锁。调用方仍须遵守工单→档案的既有顺序，多人员按workerId升序；本轮只改一个档案，未更改M2派单或工单级防重复释放规则。
- 独立M1维护页地址 /admin/system/directory，仅SYS_ADMIN；支持位置/故障字典分页、名称及状态筛选、启停，以及人员分页、账号/姓名筛选、在岗及容量编辑。权限由现有路由守卫和后端同时校验，复用唯一Axios，不改M3/M4布局、登录流程或内存Token。
- 页面查询使用版本标识避免旧响应覆盖新目录；容量冲突保留输入，服务端按最新负载拒绝非法保存。未自动重启在用后端或向真实数据库保存页面数据；浏览器维护操作仍待人工验收。

### 本轮验证

- JDK17、既有Maven仓库，离线执行 `mvn.cmd -o -Dmaven.repo.local=D:\maven-repository -Dtest=CatalogManagementTest,DictionaryServiceTest,WorkerDirectoryServiceTest,WorkerCapacityTransactionTest test`，首轮93项通过。新增管理/预留竞争及空类型校验后，只重跑受影响的CatalogManagementTest，最终15项通过；其余本轮已通过的原测试不重复运行。
- 本轮分次后端通过94项：CatalogManagementTest 15、DictionaryServiceTest 29、WorkerDirectoryServiceTest 28、WorkerCapacityTransactionTest 22；失败/错误/跳过均0，最终BUILD SUCCESS，compile及test-compile通过。原79项是本轮真实重跑结果，不以历史结果替代。
- 新测试覆盖有效字典、父级停用、详情、批量、分页/参数错误、启停、权限401/403、真实人员数据及敏感字段排除、人员/用户ID不同、账号状态与在岗筛选、分页及SQL注入输入、容量下限、客户端伪造负载不生效，以及容量降低与预留竞争。真实HTTP入口为MockMvc，使用完整Boot安全链和真实Mapper/XML，无生产替身。
- 前端 `npm run test -- src/router/__tests__/authGuard.spec.ts`：28项通过，包括新增维护页普通用户拒绝与SYS_ADMIN放行；`npm run typecheck`、`npm run build`均通过。保留既有index和analytics大chunk警告、预期未知路径测试警告，未越界优化。
- `git diff --check`通过。未运行完整测试套件。H2行锁及竞争测试仅提供基础证据，不能宣称已验证MySQL真实锁、死锁或多工单联调。

### 未完成与依赖

- M1-03本轮交付为查询、启停、在岗/容量维护及其页面；字典创建/改名/自定义排序、档案创建、技能/区域/基准位置编辑仍未实现。缺失的唯一性及写入规则需补充，不能宣称整个M1-03已全部完成。
- G1中的findUserIdByWorkerId、AdminScopeService.listCampusIds、listAdminUserIdsByCampus及校区授权关系仍待联合确认，未新增同名方法或等价绕过。现有管理VO的userId不替代内部授权目录接口。
- M2继续使用已冻结两项字典校验及三项容量服务，在工单事务中保证同单幂等、锁顺序及整体回滚；M3/M4通过已确认范围消费新查询API，校区数据权限和通知映射待G1接入。未修改他人成员代码。
- 可交付已实现范围进行联调；真实MySQL关键查询/并发和前端浏览器操作仍待单独验证。本轮结束后停止，不自动进入Redis或其他阶段。

## M1-02 认证模块收尾第一批（2026-12-07）

### 本轮修改及保护范围

- 生产代码仅修改 `backend/src/main/java/com/dhu/fix/DhuFixApplication.java`：通过 `@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)` 排除默认内存用户自动配置。没有新增 UserDetailsService、AuthenticationManager、表单登录或 HTTP Basic，不改变数据库 BCrypt 登录、JWT Filter、SecurityContext、Actor 或接口结构。
- 新增 `backend/src/test/java/com/dhu/fix/security/AuthIntegrationTest.java`、`backend/src/test/resources/schema-m1-auth-h2.sql`；更新本记录。未修改已有 SecurityConfig、AuthController、Mapper/XML、前端、M3/M4 代码或测试及生产数据库。
- 对修改前记录的 299 个既有源码、资源、SQL 和依赖声明文件核对 SHA-256，仅启动类变化，其余 298 个保持一致；新增文件仅上述认证测试和独立测试 Schema。

### auth_version 实际检查结果

- `SysUserMapper.incrementAuthVersion(long)` 和对应 XML 的条件主键更新已存在；本轮通过真实 MyBatis XML 验证版本递增后旧 Token 被拒绝，新登录能使用新版本。未发现其现有生产业务调用，不将测试调用描述成已经完成的用户管理功能。
- JWT Filter 和 IdentityService 每次读取数据库中的启用状态、auth_version 和角色；角色及 GrantedAuthority 不使用客户端或 JWT 的角色声明。测试验证 SYS_ADMIN 不隐含 WORKER，普通注册的额外 userId/roles/system 字段不能提升身份。
- 尚未存在的改密、角色管理、禁用管理接口本轮不新增。后续这些写操作必须把业务更新与版本递增放在同一事务；涉及维修人员档案时还须遵守已约定的档案锁协议。
- 禁用状态本身立即拒绝访问；禁用时仍应递增版本，避免重新启用账号后旧 Token 在原有效期内恢复可用。只改角色或密码而不递增版本，也不能声称旧凭证已经撤销。上述生产写入闭环仍待后续管理接口实现。

### 本轮测试与真实结果

- 使用指定 JDK 17.0.20.1、IDEA Maven 3.9.11 和 `D:\maven-repository`，离线执行 Maven，无新依赖、Maven/Surefire 配置修改或网络下载。
- 新测试使用实际 DhuFixApplication 启动配置、AuthController、BCrypt、Mapper XML、SecurityFilterChain 和 IdentityService；强制使用独立 `jdbc:h2:mem:m1_auth_batch`，关闭文件模块及 M4 定时任务，测试进程显式关闭初始管理员初始化。测试夹具仅写入该内存库，不执行项目迁移或连接真实 MySQL。
- 首轮完整启动后卡在 Spring Boot 默认 ResetMocksTestExecutionListener 的 Mockito/Byte Buddy 附加流程。确认附加子进程后，仅停止本轮测试的附加子进程，使其返回 MockMaker 初始化错误；jcmd 线程转储未成功返回，不声称获得线程堆栈。此轮新测试11项错误，原有 JWT 过滤器26项、Token单测1项通过。
- 本测试不使用 Mockito，改为类级显式保留 MVC、依赖注入和上下文清理监听器，未修改全局测试设置。随后发现 H2 缺少 MySQL UTC_TIMESTAMP(3)，以及测试长事务的 MyBatis 一级缓存影响跨请求禁用校验；分别通过独立测试 Schema 时间函数和每次 HTTP 请求独立事务边界修正。未放宽断言或修改生产 SQL。
- 最终 `AuthIntegrationTest`：11项通过，失败0、错误0、跳过0，测试类耗时10.90秒，最后 Maven 总耗时22.853秒，BUILD SUCCESS。覆盖正确/错误密码、不存在用户、禁用后旧Token、版本递增、角色及密码变更配合版本递增、过期/无Token、真实/me、数据库SYS_ADMIN、403、用户隔离、无HTTP会话和普通注册防提权。
- 本轮分次定向验证共38项通过：新认证集成11项、JWT过滤器26项、Token单测1项。后两类已在本轮通过，后续只调整新测试夹具，未重复执行它们；不是声称同一条最终命令运行38项。Maven compile、test-compile阶段均成功。
- 命令：`mvn.cmd -o -Dmaven.repo.local=D:\maven-repository -Dtest=AuthIntegrationTest,JwtAuthenticationFilterTest,JwtTokenServiceTest test`；修正新测试后定向 `-Dtest=AuthIntegrationTest test`。最终报告在 backend/target/surefire-reports。
- 实际 Boot 测试上下文确认默认 UserDetailsService Bean 为0、CurrentActorProvider Bean为1、JWT Filter为1，无 HTTP Basic/表单认证 Filter，默认用户自动配置在排除列表；最终启动日志没有生成密码提示。
- `git diff --check`通过。编译中的既有 M3 varargs 和 MinIO测试弃用API警告未越界处理。未运行完整测试套件、前端测试或构建。

### 限制和后续事项

- 本轮无数据库迁移或现有数据变更、Git提交/推送、M1-06、Refresh Token及前端Token存储修改。
- H2测试时间函数仅用于兼容生产XML，不能替代真实MySQL的事务、时间函数和并发语义验证；未声称新增真实MySQL或浏览器验收结果。
- 未自动重启用户正在使用的后端。启动类排除配置在后端重新启动后生效，现有实例已输出的历史Warning不会因此消失。
- 本批交付后停止，等待下一批指令。第2B/M1-06完成后重新设计持久化登录体验的既有待办继续保留。

## M1-05B2 前端统一身份认证与登录态管理（2026-12-05）

### 实际文件与接口

- 修改 `frontend/src/api/http.ts`、`frontend/src/main.ts`、`frontend/src/router/index.ts` 及本记录。
- 新增 `frontend/src/api/auth.ts`、`frontend/src/types/auth.ts`、`frontend/src/stores/auth.ts`、`frontend/src/router/authGuard.ts`、`frontend/src/router/modules/m1-auth.ts`、`frontend/src/views/auth/LoginView.vue`。
- 新增专属测试 `frontend/src/api/__tests__/http.spec.ts`、`frontend/src/stores/__tests__/auth.spec.ts`、`frontend/src/router/__tests__/authGuard.spec.ts`。
- 登录严格对接 `POST /api/auth/login` 的 username/password，请求成功取得 accessToken、expiresInSeconds；随后携带临时 Token 请求 `GET /api/auth/me`。仅在 /me 成功后建立完整登录态，用户字段仅 userId、username、displayName、roles，全部来自服务端。
- 登录页提供必填校验、密码遮蔽、提交加载态及站内回跳；main.ts 先注册 Pinia，再接入 HTTP 身份回调和路由守卫，最后安装 Router，保证初始导航也受保护。HTTP 模块不反向依赖 Store 或 Router。

### Token 与异常处理

- Access Token 和 currentUser 仅存于 Pinia 内存。未使用 localStorage、sessionStorage、Cookie 或持久化插件；新建应用/Pinia 后没有旧 Token，刷新或关闭页面后须重新登录。
- 不使用 expiresInSeconds 定时清理登录态；后端该字段与实际 JWT 配置可能不一致，暂保留为后续核对事项，不修改已验收后端。
- 每次登录/清理递增 sessionVersion，HTTP 请求记录发送时版本。当前会话普通请求的 401 只清理、提示和导航一次；旧版本 401 不影响新会话。登录 401 和登录期间 /me 401 不调用全局失效导航，/me 失败由登录流程清理临时状态。
- 403、500、503、网络故障不清理已有会话；登录建立过程的 /me 失败仍清理临时身份。logout 仅清除本页内存，不宣称已实施服务端撤销。
- 保留唯一 Axios 实例及默认导出、request<T> 的 data 解包、200+null 和 Blob 行为；HTTP 错误保留原 AxiosError，统一响应体业务错误构造携带真实 response 的 AxiosError，保留 status、data、headers 及可选 traceId，不新增 traceId 传播规范。

### 路由与成员兼容性

- /login 匿名访问，其他路由默认认证，保留显式 public 路由；复用 M4 已有 meta.roles，未对没有角色元数据的 M3 路由猜测权限。
- 回跳只允许存在且当前角色可访问的站内路由，拒绝外部 URL、协议相对地址、反斜杠、控制字符、不合法编码、未知路由和登录页循环。默认优先进入角色允许的 /quality/workbench，其次 /maintenance/tasks。
- 未修改 M2/M3/M4 页面、布局、业务路由或后端代码；M4 的 409/429、错误响应和 Blob 下载调用方式保持兼容。业务页面原有的独立错误提示仍可能与公共提示重复，本阶段没有越界修改这些页面。

### 验证结果

- `npm run test -- src/api/__tests__/http.spec.ts src/stores/__tests__/auth.spec.ts src/router/__tests__/authGuard.spec.ts`：3 个文件通过；HTTP 16、Store 14、Guard 26，共 56 项通过，失败 0。测试使用真实 Axios 实例的测试 adapter、真实 Pinia 和内存 Router，无后端网络或数据库操作。
- 覆盖登录与 /me、临时身份失败清理、内存重建、不访问持久化 API、Bearer、并发及旧会话 401、403/服务端/网络故障、Axios 错误上下文、Blob/null、角色守卫及安全回跳。未知路由拒绝测试产生预期的 Vue Router 未匹配警告。
- `npm run typecheck`：退出码 0。`npm run build`：退出码 0；既有 index、analytics 超过 500 kB 的 chunk 警告仍在，未进行范围外优化。
- `git diff --check`：通过。对开发前记录的 285 个受保护源码、SQL 和依赖声明文件进行 SHA-256 核对，无变化；package.json 的既有用户修改原样保留，package-lock.json 未由本阶段改动。
- 本阶段未执行 npm ci/install，未新增依赖，未运行完整测试套件、数据库迁移或 Git 提交/推送。
- 尚未进行真实浏览器及真实后端联调；组件渲染、实际刷新/关闭/重新打开行为和真实账号跨页面流程仍需实机验收。内存 Router/新 Pinia 测试不替代浏览器实测。前端路由限制不替代后端权限校验。

### 第2B完成后的持久化登录体验（明确后续待办）

- 待 Refresh Token 生命周期、轮换、退出撤销及相关安全机制完成后，重新设计并实现安全的持久化登录体验；评估 Refresh Token 的存储、传输、轮换、撤销以及 HttpOnly、Secure、SameSite Cookie 等方案的适用性，不提前冻结存储技术。
- 实现页面刷新后的登录态恢复，保证退出、Token 过期、凭证撤销和账号禁用能够正确清理身份；补充安全测试及浏览器刷新、关闭、重新打开测试。本待办不得因当前采用纯内存方案而删除。
- 本阶段交付后停止，等待验收，不进入第2B或其他阶段。

## M1-04A 文件上传与私有对象存储基础（2026-12-05）

### 交付内容

- 新增 files 模块的 FileStorageProperties、MinioStorageConfig、ObjectStorageClient/MinioObjectStorageClient、FileMetadata/Mapper/XML、ImageValidationService、FileMetadataWriter、FileUploadService、FileController、FileUploadExceptionHandler、FileInfo 和完整 FileStorageService 契约声明。
- 04A 生产上传入口为 `POST /api/files/upload`，multipart 字段为 `file`，Controller 从现有 ActorAccessor 取得身份，返回 ApiResponse<FileInfo>。客户端 owner_id/userId/system 参数不参与所有者赋值。
- 完整 FileStorageService 保留总体契约三个方法；本阶段没有注册该完整接口的 Bean，内部 FileUploadService 提供真实上传，不提供 bind/accessUrl 的空实现。
- 仅接受真实 JPEG/PNG，扩展名和客户端 MIME 不作为格式判断依据。原始内容按流限制至 5 MiB，尺寸及配置像素上限检查在完整解码之前；PNG 检查块 CRC 和 IEND，拒绝损坏/截断。新像素画布重新编码移除 EXIF，最长边 1600px 并保持比例，不生成缩略图。
- Key 为 uploads/ 加 32 字节 SecureRandom 生成的 64 位十六进制和安全格式后缀；不使用原始文件名。FileInfo.size 与元数据 size 均为重新编码后实际存储字节数。
- 新增 01d_file_metadata.sql，仅包含总体字段及通用 created_at/updated_at，无业务种子。BIGINT 使用全组规范；object_key VARCHAR(128) 容纳当前 76 字符 Key；media_type VARCHAR(32) 容纳两种 MIME；binding_state VARCHAR(16) 只约束 UNBOUND。字段全部非空，保证所有对象具有所有者、类型、大小和过期时间。后续绑定状态、归属字段、删除规则需另阶段评审。

### 配置与安全

- pom 固定 MinIO Java SDK 8.6.0，application.yml 和 .env.example 新增文件模块部署项。文件模块默认禁用，关闭时不注册存储客户端、上传服务或上传路由。
- 显式启用后，endpoint、bucket、正数 max-pixels、正数 unbound-ttl 缺失/非法即启动失败。没有生产像素上限或过期时长默认值。
- MINIO_ACCESS_KEY、MINIO_SECRET_KEY 只通过 System.getenv 读取，不存入配置属性对象、源码默认值或日志。
- 启用时与每次 put 前检查桶存在及策略。本实现只接受无桶访问策略的已有私有桶；任何非空策略（包括可能仍为私有的限制策略）均保守拒绝，需要后续评审再放宽。策略读取失败也拒绝服务。不创建桶、不修改策略。
- 仅存储 put/delete，未注册文件读取/URL路由，未生成公开或签名URL。一个工单最多6张附件仍由 M2 的业务入口限制。
- 文件模块启用时设置 Servlet 单文件5 MiB、请求6 MiB（含multipart边界和头部）上限，服务内再次检查真实流字节数。文件专属 Advice 处理超限413与缺失file字段400，不改现有身份和公共异常代码。

### 事务与补偿

- FileUploadService.upload 使用 NEVER，拒绝加入调用方已有业务事务，确保独立上传不会因后续工单回滚留下未明确处理的对象。
- 文件验证及对象上传后，通过另一个 Spring Bean 的 FileMetadataWriter.save 使用 REQUIRES_NEW 提交元数据。代理提交成功后才返回 FileInfo。
- 上传失败（包括服务端可能已写入的超时）、元数据插入或提交失败均按本次随机 Key 尝试补偿删除，接口返回503。
- 删除也失败时输出 ERROR 事件 FILE_UPLOAD_COMPENSATION_FAILED，含 objectKey、ownerId、上传/删除异常类型，便于按应用日志追踪人工处置；不新增错误业务表、不记录凭据和签名URL。自动重试/清理不在04A范围，日志持久留存依赖部署日志配置。

### 验证证据与限制

- JDK17 下 Maven compile 为 BUILD SUCCESS。
- 定向命令为 `mvn.cmd -Dmaven.repo.local=D:\maven-repository -Dtest=ImageValidationServiceTest,FileStorageServiceTest,FileModuleConfigurationTest,MinioObjectStorageClientTest,FileControllerTest test`。
- 最终共42项，ImageValidationServiceTest 18、FileStorageServiceTest 11、FileModuleConfigurationTest 4、MinioObjectStorageClientTest 4、FileControllerTest 5；失败0、错误0、跳过0，BUILD SUCCESS。
- 专属 H2 Schema 仅 file_metadata，存储替身只在 src/test。真实 Spring事务/MyBatis插入与提交前注入失败验证了补偿路径；真实SDK使用测试HTTP拦截器验证私有桶检查、PUT、DELETE及拒绝公开策略，无真实网络/MinIO操作。
- 最初本地HTTP测试服务因环境禁止回环连接失败，改用测试HTTP拦截器，保留协议及安全断言。
- 路由测试发现原有 GlobalExceptionHandler 将 NoHandlerFoundException 映射为500。本阶段不改公共行为，URL缺失测试使用独立文件控制器路由探针，保留404及无handler断言。正常上传和错误响应测试继续接入现有公共Advice；此调整不宣称修复了全局404行为。
- 未运行完整测试套件、真实MySQL迁移或真实MinIO验证。SDK HTTP替身不证明实际桶的匿名拒绝策略；真实网络故障、未知提交结果和进程中断后的恢复仍待集成验证。
- 原有220个源码、Mapper和测试资源文件哈希未变化，保留第2A、M1-03A/B及M2/M3/M4代码。当前只修改pom、application.yml、.env.example及本记录，并新增文件模块源码、DDL和测试。
- 04B依赖M2交付 requireVisible、fileId→工单归属查询、附件用途权限以及 attach真实实现，并共同确认绑定状态、共享事务及清理竞争规则。本阶段结束后停止。

### 部署参数

| 环境变量 | 含义 |
|---|---|
| FILE_STORAGE_ENABLED | 默认false，显式true才启用 |
| MINIO_ENDPOINT / MINIO_BUCKET | 已有私有存储地址与桶 |
| MINIO_ACCESS_KEY / MINIO_SECRET_KEY | 进程环境凭据，无默认值 |
| FILE_MAX_PIXELS | 必填正整数像素上限 |
| FILE_UNBOUND_TTL | 必填正数Duration，例如ISO-8601期限格式 |

expires_at、created_at、updated_at 使用现有UTC Clock；.env.example只是参数说明，需要部署工具将值注入进程环境，应用不自动读取本地.env文件。

## M1-03B 维修人员目录与容量管理（2026-12-04）

- 交付 `WorkerDirectoryService.findEligible(long,long)`、`lockAndReserve(long,long,long)`、`release(long)`，保持总体契约签名。
- 新增 WorkerCandidate、WorkerProfile、WorkerSkill、WorkerArea、WorkerProfileMapper/XML、服务实现、独立 H2 Schema、两个专属测试类及 `01c_worker_directory.sql`。
- 候选必须有启用账号和数据库 WORKER 角色、在岗、匹配技能、覆盖有效三级报修地点且有剩余容量；区域支持校区/楼栋/末级，多区域不重复。
- proficiency 为 0–100，0 分仍具备技能资格。base_location_id 可空，非空须为启用校区下的启用楼栋。distanceMeters 返回 null；qualityScore 按总体契约 §6.2 使用中性值 80，M2 独立查询 M4 补充评分。
- 容量修改使用 MANDATORY、先 SELECT FOR UPDATE 锁档案，再以锁定读取复验当前资格，条件 UPDATE 修改负载。事务、数据库异常传播，不转换为资格不匹配。
- release 对不存在或零负载抛出 409。M1 防负数，M2 在工单状态/版本检查中防同单重复释放；该方法不提供工单级幂等。
- 锁协议为工单→档案，多个 workerId 升序调用容量方法并持锁至外层提交。技能、区域、在岗、容量、关联账号和角色的后续管理写入也须先锁对应档案，再改关联行；多档案按 ID 升序。不得先锁账号后反向锁档案。当前未新增管理写接口或更改身份认证代码。
- DDL 仅涉及三张 M1 表，user_id 唯一，容量及技能范围由 CHECK 约束，on_duty 默认 false，capacity 无默认值。跨表逻辑关系和基准位置由资格查询校验，正式管理写入后续实现。
- JDK 17 Maven compile 为 BUILD SUCCESS。定向测试 WorkerDirectoryServiceTest 28 项、WorkerCapacityTransactionTest 22 项、原 DictionaryServiceTest 29 项，合计 79 项通过，失败/错误/跳过均为 0，BUILD SUCCESS。
- 初次测试编译遇到 JUnit assertFalse 重载与 TransactionTemplate 泛型推断冲突，已通过显式 Boolean 泛型修正，无断言放宽。
- 并发测试仅使用独立 H2 内存库，验证基础预留/释放竞争和档案锁内角色变更。尚未执行真实 MySQL DDL、REPEATABLE READ 当前读、锁范围、死锁或多工单联调验证。
- M2 通过 Spring Bean 在工单事务中调用；预留成功后后续业务失败、或转派部分容量操作失败，必须回滚整个事务。实际部署需另行安排迁移及真实人员数据准备。
- 本阶段未修改 M1-03A、第2A身份认证及 M2/M3/M4 文件，未实现 REST、前端或 M4 增量接口。

## M1-03A 字典服务第一阶段（2026-12-04）

- 交付 `DictionaryService.isValidLocation(long)` 与 `isActiveCategory(long)`。
- 位置校验要求三级末级节点及楼栋、校区全部启用，层级正确且校区无父节点；支持房间和公共区域。
- 故障分类仅在记录存在且状态为 ENABLED 时有效。
- 新增字典实体、Mapper、XML、服务实现及 `sql/migrations/01b_dictionary.sql`。DDL 仅涉及 campus_location、fault_category，无业务种子数据；包含总体契约通用时间字段。
- 新增独立 H2 Schema 和 DictionaryServiceTest，使用真实 MyBatis XML，不依赖其他模块 Schema 或身份测试替身。
- JDK 17 下 Maven compile 为 BUILD SUCCESS。专属测试 29 项通过，失败 0、错误 0、跳过 0，BUILD SUCCESS。
- Spring 独立测试上下文验证 DictionaryService 和 DictionaryMapper 各一个 Bean。查询只读，每次使用单条 SQL 完成校验，无写事务或行锁。
- 未执行真实 MySQL 迁移，MySQL DDL 兼容性尚无真实执行证据。跨行父子关系由查询验证，DDL 只约束单行层级、状态及父节点是否为空。
- 可供 M2 注入调用；实际业务环境调用前需由用户安排数据库迁移及真实字典数据准备。
- 保留既有第2A修改；本阶段未修改身份认证或 M2/M3/M4 业务文件。
