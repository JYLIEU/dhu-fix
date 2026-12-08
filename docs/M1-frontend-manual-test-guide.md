# M1 前端手动浏览器验收指南

适用当前代码，2026-12-08。按登录→个人信息→安全→目录→图片上传顺序操作。自动化/真实环境验收摘要及当前待验收边界见[M1阶段性交付说明](M1阶段性交付与GitHub提交说明.md)。历史盘点在本地归档，不作为本指南运行前提。本指南不包含真实密码、Token或敏感连接信息。

## 1. 安全环境及启动

请环境负责人提供已准备好的隔离测试环境、管理员和普通报修账号；涉及写入的注册/改密/退出/目录测试只能在获准测试环境执行。不要在正式dhu_fix上执行本指南的写入步骤。测试者不需要接触数据库或手工构造Token。

现有已验证隔离库名称是dhu_fix_m1_concurrency_test；本次检查没有运行建表、种子或清理SQL。若该库/账号不存在，由负责人准备后再验收，不使用正式库代替，不运行实验清库脚本。

后端Java17、IDEA Bundled Maven3.9.11；前端版本以package-lock为准，已安装node_modules无需再次安装。仓库无Maven Wrapper。完整说明见development-and-deployment.md。

在现有IDEA运行配置或当前PowerShell进程中，由负责人配置以下变量，不把值提交到仓库：

| 变量 | 要求 |
|---|---|
| DB_HOST/DB_PORT/DB_NAME | 指向获准本机隔离库；本轮准备环境使用上述隔离库 |
| DB_USERNAME/DB_PASSWORD | 由负责人安全提供，文档不含凭据 |
| SPRING_DATASOURCE_URL | 若已有此覆盖项，必须确认也指向隔离库；仅修改DB_NAME不能覆盖它 |
| JWT_SECRET | 至少32字符的安全密钥，进程环境注入；不展示日志或截图 |
| INITIAL_ADMIN_ENABLED | false；使用既有验收账号，不重复初始化 |
| DEV_ACTOR_ENABLED | false |
| API_DOCS_ENABLED | 默认false；本轮手测无需Swagger |
| FILE_STORAGE_ENABLED | 默认false；仅上传正向测试准备完毕后才由负责人启用 |

后端示例使用8080（端口占用时由负责人处理，勿结束不明进程）：

```powershell
$env:JAVA_HOME='D:\jdk-17\jdk-17.0.20.1+1'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
Set-Location 'D:\DHU-FIX\backend'
& 'D:\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3\bin\mvn.cmd' '-Dmaven.repo.local=D:\maven-repository' '-Dspring-boot.run.arguments=--server.port=8080 --dhu-fix.m4.scheduling.enabled=false' spring-boot:run
```

这些命令假设必要环境已安全注入，不自动读取.env；不运行SQL。浏览器打开`http://localhost:8080/api/health/liveness`及`/api/health/readiness`：均应匿名200，data.status=UP。Readiness503时先排查连接，不继续业务验收。

前端：

```powershell
Set-Location 'D:\DHU-FIX\frontend'
npm run dev -- --host 127.0.0.1
```

访问终端实际显示的地址，通常`http://127.0.0.1:5173/login`。Vite默认/api代理localhost:8080，必须与后端一致；不要把另一个正式后端作为代理目标。本轮自动检查的临时5174→8082是另外显式配置的隔离链路，不是仓库默认配置。无需安装新依赖；node_modules缺失时由负责人按lock执行npm ci，失败后不擅自改源。

## 2. 浏览器与Network准备

打开Chrome开发者工具Network，启用Fetch/XHR筛选即可。只检查路径、方法、状态码和脱敏响应字段，不截图Authorization、密码请求体、JWT响应值，不导出含凭据HAR。后续鉴权由前端自动完成，不手工粘贴Token。

先用SYS_ADMIN验收，再用REPORTER验收。可用其他浏览器标签分别登录；Token仅Pinia内存，不共享持久化。刷新页面会重新登录，这是当前正式规则，不是故障。

最新导航修正：没有合法回跳时进入既有系统首页`/maintenance/tasks`（/根路由仍使用原M3Layout）。首页左栏原四项业务菜单下，直接显示唯一一级入口“基础服务”，无需先点击顶部或头像；点击进入M1个人信息。M1内部只有个人信息、账号安全、SYS_ADMIN可见的字典与人员目录，品牌为DHU Fix。顶部不再有基础服务链接，用户下拉只保留当前账号、账号安全、退出登录。旧/m1/home兼容重定向个人信息，不再是第二套首页。

先在维修任务、物料目录、领用与库存、入库与流水分别点击基础服务；M1右上“返回业务工作台”应返回原业务路径。合法业务登录回跳仍优先；未经授权的returnTo不能跳出系统。SYS_ADMIN不自动具有WORKER角色，首页维修任务API若返回403，应与左栏入口本身可见/可达分开记录，不修改角色绕过。

## 3. 登录及注册

1. 打开/login，不填提交：用户名/密码必填；无登录请求。输入错误凭据：POST /api/auth/login为401、提示用户名或密码错误，保留用户名，密码按现有安全规则清空，不反复跳登录。
2. 使用负责人提供的测试管理员登录：POST /api/auth/login200返回accessToken/expiresInSeconds，随后GET /api/auth/me200返回userId/username/displayName/roles。不要展示Token值。/me失败不能进入完整登录态。
3. 登录前点击“没有账号，注册报修账号”：/register。空提交、少于8位或超过72个UTF-8字节密码、两次不一致：表单阻止。用户名<=64、显示名称<=100，空白拒绝。
4. 仅在获准隔离库使用独特测试账号注册：POST /api/auth/register，只含username/password/displayName，不含roles或userId；成功200+data:null，提示注册成功并回到登录。注册不会自动登录。
5. 用同名再注册：409提示，保留输入；后端仍是重名最终判定。登录新账号并在个人页确认只有REPORTER，不能自行变成管理员。
6. 注册后账号没有删除HTTP，不能通过UI完成物理清理。由负责人记录测试用户名并处理隔离数据生命周期，测试者不执行数据库SQL；不能为清理删除正式账号。

## 4. 个人信息与账号安全

登录后从首页左侧“基础服务”进入M1，顶部用户名菜单只是账号快捷操作，不承担基础服务入口。M1左侧为个人信息、账号安全及管理员目录；图片测试不在主菜单。

1. /account/profile：显示与GET /api/auth/me一致的用户ID、用户名、显示名称、角色；重新查询有加载状态，不出现密码/哈希/Token。不提供未实现的资料保存功能。
2. 临时断网点重新查询：公共错误提示，页面提示可能是上次数据，保留已有身份；恢复后可重试。断网不应清空登录态。
3. /account/security：原密码必填，新密码至少8位且UTF-8<=72字节，确认一致。仅用可修改的隔离测试账号提交。
4. 原密码错误：PUT /api/users/me/password失败，提示一次，输入保留。正确修改：200，提示并跳登录；旧密码不能登录，新密码能登录；另一个旧会话下一请求应401。
5. 点击退出：POST /api/auth/logout200后回登录，内存身份清除；同账号其他旧Token会失效（账号级撤销，不是单设备退出）。服务器故障时仍清本地但不能认为服务端已撤销。
6. 浏览器刷新后重新登录，检查Application中没有新增Token持久化；不要用手工Token绕过此行为。Refresh Token及持久化登录未实现，暂不测试。

7. 用户菜单“退出登录”调用既有服务端接口，随后可用另一账号登录；本轮没有独立切换账号菜单，不引入第二套Token管理。处理中不得重复提交，失败提示沿用公共HTTP，不追加第二次弹窗。

## 5. 字典与维修人员目录（SYS_ADMIN）

M1-03原业务已完整验收，本轮主要复核展示、导航、失败反馈。任何写入只在隔离测试数据上操作；人员维护前确认没有真实工单依赖。

| 操作顺序 | 预期/Network |
|---|---|
| 打开/admin/system/directory，切换位置/故障/人员、名称搜索、状态筛选、分页 | GET /api/admin/dictionaries/{locations或fault-types} 或 /api/admin/workers；page从1、size20，records/total/page/size一致 |
| 搜索无结果、临时断网后查询 | Empty；网络失败另有加载失败说明，不把它当正常空结果，恢复后查询正常 |
| 创建位置与类别、改名、启停 | POST /api/admin/dictionaries/{type}；PUT /{id}/name、/{id}/status。名称trim后<=64，重名409；位置校区→楼栋→末级三级，停用项仍参与重名 |
| 创建档案 | GET /api/admin/workers/accounts只选已有启用WORKER且无档案账号，POST /api/admin/workers显式capacity；成功刷新。无候选账号时暂缓，不创建账号或自动授权角色 |
| 维护容量/在岗 | PUT /api/admin/workers；容量不得低于负载，409保留输入。workerId与userId两列不能混用 |
| 基准位置 | GET /api/admin/workers/base-locations，PUT /api/admin/workers/{workerId}/base-location；仅有效楼栋，可清空，成功刷新 |
| 技能 | GET/POST /api/admin/workers/{workerId}/skills；PUT/DELETE /{categoryId}；熟练度0~100整数，重复409、删除缺失404 |
| 区域 | GET/POST /api/admin/workers/{workerId}/areas；DELETE /{locationId}；允许有效校区/楼栋/末级，重复409、缺关联404；不自动写基准位置 |

删除必须通过页面二次确认，成功有提示及自动刷新；失败保留页面与输入，可重新查询。测试重复删除可让两个管理员标签预加载同一测试关联，一处删除后另一处旧列表再删，预期404及对应“不存在”提示，不手工构造Token。只删除本人本轮创建、获准清理的技能/区域关联，不删除档案、账号或字典。字典无物理删除入口，可按批准将测试字典停用并登记。

普通REPORTER登录：没有目录管理菜单，直接访问管理路由会被守卫拒绝；后端仍必须校验权限。M3/M4菜单以其既有规则为准，不能把M4演示工作台的身份字段当作真实登录信息。

### 位置创建新交互

1. 目录管理分位置字典/故障类别/维修人员目录三个Tab。位置Tab→“创建校区”：只输入校区名称，不选择或填写父节点ID或数字level。不把“松江/延安路”写成固定允许列表。
2. “创建楼栋”：先按名称选择所属校区，再填写楼栋名称。Network先GET `/api/dictionaries/locations?page=1&size=100`；提交的parentId和level由页面自动生成。
3. “创建报修地点”：先选校区，再选其所属楼栋，最后填地点名称。楼栋GET带parentId=校区ID；POST parentId为楼栋ID。列表应展示名称、所属校区、所属楼栋、业务类型及状态，不以内部父ID/层级数字作为主要信息。
4. 更换或清空校区，原楼栋必须清空；重新打开另一创建入口也清空旧父级。无校区时楼栋不可选。选中后上级被其他管理员停用，提交应由服务端400拒绝（需先重启加载本轮后端修复），不能只依赖前端过滤。
5. 超过100条位置/楼栋时，用选择框内“加载更多校区/楼栋”，确认不遗漏后续页；失败时可点重试，已有输入保留，旧校区的慢响应不能覆盖新校区列表。
6. 改名仍只改name，原父级/层级/状态不变；故障类别仍为名称表单，无位置级联。保存成功刷新目录，409保留名称及选择。

## 6. 图片上传（外部环境未准备时暂缓正向测试）

SYS_ADMIN在M1个人信息页点“文件服务测试”进入保留的/files/upload；不作为普通用户日常上传菜单。普通用户直达该测试路由应被前端守卫拒绝，但合法业务调用POST上传仍按后端真实身份校验，不被改成管理员专属。未选图时上传禁用，不需要MinIO检查空态。

正向上传必须由负责人准备已有私有桶及MINIO_ENDPOINT/MINIO_BUCKET/MINIO_ACCESS_KEY/MINIO_SECRET_KEY、FILE_MAX_PIXELS正整数、FILE_UNBOUND_TTL正Duration，并显式FILE_STORAGE_ENABLED=true。凭据仅进程环境，不能发给浏览器。应用拒绝公开桶，不自动建桶/改策略。已核实启用模块时MinioStorageConfig的multipart Bean设置单文件5MiB/请求6MiB，无需因application.yml未写限制就判定缺配置；此前此处的默认1MiB风险说明已纠正。本轮不自动启用服务。

1. 选有效JPEG/PNG：显示文件名、原始字节和本地原图预览；尚未上传时不应有HTTP请求。重新选择/离开页面应释放本地预览URL。
2. 空文件、SVG、其他类型或>5MiB：本地拒绝，出现持久错误说明；不能把前端MIME检查当安全内容验证。
3. 上传：POST /api/files/upload、multipart唯一file部分，不含ownerId；忙时禁止重复提交/换图。200返回fileId/mediaType/size，其中size是服务端重新编码后存储字节，不一定等于原图。无公开URL。
4. 伪装图片/损坏内容：后端拒绝并提示，保留所选图；配置像素超限及5MiB边界由负责人准备安全测试图片，不用恶意超大真实数据攻击环境。
5. 模块关闭：404应显示“上传服务当前未启用或地址不可用（404），请联系管理员确认文件模块状态。”，公共错误提示只出现一次，页面同时保留相同的持久说明、所选图片和本地预览；不再只弹“资源不存在”，也不能显示成功结果。存储故障503、服务器500不清登录态；413表示上传限制；401才按现有会话规则退出。403不误退出。
6. 本页仅本地预览，不提供服务端读取/授权URL、删除、工单绑定或缩略图持久化，这些暂缓等待M2/G1及真实MinIO。未绑定文件清理尚未实现；负责人登记本轮fileId并按后续批准流程处理，不能手工清桶或删除正式对象。

## 7. 视觉、失败及兼容性核对

在1536×900、1366×768、1920×1080及窄屏检查：侧栏/顶栏一致，搜索换行、人员表格可横向滚动、长文本不遮挡按钮、弹窗不超屏、Empty和Loading明确。小于760px时M1导航转顶部换行；M4布局不由本轮重构。

通过正常场景或获准测试环境核对400/401/403/404/409/413/429/500/503：真实HTTP状态及response.data保留，错误只弹一次；旧会话401不清新会话，并发401不重复跳转。当前没有正式限流实现，不为测试429安装Redis，429只验证公共HTTP自动化既有处理。

M4 Blob下载和200+null由本轮HTTP回归覆盖；没有完整M4业务环境时不假称真实下载验收成功，不更改其他成员数据补齐演示。

记录每步日期、角色、路由、脱敏状态码、预期/实际及是否待环境。截图避免凭据与Token，优先保存页面/状态码，不保存敏感请求详情。发现接口缺失或权限异常就记录，不修改其他成员代码或生产数据库。
