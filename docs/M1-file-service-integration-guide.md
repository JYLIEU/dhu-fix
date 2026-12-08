# M1 文件服务集成说明（供M2/M3）

核对日期：2026-12-08。以当前源码和总体契约§5.2.4、§9.2/9.4为准。本文不代表真实MinIO或完整附件闭环已验收，不修改任何已冻结Service签名。

## 能力与责任

| 能力 | 状态与依据 |
|---|---|
| 私有图片上传HTTP | 已实现：FileController → FileUploadService → MinioObjectStorageClient / FileMetadataWriter；部署需显式启用并配置已有私有桶 |
| 图片处理、元数据、补偿 | 已实现，H2与SDK HTTP替身测试通过；真实MinIO及真实MySQL文件事务待联调 |
| 底层私有对象读取/签名 | 已实现ReadableObjectStorageClient；不是业务授权入口，不能按fileId或objectKey任意生成URL |
| 完整FileStorageService生产Bean | 暂不可用：接口声明保留，尚无完整实现Bean；内部FileUploadService不等于完整跨模块服务 |
| 文件绑定、业务归属、授权读取HTTP | 待跨模块确认/实现：依赖M2附件归属和权限查询，G1绑定状态、事务及清理竞争协议 |
| 过期未绑定清理、缩略图存储/读取 | 暂不可用：expires_at与内存缩略图生成已存在，不代表有清理任务或缩略图HTTP |
| 前端公共业务上传组件 | 尚无独立通用Upload.vue；已实现api/files.ts公共函数，管理测试页保留，不当作报修/维修业务页面复用 |

M1只负责文件验证、私有存储和元数据。M2拥有order_attachment和工单附件业务，M3根据维修轮次/用途调用M2接口。其他模块不得自行调用MinIO、直查M1 Mapper、直接改file_metadata或绕过权限生成对象URL。

## 上传请求与实际响应

`POST /api/files/upload`，`Content-Type: multipart/form-data`，唯一文件part名称`file`。使用当前真实用户Bearer身份，不接受客户端ownerId/userId/roles/system。不要手工写死multipart boundary。

```http
POST /api/files/upload
Authorization: Bearer <当前登录得到的Access Token；不要记录到日志>
Content-Type: multipart/form-data; boundary=<客户端自动生成>

--<boundary>
Content-Disposition: form-data; name="file"; filename="photo.png"
Content-Type: image/png

<图片字节>
--<boundary>--
```

成功HTTP200，结构是现有ApiResponse；以下数字仅为结构示例，不是正式业务数据：

```json
{"code":200,"message":"操作成功","data":{"fileId":123,"mediaType":"image/png","size":2048}}
```

`FileInfo(long fileId,String mediaType,long size)`不含URL、objectKey、owner、文件名或缩略图字段。size是重新编码后实际存储字节，不是原始上传大小。fileId与工单ID、维修记录ID互不替代；BIGINT超JS安全整数的全组传输规范仍须联合确认，不能自行改现有字段类型。

前端可直接复用现有函数和唯一Axios：

```ts
import { uploadImage, type FileInfo } from '@/api/files'

async function uploadSelected(file: File): Promise<FileInfo> {
  const uploaded = await uploadImage(file)
  // uploaded.fileId交给所属业务；此处不编造工单创建或附件绑定命令。
  return uploaded
}
```

函数自动注入内存Bearer、解包data，上传失败仍抛原AxiosError，保留response.status和response.data；404仅覆盖用户提示，不改原服务端响应。HTTP上传接口仍服务所有已认证的合法用户；仅独立`/files/upload`前端测试页面限制SYS_ADMIN，不应据此把M2/M3的业务上传误改成管理员专属。

## Java契约及接入限制

准确包路径：`com.dhu.fix.modules.files.contracts.FileStorageService`、`FileInfo`；Actor为`com.dhu.fix.common.contract.Actor`。

```java
public interface FileStorageService {
    FileInfo upload(MultipartFile file, Actor actor);
    void bind(long fileId, long orderId, Actor actor);
    String accessUrl(long fileId, Actor actor);
}
```

下列是保持冻结签名的调用示意，**须完整生产Bean交付后才能作为M2/M3正式Java接入**，不要现在直接@Autowired此未提供的完整Bean导致启动失败：

```java
FileInfo uploadThroughContract(FileStorageService files,
                               MultipartFile image, Actor trustedActor) {
    return files.upload(image, trustedActor);
}
```

Actor必须由现有IdentityService/CurrentActorProvider取得，不能来自HTTP请求体。当前真实HTTP上传由M1内部FileUploadService完成；不要求M2/M3改用该内部类作为冻结契约替代，也不新增跨模块HTTP RPC方案。

## 安全、大小与事务

- 仅真实JPEG/PNG；扩展名和Content-Type不是内容安全依据。原始单张<=5MiB，读取尺寸后按配置FILE_MAX_PIXELS检查，再完整解码；不能把20MP示例当冻结值。
- 新画布重新编码移除EXIF，最长边<=1600且不放大小图；不承诺EXIF方向自动纠正。ObjectKey为安全随机值，不使用用户原名。所有者为可信Actor.userId。
- MinioStorageConfig已注册multipart配置：单文件5MiB、单请求6MiB；application.yml未显式写这些值不代表缺失。该Bean与上传模块一起条件启用。
- 上传是独立请求，FileUploadService为Propagation.NEVER，不能把它放进工单/库存/验收业务事务；FileMetadataWriter为REQUIRES_NEW，提交后才返回成功。
- 对象存储和数据库不共享事务。对象PUT失败、元数据插入或提交失败均按本次随机Key尝试删除补偿并返回503；补偿也失败记录FILE_UPLOAD_COMPENSATION_FAILED，需部署日志留存和人工处置，不能声称已自动清理。
- 初始binding_state只有UNBOUND，expires_at由UTC Clock与配置TTL计算。TTL不等于当前已实施对象删除。M2工单最多6张的业务限制由M2负责，单文件Service没有工单级计数能力。

## 后续绑定和授权读取（待跨模块确认/暂不可用）

预期业务链为：M2/M3选图→M1独立上传得到fileId→业务校验→M2在自己的工单事务内写附件并调用M1绑定→后续按工单授权读取。当前不能把上传成功视为已经绑定。

M2已有冻结接口声明：

```java
// com.dhu.fix.modules.workorder.contracts.WorkOrderAttachmentService
void attach(long orderId, long fileId, int round, String type, Actor actor);
```

仍需M2提供真实实现、fileId→所属工单/附件查询、用途/轮次和归属可见性校验、WorkOrderQueryService.requireVisible真实授权。M3调用attach时必须使用当前维修轮次和已确认type，不自行写order_attachment，不自行授予文件读取权限。

绑定与order_attachment写入按契约共享同一MySQL事务；失败应一起回滚。M1不反向写M2表。M1绑定状态转换、过期规则、清理与并发绑定锁协议须G1/M2共同确认，不能先上线清理再假设不会删到正在绑定的文件。

授权读取必须先用M2真实业务归属/可见性校验，再由M1返回短期私有访问能力。当前不存在生产GET /api/files/{id}/url控制器，不得根据文档规划路径自行调用并把404当MinIO失败，也不得用底层签名接口或公开桶临时绕过。

## 错误响应和404核对

所有错误用统一ApiResponse且真实HTTP状态：未登录401、权限不足403；空part/损坏内容400、非支持内容415、大小或像素超限413、对象存储或元数据失败503，未知异常500。绑定/读取未来的404/409业务语义待实现，不声称已有授权测试。

当前源码证据：FileController的@RequestMapping为/api/files，@PostMapping为/upload；`dhu-fix.files.enabled=true`才注册，application.yml映射FILE_STORAGE_ENABLED且默认false。Security允许已认证请求进入，不匿名放开上传，UI隐藏不代表服务器授权。

本轮已有预览实例22376在8082监听、健康GET200；它是先前明确以文件模块关闭启动的隔离实例。使用隔离测试账号做**GET** /api/files/upload鉴权只读探针，得到404/code404；没有POST图片。开启并注册POST路由后，GET通常应为405；此探针、条件配置和源码共同指向路由未注册，不是MinIO故障证据。

FileController.class编译时间早于该实例启动且本轮未改；新增的字典父级状态修复则编译晚于该实例启动，需要重启才加载，不能拿旧运行实例替代新修复验收。前端默认Vite5173→8080；本轮独立预览是5174→8082，排查必须先确认实际代理目标。

## 部署及当前暂缓事项

FILE_STORAGE_ENABLED默认false；启用须已有私有桶、MINIO_ENDPOINT/MINIO_BUCKET、环境凭据MINIO_ACCESS_KEY/MINIO_SECRET_KEY、正FILE_MAX_PIXELS与正Duration FILE_UNBOUND_TTL。MinIO凭据不得传给前端。启动验证只接受既有私有桶，不自动建桶或修改策略；不能为了消除404启用公开桶。

真实MinIO/S3兼容性和MySQL文件事务联调、完整FileStorageService Bean、M2附件归属与绑定、授权读取、清理和缩略图持久化仍未完成；本轮未连接MinIO、未上传真实对象、未改数据库或冻结接口。生产接入前必须明确列出这些阻塞项。
