# M1 最终独立任务盘点与前端交付

> **当前 B1 方案更新（2026-12-10）：** M1 文件存储已从 MinIO 适配器切换为 Java NIO 本地私有磁盘适配器；不再要求 MinIO 服务或 SDK。完整 `FileStorageService` 生产 Bean、M2 附件绑定/归属授权和 G1 清理并发协议仍未完成。当前 B1 代码尚待本机 Maven 编译与测试，不把旧 MinIO 测试报告作为新实现证据。

日期：2026-12-08。分支：feature/m4-quality。依据两份正式设计文档、M4补充契约及当前源码、Surefire报告、M1交付与验收记录。G1评审提案不视为冻结。本文区分源码、自动化、真实环境及浏览器证据，不等同全项目验收通过。

## 最新主导航修正与已批准增量

首页仍为既有M3Layout；只在原四项左栏菜单中追加一个基础服务一级入口。顶部基础服务链接已移除，/m1及旧/m1/home重定向个人信息，不另起第二首页。M1品牌DHU Fix，内部三项菜单，测试上传作为管理员次级入口；M4与M3业务页面/路由不改。位置目录分Tab并以真实上级名称展示。详细本轮清单和结果见交付记录，附件要求优先于下文前批历史描述。

本轮额外发现DictionaryWriteService缺少创建时启用状态复验，已获用户明确批准后只在原事务补父级/祖先检查；新增3项停用上级测试通过。未改变冻结DTO、改名行为或表结构。2026-12-10 B1 已将存储实现改为本地私有磁盘；multipart Bean仍保留5MiB/6MiB限制，配置和测试已同步，待本机运行验收。

## M1-01至M1-07

下表“既有证据”为本轮读取的历史记录/报告；本轮新执行结果单列。

| 模块 | 实际代码能力 | 既有自动化证据 | 真实MySQL与浏览器证据 | 缺口及可独立性 |
|---|---|---|---|---|
| M1-01 部分完成 | Boot3.3.4/JDK17、MyBatis-Plus/XML、Hikari、事务、健康与启动校验。不是Actuator，而是现有HealthController/DatabaseHealthProbe | HealthInfrastructureTest9、StartupFailure4、StartupIntegration1 | 历史真实MySQL连接和匿名健康200；本轮隔离后端正常启动、查库登录及个人信息显示 | 完整系统环境编排/迁移汇总不能代替其他成员交付；不需要重写健康检查 |
| M1-02 部分完成 | 数据库BCrypt登录、JWT签名/过期/用户状态/auth_version、数据库角色、注册REPORTER、真实/me、改密与账号级退出撤销、受控初始化；默认内存用户已排除 | AuthIntegrationTest20、JwtAuthenticationFilterTest26、JwtTokenServiceTest1；Credential相关覆盖在AuthIntegrationTest | 历史正式管理员真实登录/角色/Bearer/403；本轮隔离管理员登录、个人页显示真实ID与SYS_ADMIN | 用户/角色管理HTTP仍缺，不能做前端授权页面；注册DTO长度/BCrypt72字节边界缺少完整后端约束；登录VO.expiresInSeconds固定900而签发TTL可配置。本轮登记，不改后端 |
| M1-03 已完成独立交付范围 | 字典查询/批量/详情/分页/创建/改名/启停，人员目录/创建/在岗容量/基准/技能/区域，候选与MANDATORY容量服务 | 已有完整H2回归198，不冒充本轮新跑 | 已有隔离MySQL19及最后浏览器CRUD/404；详见m1-03-acceptance-report。本轮只读目录/弹窗渲染 | G1映射/校区管理员范围、M2工单级释放幂等及调用方联调仍待合作。无自定义排序字段，不擅自迁移。本轮仅页面展示调整，不重新开发服务 |
| M1-04 部分完成 | 已新增 LocalDiskObjectStorageClient，本地私有目录、随机对象键、原子写入、受控流读取/删除；保留图片验证、MySQL元数据和补偿链路；MinIO SDK/配置/适配器已移除 | 历史 MinIO 方案的48项测试不作为本次本地存储测试证据；本次新增 LocalDisk 专项测试与配置测试，尚待本机 Maven 运行 | 尚未在用户 Windows 环境完成目录 ACL、真实上传/读取和文件 MySQL 事务手动验收 | FileStorageService完整生产Bean、bind/accessUrl授权HTTP未完成，依赖M2归属/附件、G1状态/事务/清理协议；单机本地存储不支持多实例共享 |
| M1-05 部分完成 | ApiResponse(code/message/data)、PageResult、MVC异常映射、Security401/403与依赖500/503分类；唯一Axios，Blob错误安全解析、401会话版本隔离、Pinia内存Token；本轮补M1布局及页面 | GlobalExceptionHandlerTest43；本轮前端98，详下 | 既有认证及M1-03浏览器证据；本轮登录/注册校验/个人/安全/目录/上传空态实际渲染 | traceId/MDC/请求头/日志规范待G1；M4自身菜单与重复错误提示由其维护；不改成功结构、Blob或null行为 |
| M1-06 未实现 | 未发现Redis依赖/配置/客户端、字典缓存、Refresh Token、轮换、Lua/AOP限流实现。M4 UrgeRateLimitGateway只是SPI，测试Stub不是生产限流 | 无Redis/限流/刷新自动化证据 | 无真实Redis验收 | 需要外部Redis及G1公共限流规范、安全传输决策；本轮不进入。既有数据库auth_version退出撤销属于M1-02，不等于完整Refresh生命周期 |
| M1-07 部分完成 | 重编码/EXIF移除/1600边、纯内存320缩略图；SpringDoc2.6.0默认关闭，运行说明已交付 | ThumbnailServiceTest24+ImageValidationServiceTest18；OpenApiEnabled/Disabled各1 | 历史真实Swagger开启/恢复关闭及健康200；既有53操作46路径只是当时扫描快照，不保证新增接口后数量恒定 | 缩略图持久化/授权/清理待M2/G1；Docker Compose未实现。可独立准备编排文档，镜像和外部服务另批批准；不虚构缩略图HTTP |

## 本轮独立前端交付及真实接口

| 页面 | 路由与接口 | 认证及边界 |
|---|---|---|
| 注册（新增） | /register → POST /api/auth/register，username/password/displayName，成功data=null | public策略不带已有Bearer，只能由后端授REPORTER；确认密码仅前端校验、不发送；成功返回登录，不自动构造身份 |
| 个人信息（新增） | /account/profile → GET /api/auth/me | 所有已登录用户；userId/username/displayName/roles完全来自服务端。无编辑接口，不做假保存 |
| 图片上传（新增） | /files/upload → POST /api/files/upload，FormData唯一file部分；返回fileId/mediaType/size | 所有已登录用户；不发送ownerId。前端5MiB/JPEG/PNG快速检查，服务端内容/像素校验仍权威；本地ObjectURL预览及时释放，不是永久URL或授权读取。模块关闭404明确提示，不假装上传成功 |
| 登录（完善） | /login → POST /api/auth/login，再GET /api/auth/me | 保留Token纯内存及服务端roles；增加注册入口，不修改认证Store/HTTP拦截器 |
| 账号安全（完善） | /account/security → PUT /api/users/me/password、POST /api/auth/logout | 保留既有服务端撤销；改密失败保留输入，成功离开页面；退出失败不追加第二个弹窗，不声称服务端撤销已成功 |
| 目录（展示完善） | /admin/system/directory → 原system.ts所有既有字典/人员接口 | SYS_ADMIN；创建/改名/启停/容量/技能/区域/档案业务逻辑与字段不变。补加载失败状态、Empty、人员列最小宽度及M1专用布局 |

新增M1Layout仅包裹M1受保护路由；与M4一致的230px深色侧栏、60px顶栏、20px内容内边距、Element Plus主色和卡片。首批未改共享App；本次后续交互批次已获准最小替换App导航，详见交付记录。M3/M4布局/业务路由/页面、认证Store与后端仍保持不变。

### 兼容性及已确认问题

- 当前生产源码仅api/http.ts调用axios.create一次；所有模块API复用它，无新增持久化插件、localStorage/sessionStorage/Cookie Token。M4 meta.roles保留；M3不添加角色限制。
- 本轮98项前端测试覆盖Bearer、会话隔离/并发401、403/500/503不清会话、原AxiosError、Blob/null/data解包，并加入注册/上传DTO、路由与真实组件SSR。SSR是组件结构检查，不等同浏览器表单提交测试。
- 未发现PageHeader/Sidebar/DataTable等自定义公共组件或全局设计Token目录；复用Element Plus现有组件和变量，未为视觉统一重构共享组件。M4预览页demoOrder.currentUserId=2001等演示数据只读记录，未复制到M1。
- M4现有菜单项不按所有meta.roles隐藏，可能出现可见但路由拒绝；属于M4页面，不越权修改。其业务错误重复提示需所属成员清理。共享顶端旧链接已在用户补充批准下替换为基础服务入口/用户名菜单，不扩展M3/M4布局。
- 主路由未配置前端未匹配路径兜底页面；已登录访问错误地址可能显示空内容。后端404映射不等于前端404页。共享路由兜底及跨模块导航设计留作后续小批次，不在本轮重构全站壳。
- 文件5MiB是业务限制；进一步核对文件模块启用时由LocalDiskStorageConfig注册multipart Bean设置5MiB/6MiB，不能只因application.yml未写就误判缺失。本地私有目录的真实写入验收仍待环境，与此配置是否存在分开判断。
- 没有文件查询/绑定/授权读取/删除HTTP，也无缩略图HTTP。页面只上传和本地预览；不新增文件ID直读入口。
- 个人资料编辑、角色管理、限流面板没有实际后端接口，登记后续，不增加不可用按钮。

## 本轮测试与实际环境

| 类别 | 本轮执行结果 |
|---|---|
| 前端Vitest | 5文件98项通过：m1Endpoints11、m1Pages7、authGuard30、http33、auth Store17；失败0。修正SSR测试ID provider后仅重跑受影响7项通过，不重复累计 |
| 后端定向H2/MockMvc | AuthIntegrationTest20 + FileControllerTest5 + GlobalExceptionHandlerTest43 = 68通过，失败/错误/跳过0，BUILD SUCCESS；不是MySQL或用户Windows本地目录验收 |
| 后端编译 | 上述test生命周期实际执行compile、test-compile，BUILD SUCCESS，无源码修改 |
| 前端构建 | typecheck、build通过；后续视觉定向修正后再次执行最终构建，保留现有大chunk警告，不调高阈值 |
| 真实环境 | 只读核验既有隔离库及实例，启动独立8082→5174验收链路；初始化、调度、文件模块、文档及开发身份均关闭，没有SQL迁移或业务数据写入，没有Redis联调；文件模块未启用 |
| 浏览器 | 原生Chrome真实检查M4参考布局及M1登录、注册空表单校验、个人信息真实角色、安全、上传空态、字典列表及创建弹窗（不保存）。约1536×900桌面截图通过工具展示，未落盘伪造截图路径。更多桌面尺寸/手机、长名称及新表单提交仍交用户手动验收 |

## 修改文件与后续顺序

### 本轮交互优化精确文件清单

5个新增、17个修改（其中4份文档），按本轮开始前SHA256基线比较；无文件删除，后端源码及M3/M4文件哈希保持。

- 修改：`docs/M1-frontend-manual-test-guide.md`
- 修改：`docs/M1-frontend-design-consistency.md`
- 修改：`docs/M1-final-independent-task-inventory.md`
- 修改：`docs/m1-delivery-record.md`
- 修改：`frontend/src/views/__tests__/m1Pages.spec.ts`
- 新增：`frontend/src/views/system/M1HomeView.vue`
- 修改：`frontend/src/views/system/DirectoryManagementView.vue`
- 修改：`frontend/src/views/files/FileUploadView.vue`
- 修改：`frontend/src/views/auth/LoginView.vue`
- 修改：`frontend/src/router/__tests__/authGuard.spec.ts`
- 修改：`frontend/src/router/modules/m1-system.ts`
- 修改：`frontend/src/router/authGuard.ts`
- 修改：`frontend/src/layouts/M1Layout.vue`
- 新增：`frontend/src/composables/__tests__/locationParents.spec.ts`
- 新增：`frontend/src/composables/__tests__/accountMenu.spec.ts`
- 新增：`frontend/src/composables/useLocationParents.ts`
- 新增：`frontend/src/composables/useAccountMenu.ts`
- 修改：`frontend/src/App.vue`
- 修改：`frontend/src/api/__tests__/m1Endpoints.spec.ts`
- 修改：`frontend/src/api/system.ts`
- 修改：`frontend/src/api/http.ts`
- 修改：`frontend/src/api/files.ts`

### 前批盘点与后续路线

2026-12-08后续交互批次：新增M1HomeView、useAccountMenu/useLocationParents及其专项测试；修改App导航（已获明确批准）、M1Layout/路由默认首页、Login居中入口、目录级联选择、上传404按请求配置提示及相关测试。复用GET /api/dictionaries/locations及parentId分页参数，无需后端增量。本批118个不同用例最终均通过，typecheck/build通过；与上文首批98/68分开记录，不累加为同一次套件。公共HTTP仅新增可选错误文案配置，原AxiosError/response.data/状态码与401隔离语义保持。独立依赖事项未变化，未进行本地文件存储真实写入验收。

新增frontend/src/api/files.ts、layouts/M1Layout.vue、views/auth/RegisterView.vue、ProfileView.vue、views/files/FileUploadView.vue、api/__tests__/m1Endpoints.spec.ts、views/__tests__/m1Pages.spec.ts。

修改frontend/src/api/auth.ts、types/auth.ts、router/modules/m1-auth.ts、m1-system.ts、router/__tests__/authGuard.spec.ts、views/auth/LoginView.vue、AccountSecurityView.vue、views/system/DirectoryManagementView.vue。

新增本文、M1-frontend-manual-test-guide.md、M1-frontend-design-consistency.md；更新m1-delivery-record.md。无后端/配置/SQL/依赖改动，不提交或推送。

推荐下一步：先按手动指南验收新增前端；再定向收尾注册后端参数及multipart配置、TTL响应一致性；确认用户角色管理范围后再补其后端与前端；M2/G1冻结文件授权/绑定/清理协议后补文件闭环；Redis环境和安全决策明确后实施M1-06。M1-06完成刷新、轮换、撤销与安全传输后，必须重新评估并实现持久化登录体验（HttpOnly/Secure/SameSite等待评估，不预定技术），补刷新/关闭/重开/退出/禁用测试。纯内存Token不等于永久取消该待办。
