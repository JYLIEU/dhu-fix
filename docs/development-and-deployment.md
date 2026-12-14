# DHU-FIX 开发与部署运行说明

本文按当前仓库代码核对，不表示全部业务模块已经联调完成。本文命令供操作者核对后执行；编写本文件期间没有执行数据库迁移、正式数据写入或真实本地文件存储联调。

## 环境与版本

| 项目 | 仓库配置或本机验证值 |
|---|---|
| Java | pom指定17；本机JDK 17.0.20.1，目录`D:\jdk-17\jdk-17.0.20.1+1` |
| Maven | 无Maven Wrapper；现有IDEA Bundled Maven 3.9.11 |
| Spring Boot / MyBatis-Plus | 3.3.4 / 3.5.7 |
| SpringDoc | 2.6.0；官方矩阵对应Boot 3.3.x：https://springdoc.org/v2/faq.html |
| MySQL | 仓库目标8.x；此前只读验证本机8.0.44，本批未重新连接 |
| Node / npm | 本批终端为26.13.1 / 11.20.0；项目未锁定Node/npm版本，不能将此值视为项目强制版本 |
| 前端 | Vue 3.5.12、Pinia 2.2.4、Router 4.4.5、Axios 1.7.7、Vite 5.4.8 |

现有Vite包声明Node支持`^18.0.0 || >=20.0.0`；这是依赖兼容范围，不是要求部署旧版运行时。前端使用现有package-lock.json和`npm ci`，不以`npm install`改写锁文件。后端使用现有pom和本地仓库；首次增加的依赖需要网络下载。

项目没有独立前后端启动脚本，也没有自动加载根目录.env的代码。`.env.example`是配置清单，复制成.env不等于变量已注入；在PowerShell或IDEA Run Configuration中设置。禁止把密码放在命令历史、文档、提交或日志中。

## 数据库准备与迁移核对

目标是已有MySQL8实例和`dhu_fix`数据库。新环境由操作者确认实例后人工创建数据库，例如`CREATE DATABASE dhu_fix CHARACTER SET utf8mb4;`，使用独立应用账号授予必要权限；不要删除、重建已有库。

仓库没有Flyway/Liquibase执行器或迁移历史表。应用启动不自动执行`sql/migrations`。以下仅为文件依赖顺序，**不是全库已执行清单，也不是一键重跑指令**：

1. `01_system.sql`：账号、角色、关联及角色初始化。
2. `01b_dictionary.sql`：位置、故障类别。
3. `01c_worker_directory.sql`：维修档案、技能和区域；先具备账号及字典。
4. `01d_file_metadata.sql`：文件元数据。
5. `01e_worker_profile_m2_compat.sql`：把 `worker_profile` 扩展为 M1/M2 并集列（`base_location_id`、`created_at`、`updated_at` + `category_id`、`location_id`、`proficiency`）。必须在 01c 之后、02 之前执行，否则 01c 与 02 的同名建表定义只能二选一。
6. `02_workorder.sql`：M2 工单、流转、附件关联、派单记录、派单配置、幂等命令与维修人员档案；依赖 01/01b/01c。
7. `03_inventory.sql` → `03b_maintenance.sql`：后者文件头明确要求前者已执行。
8. `04_quality.sql`：质量、通知、SLA和审计；文件头仍标记草案，部署前须核对成员冻结情况。
9. `05_order_phase_sla.sql`：M2 工单阶段 SLA 快照表 `order_phase_sla`，用于历史阶段达标率与规则版本追溯；依赖 `02_workorder.sql`。
10. `06_dispatch_command_expected_version.sql`：为 `dispatch_command` 追加 `expected_version`，支持同一命令标识携带不同参数的拒绝，依赖 `02_workorder.sql`。

M2 建表迁移已在 `feature/m2-dispatch` 合并 `origin/main` 后纳入仓库；仅当该分支已合入时才可按上述顺序执行。`02*`、`03*`和`04*`属于其他成员，须由其确认，不擅自代替他们改变迁移或初始化业务数据。部分脚本没有IF NOT EXISTS，重复运行可能失败，不能用错误忽略方式冒充已应用。

已执行情况应结合部署记录和只读结构查询核对，不只看应用能否启动：

```sql
SELECT VERSION(), DATABASE();
SHOW TABLES;
SHOW CREATE TABLE sys_user;
SHOW CREATE TABLE worker_profile;
SHOW CREATE TABLE file_metadata;
SELECT role_code, role_name FROM sys_role ORDER BY role_code;
```

只查看有权查看的结构/角色信息，不输出密码哈希或其他私密数据。不要运行`docs/experiments`种子/清理脚本来准备正式库。测试profile会初始化H2测试Schema，只用于测试，不用于生产。

## 后端配置与启动

以下PowerShell使用当前已验证工具路径；其他机器换成其实际路径，不安装或复制IDEA目录：

```powershell
$env:JAVA_HOME='D:\jdk-17\jdk-17.0.20.1+1'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
$mavenCommand='D:\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3\bin\mvn.cmd'
Set-Location 'D:\DHU-FIX\backend'
& $mavenCommand '-Dmaven.repo.local=D:\maven-repository' compile test-compile
& $mavenCommand '-Dmaven.repo.local=D:\maven-repository' spring-boot:run
```

运行前通过IDEA环境设置或安全输入提供DB_USERNAME、DB_PASSWORD、JWT_SECRET。JWT_SECRET不得为空或少于32字符，应为安全生成的随机密钥。不要使用测试配置中的密钥。`INITIAL_ADMIN_ENABLED`日常保持false。打包使用`mvn package`会执行当前配置包含的Test和IT；完整测试可能涉及其他模块，不能假设生产数据库适合运行测试。专属测试使用`-Dtest=具体测试类 test`；未在本批验证可执行Jar部署。

| 环境变量 | 默认及用途 |
|---|---|
| DB_HOST / DB_PORT / DB_NAME | localhost / 3306 / dhu_fix |
| DB_USERNAME / DB_PASSWORD | 空；必须注入有效应用凭据 |
| DB_CONNECTION_TIMEOUT_MS | 3000，连接池借用等待 |
| DB_VALIDATION_TIMEOUT_MS | 2000，须小于借用等待且满足Hikari范围 |
| SERVER_PORT | 8080 |
| JWT_SECRET | 空；启动时强制校验，不记录真实值 |
| JWT_ISSUER | dhu-fix |
| JWT_ACCESS_TTL_SECONDS | 900秒，可配置；现有登录VO的expiresInSeconds仍固定900，非默认TTL部署须注意这一既有差异，本批未修改认证业务 |
| API_DOCS_ENABLED | false；显式开启后匿名提供API文档 |
| DEV_ACTOR_ENABLED / DEV_ACTOR_USER_ID / DEV_ACTOR_ROLES | false / 0 / 空；真实认证环境保持关闭，不用开发身份冒充用户 |
| INITIAL_ADMIN_ENABLED / INITIAL_ADMIN_USERNAME / INITIAL_ADMIN_PASSWORD | false / 未设置 / 未设置；一次性受控初始化 |

标准Spring属性也可通过进程环境变量或命令行配置，例如`SPRING_DATASOURCE_URL`。当前开发JDBC URL使用`useSSL=false`，不能据此宣称已满足生产TLS配置；生产由部署方配置加密连接及网络边界，不打印含敏感参数的URL。

M2 派单默认不启用 Redis 分布式锁，按单机部署运行，并发安全由 MySQL 行锁与 `version` 条件更新保证。只有多实例部署时才设置 `dhu-fix.dispatch.redis-lock.enabled=true` 并配置 `spring.data.redis.*`；此时 Redis 不可用会拒绝派单（503），不降级为无锁（`OrderLockServiceTest` 覆盖该开关）。

M4定时任务默认启用；无需后台任务的受控开发运行可设置Spring属性`dhu-fix.m4.scheduling.enabled=false`（例如IDEA程序参数）。本批专属测试明确关闭该调度，不改变其业务实现。

启动时先初始化Spring、安全链及Mapper，再执行只读数据库连接检查；失败则启动中止。Hikari也可能提前报告配置或连接故障。不要通过忽略数据库/JWT错误让应用“成功启动”。

### 初始管理员

仅在没有管理员的新环境中，经操作者授权，将INITIAL_ADMIN_ENABLED显式设为true，并安全提供用户名及至少8字符密码。服务端使用BCrypt写入并授予SYS_ADMIN；已有管理员或用户名时拒绝重复初始化。没有公开HTTP初始化接口。成功后关闭开关并移除密码环境变量，再按正常方式启动；已有管理员的环境不要重做初始化。本批不执行这一写入流程，也不提供账号或密码默认值。

## 前端启动和构建

```powershell
Set-Location 'D:\DHU-FIX\frontend'
npm ci
npm run dev
# 验收或发布构建
npm run typecheck
npm run build
```

安装失败先检查代理/权限，不自行换源或清理他人成果。已有node_modules且本批不更改依赖时无需重复安装。Vite开发端口通常5173，若被占用以控制台实际端口为准。

`frontend/.env.example`可复制为`.env.local`；Vite会加载前端目录环境文件。默认`VITE_API_BASE_URL=/api`，现有Vite代理将/api转发至`http://localhost:8080`。后端改端口时需同步代理配置，不能只改浏览器URL。生产静态站点须配置同源/api反向代理及SPA history回退；这些部署设施不在本批自动创建。

VITE_变量会进入浏览器构建，不可放密钥。M4 API存在VITE_USE_MOCK开关；真实联调不设置为true，Mock页面不作为真实接口验收证据。

## API文档

本批新增SpringDoc自动扫描`com.dhu.fix`下、路径/api/**的当前启用Controller，不修改业务签名。默认关闭文档；仅受控开发环境设置`API_DOCS_ENABLED=true`后重启后端：

- Swagger UI：`http://localhost:8080/swagger-ui.html`（跳转到/swagger-ui/index.html）。
- OpenAPI JSON：`http://localhost:8080/v3/api-docs`。
- OpenAPI YAML：`http://localhost:8080/v3/api-docs.yaml`。

开启时以上文档及UI资源允许匿名访问，**生产必须保持false**，不得无审批公开。关闭时相关路径由安全链拒绝；不是通过隐藏导航链接保护。没有自动识别生产网络的机制，部署方必须检查有效配置，避免环境变量覆盖。Swagger不持久化Authorize凭据；在Authorize中输入Access Token本身，不重复输入Bearer。Try it out会发真实请求，写接口必须审慎使用，文档生成不会执行这些业务操作。

匿名操作：POST /api/auth/login、POST /api/auth/register及两个GET健康探针。其余标记HTTP Bearer/JWT，具体角色和资源权限仍由服务端实施，认证标记不等于拥有业务权限。

JSON成功体为`{code:200,message:"操作成功",data:...}`；分页data为`{records,total,page,size}`。当前错误为`{code,message,data:null}`，使用真实HTTP状态（400/401/403/404/406/409/413/415/429/500/503等）；traceId全链路尚待G1确认，不能宣称错误必有traceId。CSV下载保留二进制响应。

本批H2启动环境文件模块关闭时，扫描53个HTTP操作、46条路径，并与运行时映射逐项比对。文件模块关闭时不会虚构上传接口；正确启用后才会扫描真实FileController。M2 合入后其 Controller 随 `/api/**` 一并扫描；未合入的分支上只有契约的方法不会被列为可调用HTTP接口。无需为了文档启动Redis或其他文件存储服务。

## 健康检查与启动验证

匿名GET `/api/health/liveness`检查应用可用性状态，不访问数据库；UP为200，BROKEN为503。GET `/api/health/readiness`要求应用接受流量且现有池连接`isValid(2)`通过；否则503。响应只有必要状态，不提供数据库/密钥/组件详情。

```powershell
Invoke-RestMethod 'http://localhost:8080/api/health/liveness'
Invoke-RestMethod 'http://localhost:8080/api/health/readiness'
```

监控不携带Bearer，建议10–30秒轮询。存活UP而就绪DOWN时检查数据库服务、网络、凭据及连接池；不要因此判定应用进程死亡。启动即失败时不会有可访问的探针，须查看安全脱敏后的启动原因。这些是项目MVC探针，不是Actuator路径。

## 认证与安全行为

管理员使用真实数据库账号通过前端/login登录，后端验证BCrypt并签发JWT；前端随后GET /api/auth/me成功才建立完整身份，角色来自数据库。唯一Axios实例自动注入Bearer。

Access Token只在Pinia内存，不写localStorage、sessionStorage或Cookie；刷新、关闭页面后需重新登录。未实现Refresh Token或持久化恢复；待第2B安全生命周期完成后再评估HttpOnly、Secure、SameSite等方案。

账号安全页`/account/security`：PUT /api/users/me/password提交oldPassword/newPassword，原密码必须正确，新密码至少8字符且UTF-8不超过72字节。事务更新哈希并递增auth_version，旧Token失效。POST /api/auth/logout递增当前账号版本，撤销该账号此前签发的Access Token，不是单设备退出。前端退出失败仍清本地内存，但不能据此宣称服务端撤销成功。

401才触发对应当前会话清理；403、409、429、500、503及网络错误不清理身份。旧请求401不能清除新登录。不要为了通过维修权限检查给SYS_ADMIN擅自增加WORKER角色。

## 私有文件存储

默认 `FILE_STORAGE_ENABLED=false`，文件模块关闭时不会注册上传路由，也不影响后端其他业务启动。当前文件存储使用 Java NIO 本地私有目录，不需要安装或启动 MinIO。启用时配置：

| 变量 | 要求 |
|---|---|
| `FILE_STORAGE_ENABLED` | 显式 `true` 才启用 |
| `FILE_STORAGE_ROOT` | 私有文件根目录，默认 `./var/private-files`；必须位于 Web 静态资源目录之外 |
| `FILE_MAX_PIXELS` | 显式正整数像素上限，无隐含默认值 |
| `FILE_UNBOUND_TTL` | 显式正数 ISO-8601 Duration，例如 `PT24H` 仅为格式示例 |

启用前确认后端运行账户能访问目录。POSIX 文件系统会限制目录为 owner-only（0700）、文件为 owner-only（0600）；Windows 等不支持 POSIX 权限的文件系统须由部署人员设置仅后端运行账户可访问的 ACL。禁止将 `var/private-files/` 放入 Git、前端静态目录或 Web 服务器静态映射。当前方案面向单实例本地部署，不提供多实例共享文件保证。

`POST /api/files/upload` 为单文件 multipart，字段名 `file`，须真实登录；仅接受有效 JPEG/PNG，原始文件不超过 5 MiB，先读尺寸再完整解码，重新编码去除来源元数据，最长边不超过 1600px。所有者来自可信身份，初始状态为 `UNBOUND`，返回重编码后实际字节数，不返回公开 URL。工单最多 6 张由 M2 负责。文件先写入同目录临时文件再原子移动；元数据失败时尝试删除对象补偿，补偿失败记录可追踪日志。

当前完整 `FileStorageService` 仍没有生产 Bean，绑定及授权读取依赖 M2/G1；不能把私有上传等同于文件授权访问闭环。未绑定清理依赖绑定并发协议，不能自行定时删除。数据库表结构不因本次存储替换而变化。

## 常见问题

| 现象 | 核对方法 |
|---|---|
| 数据库连接/启动失败 | 服务是否运行、DB变量是否注入、目标库及表是否已由操作者准备、账号权限和Hikari超时；不重建已有库 |
| JWT Secret错误 | 空或少于32字符会拒绝启动；测试专用密钥不用于正式运行，不降低校验 |
| 后端端口占用 | 检查8080所属进程，明确后再处理；可设置SERVER_PORT，同步前端代理，不能盲目结束进程 |
| 前端跨域/404 | 优先使用/api同源代理；生产需反向代理，不能假定当前后端已放开任意跨域 |
| 文件模块启动失败 | 检查 `FILE_STORAGE_ROOT` 路径、后端账户目录权限、`FILE_MAX_PIXELS`、`FILE_UNBOUND_TTL`；可先保持模块关闭 |
| Swagger 401或不可见 | 默认关闭是预期；仅受控开发显式开启并重启，核对实际端口。关闭文档不会关闭业务API |
| 下载失败只显示通用消息 | 非JSON、超过64KiB或无法读取的错误Blob按原Axios错误降级；不表示登录必然失效 |
| 503 | 区分认证依赖、对象存储、未接入业务依赖和readiness；不是全部503都要重新登录 |

## 本批可复现验收命令

在backend按上述JDK/Maven设置执行：`mvn -Dmaven.repo.local=D:\maven-repository -Dtest=OpenApiEnabledTest,OpenApiDisabledTest,AuthIntegrationTest test`。这些使用独立H2；不要把test profile指向正式MySQL。在frontend执行typecheck和build；不需要为本文重装依赖或运行整个后端套件。实际次数和结果见同目录m1-delivery-record.md。
