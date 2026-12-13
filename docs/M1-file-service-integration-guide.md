# M1 文件服务集成说明（供 M2/M3）

2026-12-12 在 `b9a8ae7` 工作区复核。**M1 已支持绑定，M2 两条写入路径尚未调用绑定。请保持清理关闭。** 历史关联可能仍标记为 UNBOUND。

## 1. 生产 Bean 和责任边界

启用文件模块后，Spring 扫描 `modules/files/service/FileStorageServiceImpl.java`，M2 可按 `FileStorageService` 类型构造器注入。关闭模块时不注册该 Bean 和上传路由。若 M2 需要在关闭文件模块时仍支持无附件工单，可通过 `ObjectProvider<FileStorageService>` 获取服务。有附件而服务缺失时必须拒绝并回滚，禁止只写关联表。

| 方法 | 当前行为 |
|---|---|
| `upload` | 委托已有 `FileUploadService`，保留图片验证、重编码、私有磁盘和补偿处理。现有 HTTP 入口继续调用相同上传服务。 |
| `bind` | 锁定 M1 元数据并核实 owner、磁盘对象、未绑定期限和目标工单 ID。M2 负责工单真实性、操作者权限和附件关联。 |
| `accessUrl` | 缺少 M2 正式授权查询，拒绝签发任何 URL。没有开放 HTTP 读取路由。 |

M1 只维护 `file_metadata` 与私有磁盘。M2 维护 `order_attachment`。M3 通过 M2 提交维修轮次及附件用途。业务模块不得直接读取对象键、调用存储客户端或写 M1 元数据。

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

### 调用顺序

1. 在独立上传请求中取得 fileId，工单事务开始后不得再调用上传。
2. M2 在同一 Spring 事务中先校验工单和操作者、实际派工、用途、轮次及重复附件，再调用 `files.bind(fileId, orderId, actor)`，随后写入附件关联并提交。任一步失败均需抛出异常回滚。M1 抛出的业务异常不可吞掉。双方使用同一数据源及事务管理器。
3. 当前 `WorkOrderServiceImpl.create` 和 `WorkOrderAttachmentServiceImpl.attach` 仍直接插入关联，均须接入上述流程。前者可统一走后者。当前 M2 的角色判断仍需复核实际派工归属。文件绑定幂等不代表 M2 应重复插入关联。
4. M3 提交 `REPAIR_PROGRESS`、`REPAIR_RESULT`，M2 接受 `REPORT`、`REPAIR_BEFORE`、`REPAIR_AFTER`、`RESULT`。两方须确认映射与重试语义。M1 不转换用途。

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

## 5. 表结构与绑定事务

MySQL 8.0.16+ 的原始 `01d_file_metadata.sql` 只允许 UNBOUND。新增 [01f_file_binding.sql](../sql/migrations/01f_file_binding.sql) 在 01d 之后、部署新 Mapper 前执行一次。本次未执行。迁移前停写、停清理、备份并确认原表与 01d 一致，无额外触发器、外键或定制列。预留完整副本空间，确认临时表与备份表名未占用。遇错立即停止，DDL 不提供整段事务回滚。

脚本在新表上建立完整检查约束，复制原行、保留自增高水位，用一次 RENAME TABLE 切换两张表。原表及原 CHECK 留在 `file_metadata_m1_before_binding`。核对行数、ID、对象键、期限和自增值后再恢复写入。切换后已有新写入时不可直接把旧表换回。原表备份不能恢复磁盘对象。

| 状态 | bound_order_id | expires_at |
|---|---|---|
| UNBOUND | 必须为空 | 原始 UTC 到期时间，等于当前时间即过期 |
| BOUND | 必须为正数 | 保留原始期限用于追溯，绑定后不据此删除或拒绝幂等重试 |

- 上传和委托层均为 `NEVER`。图片经真实内容校验、像素限制和重新编码后落盘。元数据写入由 `FileMetadataWriter` 使用 `REQUIRES_NEW` 提交。失败补偿删除若再失败，记录 `FILE_UPLOAD_COMPENSATION_FAILED`。没有元数据的孤立对象不在定时扫描范围内。
- 绑定使用默认 `REQUIRED`。按主键 `SELECT ... FOR UPDATE`，对象键只来自元数据。新绑定的 UPDATE 再次限制 owner、UNBOUND、空目标及有效期限。绑定不移动文件，M1 不查询工单表。相同 owner 与工单重复调用成功，跨工单冲突返回 409。
- 非真实用户 401，非正编号 400，非 owner 403（含管理员），缺失文件 404，过期 410，存储异常 503。M1 只接受从服务端认证上下文取得的 Actor。

## 6. 授权读取的阻塞项

当前 `accessUrl` 拒绝非法 Actor（401），缺失或未绑定的附件返回 404。已绑定文件也会返回 503，包括 owner 和管理员。没有可公开访问的物理路径、签名 URL 或文件内容路由。

M2 尚需交付 `M2AttachmentQueryAdapter.findByFileId(long)` 与 `canAccess(long, Actor)` 的正式 Java 类型、返回结构及异常约定。现有 `WorkOrderQueryService.requireVisible(orderId, actor)` 无法由 fileId 确认附件归属。M1 不直查 M2 Mapper。

接入后须用可信查询核对关联工单与 `bound_order_id`、附件用途和轮次，按 Actor 进行对象级授权。只有授权成功才能签发短期访问能力，实际内容请求还应校验有效期与权限。当前没有实现此正向链路。内部 `ReadableObjectStorageClient.open` 不作为客户端入口。

## 7. 过期清理

**上线前提**：M2 的所有附件写入路径已调用绑定，历史关联已由两方核对并妥善处理，且已完成并发及回滚联合验收。迁移不会自动推断历史附件归属。在此前不要开启定时清理。

- `dhu-fix.files.cleanup-enabled` 默认关闭。仅当它和 `dhu-fix.files.enabled` 同为 true 时注册 `ExpiredFileCleanup`。可通过 Spring 启动参数设置 `--dhu-fix.files.cleanup-enabled=true` 和 `--dhu-fix.files.cleanup-interval-ms=3600000`，间隔为正毫秒数，默认一小时。应用就绪后等待一个间隔再首次执行，每轮结束后再计时。使用独立调度线程。
- 按 ID 分页扫描到期且未绑定的记录，每批最多 100 条，每条独立事务。获取与绑定相同的行锁后再次校验状态、期限与目标为空。在持锁期间先删除私有对象，再条件删除元数据。
- 对象删除失败时保留元数据，记录 `FILE_CLEANUP_RETRY` 并继续下一条。若磁盘删除成功而数据库提交失败，过期记录可在下一轮通过幂等删除重试。扫描失败记录 `FILE_CLEANUP_SCAN_FAILED`。数据库回滚不能恢复已删除的过期磁盘文件。

## 8. 验收范围

本轮使用 JDK 17、JUnit Platform、真实 Spring 事务代理、MyBatis、隔离 H2 内存库和临时私有目录。文件包 87 项，84 项通过、0 项失败，2 项符号链接测试及 1 项 POSIX 权限测试因 Windows 环境中止。新增 `FileBindingTest` 14 项通过，包括事务参与、两种清理竞争顺序、状态约束和失败重试。后续业务失败为测试事务抛错模拟，没有执行 M2 真实插入。自动化测试调用清理方法，未在生产调度周期执行。

未执行 MySQL 迁移、真实 MySQL 并发验收、真实 MinIO 联调或浏览器验证。当前方案使用单机私有磁盘，无需部署 MinIO。仍需 M2/M3 联合验证报修创建、维修照片类型、跨工单冲突、关联写入失败回滚、越权拒绝、合法读取及短期访问失效。
