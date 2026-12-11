# M1 文件服务集成说明（供 M2/M3）

核对日期：2026-12-10。当前实现采用 **Java NIO 本地私有磁盘存储**，不依赖 MinIO、Redis 或其他对象存储服务。本文以现有源码及总体契约 §5.2.4、§9.2/9.4 为准；不把尚未实现的完整跨模块 Bean、绑定或授权读取描述为已交付。

## 1. 架构与职责

```text
M2 / M3
   │ 仅依赖冻结的 FileStorageService 契约
   ▼
M1 FileStorageService（完整生产 Bean 尚待 M2 归属/事务协议）
   │
   ├── 文件验证与重编码（ImageValidationService）
   ├── 元数据（MySQL file_metadata）
   └── ObjectStorageClient（M1 内部端口）
          └── LocalDiskObjectStorageClient
                 └── FILE_STORAGE_ROOT/uploads/
```

| 能力 | 当前状态 |
|---|---|
| 本地私有磁盘适配器 | 已实现：`LocalDiskObjectStorageClient`，实现写入、私有流读取和删除；随机对象键只允许 `uploads/{64位小写十六进制}.{jpg|png}` |
| 图片处理 | 已实现：只接收有效 JPEG/PNG，检查原始大小及像素，重新编码去除来源元数据，最长边限制 1600px |
| 文件元数据 | 已实现：MyBatis 写入 `file_metadata`，记录可信 owner、objectKey、媒体类型、实际存储大小、绑定状态和过期时间 |
| 上传补偿 | 已实现：元数据提交失败时按随机对象键尝试删除；补偿删除再次失败会记录可追踪错误日志 |
| HTTP 上传 | 已实现：`POST /api/files/upload`，模块显式启用且请求用户已认证时注册；返回现有 `ApiResponse<FileInfo>` |
| 完整 `FileStorageService` 生产 Bean | **尚未实现**：接口声明保留，但目前没有实现 `upload/bind/accessUrl` 三个方法的完整生产 Bean；内部 `FileUploadService` 不等于跨模块服务 |
| 工单附件绑定及业务授权读取 | **待跨模块实现**：依赖 M2 的附件归属/可见性查询、真实 `WorkOrderAttachmentService` 实现，以及 G1 对绑定状态、同事务写入和并发清理的确认 |
| 过期清理及缩略图持久化 | **尚未实现**：当前只有 `expires_at` 和内存缩略图生成能力，没有自动删除任务、缩略图对象持久化或授权读取 HTTP |

M1 负责文件验证、私有存储和元数据。M2 拥有 `order_attachment` 及工单附件业务；M3 按维修轮次和用途调用 M2 的附件服务。M2/M3 **不需要引入对象存储 SDK、不需要配置存储目录，也不得直接调用 `ObjectStorageClient`、读取物理路径、直查 M1 Mapper 或修改 `file_metadata`**。正式跨模块接入应调用冻结的 `FileStorageService`，但完整生产 Bean 尚未交付，当前不要直接 `@Autowired` 该接口并假定可用。

## 2. 冻结的 Java 契约

准确包路径：`com.dhu.fix.modules.files.contracts.FileStorageService`、`FileInfo`；可信身份类型为 `com.dhu.fix.common.contract.Actor`。

```java
public interface FileStorageService {
    FileInfo upload(MultipartFile file, Actor actor);
    void bind(long fileId, long orderId, Actor actor);
    String accessUrl(long fileId, Actor actor);
}
```

`FileInfo` 为 `FileInfo(long fileId, String mediaType, long size)`，其中 `size` 是服务端重新编码后实际写入磁盘的字节数。签名和字段不因底层存储从对象存储改为本地磁盘而改变。

`Actor` 必须由服务端身份上下文取得，不能由请求体传入 `ownerId/userId/roles/system`。M2/M3 不得把 `workerId`、`orderId` 当成文件所有者 ID。

M2 现有契约声明：

```java
// com.dhu.fix.modules.workorder.contracts.WorkOrderAttachmentService
void attach(long orderId, long fileId, int round, String type, Actor actor);
```

当前仓库只有接口声明，尚无完整生产实现和 `fileId → 工单/用途/轮次/可见性` 查询。M1 不读取 M2 Mapper、不反向写 `order_attachment`，也不以 SYS_ADMIN 角色替代业务资源授权。绑定与附件关联须按冻结协议在同一 MySQL 事务内完成；G1/M2 未确认前，不实现假绑定、解绑或清理逻辑。

## 3. HTTP 上传请求

`POST /api/files/upload`

- `Content-Type: multipart/form-data`，唯一文件 part 名称为 `file`。
- 必须使用当前真实登录用户的 Bearer Token；匿名请求由 Security 拦截。
- 不接受客户端提供 owner、角色、对象键或物理路径。
- 成功响应 HTTP 200，沿用 `ApiResponse<FileInfo>`：

```json
{"code":200,"message":"操作成功","data":{"fileId":123,"mediaType":"image/png","size":2048}}
```

以上数字仅为结构示例。响应不返回物理路径、objectKey、用户原文件名或公开 URL。`fileId` 与工单 ID、维修记录 ID 不是同一标识。

前端可继续使用现有 `frontend/src/api/files.ts` 的 `uploadImage(file)`。上传成功仅表示文件和元数据写入成功，不表示已经绑定工单或获得读取权限。

## 4. 本地存储配置与安全

文件模块默认关闭：`FILE_STORAGE_ENABLED=false`。启用时配置：

| 环境变量 | 要求 |
|---|---|
| `FILE_STORAGE_ENABLED` | 显式设置为 `true` 才注册文件存储 Bean 和上传路由 |
| `FILE_STORAGE_ROOT` | 私有文件根目录；默认 `./var/private-files`，相对路径按后端进程工作目录解析 |
| `FILE_MAX_PIXELS` | 必须配置正整数像素上限；不擅自提供业务默认值 |
| `FILE_UNBOUND_TTL` | 必须配置正数 ISO-8601 Duration，例如 `PT24H` 仅是格式示例 |

存储目录必须位于 `static/`、`public/`、`frontend/dist/` 等 Web 静态资源目录之外。POSIX 文件系统上目录权限限制为 owner-only（目录 0700、文件 0600）；Windows 等不支持 POSIX 权限的文件系统，部署人员必须将目录 ACL 限制为运行后端的服务账户。不要把 `var/private-files/` 上传到 Git，不要通过 Vite 静态目录、Nginx 静态映射或直接文件 URL 暴露它。

对象键由服务端随机生成，存储适配器仅接受严格格式 `uploads/{64位小写十六进制}.{jpg|png}`，拒绝路径穿越和符号链接。写入先落同目录临时文件，再执行原子移动；当前文件系统不支持原子移动时，上传失败关闭，不降级为非原子写入。读取使用不跟随符号链接的文件通道。该方案面向当前单实例课程部署；多实例部署必须另行提供共享持久卷和一致的访问权限，不保证多节点共享。

## 5. 文件校验、事务与错误

- 只接受真实 JPEG/PNG 内容；文件扩展名和浏览器 MIME 不能作为安全依据。
- 原始单张文件不超过 5 MiB；先读取图片尺寸并按 `FILE_MAX_PIXELS` 检查，再完整解码。
- 重新绘制并编码新像素画布，不复制来源 EXIF/PNG 文本元数据；最长边不超过 1600px，小图不放大。
- 所有者来自可信 `Actor.userId`；初始 `binding_state=UNBOUND`，过期时间由 UTC Clock 与 `FILE_UNBOUND_TTL` 计算。
- 上传是独立请求，`FileUploadService` 使用 `Propagation.NEVER`，禁止加入工单/库存/验收事务；`FileMetadataWriter` 使用独立 `REQUIRES_NEW` 事务。文件系统与 MySQL 不共享事务，元数据失败时执行对象删除补偿；补偿失败会记录 `FILE_UPLOAD_COMPENSATION_FAILED`，不代表后台自动清理已完成。
- 单文件 5 MiB、单请求 6 MiB multipart 限制由条件启用的配置 Bean 注册。

主要 HTTP 状态：未登录 401、权限不足 403、空文件/损坏内容 400、非支持内容 415、文件或像素超限 413、存储或元数据写入失败 503。未知异常仍按全局异常处理器返回 500，不泄露本地绝对路径或底层异常详情。

## 6. 读取、绑定和清理边界

`ReadableObjectStorageClient.open(objectKey)` 只是 M1 内部存储层能力，不是授权入口。当前没有生产 `GET /api/files/{id}/content` 或 `/url` 控制器，不能凭 `fileId` 直接生成公开路径。未来授权读取必须先通过 M2 的工单归属和可见性校验，再由 M1 受控输出文件流；浏览器应通过带认证的请求读取，不把磁盘路径暴露给前端。

当前没有完整 `FileStorageService` 生产 Bean，也没有生产 `bind/accessUrl`、解绑、过期未绑定清理和缩略图持久化。尤其不能在 M2/G1 并发协议未确认前按 `expires_at` 自行删除文件，以免与正在进行的绑定竞争。

## 7. 启用与验证步骤

### 2026-12-11 修复前契约复核：B1 外部阻塞项

本次已核对 `FileStorageService`、`FileUploadService`、`FileController`、
`LocalDiskStorageConfig`、`FileMetadataMapper` 及 M2 的 `WorkOrderAttachmentService`。
结论仍是：上传已交付，完整跨模块服务、绑定和授权读取未交付；本次不注册空实现，
也不以仅登录、上传者身份或管理员角色代替尚未确定的工单授权规则。

继续实现前需要 M2/G1 提供或确认以下最小依赖：

1. `WorkOrderAttachmentService.attach(...)` 的生产实现，以及 fileId 到工单、用途、
   维修轮次的可信关联查询。目前仅有 attach 接口声明，没有读取授权所需的关联查询。
2. 能结合可信 Actor 判断文件所在工单/附件是否可见的查询契约；包括未绑定文件读取规则、
   报修人/当前维修人员/管理员的数据范围，不由 M1 自行制定。
3. M2 写入附件关联与 M1 更新绑定状态共享事务的调用顺序、重复绑定规则和锁协议；
   必须明确回滚及过期清理与绑定竞争时的行为。
4. 绑定状态的评审迁移：`sql/migrations/01d_file_metadata.sql` 当前约束
   `chk_file_state CHECK (binding_state = 'UNBOUND')`，不能直接写入一个自定的已绑定状态。
   同时确认过期字段在绑定后的语义。不能只增加 Mapper UPDATE 就宣称完成绑定。
5. `accessUrl` 的 URL 有效期及鉴权传递方式，和受控文件流入口的对接规则；不得返回
   物理路径或无需业务授权的公开链接。

以上未确认前保留现有安全边界，不修改 M2/M3 业务，也不执行数据库迁移。

1. 在后端进程环境中设置 `FILE_STORAGE_ENABLED=true`、`FILE_STORAGE_ROOT`、`FILE_MAX_PIXELS` 和 `FILE_UNBOUND_TTL`；无需安装或启动 MinIO/Redis。
2. 确认后端运行账户对 `FILE_STORAGE_ROOT` 有创建/读写权限，且目录不位于静态资源路径。
3. 确认数据库已由项目负责人按既有迁移准备 `file_metadata` 表；本方案不新增或修改数据库表结构。
4. 重启后端后使用已登录测试账号调用 `POST /api/files/upload`，验证返回 `FileInfo`；再由自动化测试验证本地对象读取、删除、路径安全和元数据失败补偿。
5. 模块关闭时上传路由未注册，访问得到 404 是预期行为；不要通过公开目录或伪造成功响应绕过。

当前替换代码已经写入本次交付包，但本执行环境没有 Maven，尚未运行 Java 编译和 JUnit。用户在本机执行后应提供实际 Maven 结果；不得把 ZIP 中旧的 `target/surefire-reports` 当成本次新测试证据。
