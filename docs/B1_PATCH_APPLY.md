# DHU-FIX B1：MinIO → 本地私有磁盘替换补丁

基于用户上传的项目快照：`feature/m1-stage-delivery`，HEAD `c44f4727d47de554afed973f6e0f2239190f8dfb`。

## 使用方式

1. 先备份 `D:\DHU-FIX`，尤其保留 A1/A2/A4 未提交修改。
2. **不要把本补丁解压为整个项目，也不要覆盖整个仓库。** 将压缩包内同路径文件覆盖到 `D:\DHU-FIX`。
3. 按下方“需要删除的旧文件”手动删除 MinIO 专用源码/测试。
4. 不要覆盖 `frontend/package.json`、A1/A2/A4 文件、M2/M3/M4 业务实现或 SQL。
5. 本补丁不包含 `.git`、`target`、`node_modules`、`dist`、`.env` 或任何真实凭据。

## 需要删除的旧文件

- `backend/src/main/java/com/dhu/fix/modules/files/config/MinioStorageConfig.java`
- `backend/src/main/java/com/dhu/fix/modules/files/storage/MinioObjectStorageClient.java`
- `backend/src/test/java/com/dhu/fix/modules/files/MinioObjectStorageClientTest.java`

## 清除旧编译类（不删除 target 中的历史测试报告/日志）

```powershell
$staleClasses = @(
  'backend/target/classes/com/dhu/fix/modules/files/config/MinioStorageConfig.class',
  'backend/target/classes/com/dhu/fix/modules/files/storage/MinioObjectStorageClient.class',
  'backend/target/test-classes/com/dhu/fix/modules/files/MinioObjectStorageClientTest.class'
)
foreach ($path in $staleClasses) {
  Remove-Item -LiteralPath $path -Force -ErrorAction SilentlyContinue
}
```

不要直接执行 `mvn clean`，以免清除本机 `target` 中已有的历史测试报告和验收日志。

## 新方案

- 唯一生产存储适配器：`LocalDiskObjectStorageClient`。
- 根目录：`FILE_STORAGE_ROOT`，默认 `./var/private-files`（相对后端进程工作目录）。
- 不再需要 MinIO SDK、MinIO 服务或 `MINIO_*` 环境变量。
- 保留 `FileStorageService` 声明、`FileInfo`、`ObjectStorageClient` 内部端口、上传路径、`ApiResponse`、MySQL `file_metadata` 结构。
- 不新增/修改 SQL；不修改 M2/M3/M4 业务服务。
- 本地目录必须位于 Web 静态资源之外。POSIX 下目录 0700、文件 0600；Windows 必须由部署人员把目录 ACL 限制为后端运行账户。
- 当前为单实例本地存储，不提供多实例共享文件保证。

## 测试状态

本执行环境没有 Maven，因此没有运行 Spring/JUnit 测试。已使用 JDK 17 `javac` 编译 `FileStorageProperties` 和 `LocalDiskObjectStorageClient`，并运行本地读写、删除、路径穿越拒绝、符号链接根目录拒绝的独立 smoke harness：`LOCAL_DISK_SMOKE=PASS`。POM XML、application.yml 解析和 `git diff --check` 通过。这些结果不替代本机 Maven/JUnit 和 Windows ACL 验收。

在 Windows 项目目录运行定向测试（使用本机现有 Maven 路径和本地仓库）：

```powershell
$env:JAVA_HOME='D:\jdk-17\jdk-17.0.20.1+1'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
Set-Location 'D:\DHU-FIX\backend'
& 'D:\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3\bin\mvn.cmd' `
  '-Dmaven.repo.local=D:\maven-repository' `
  '-Dtest=FileModuleConfigurationTest,LocalDiskObjectStorageClientTest,FileStorageServiceTest,FileControllerTest,ImageValidationServiceTest,ThumbnailServiceTest,OpenApiEnabledTest,AuditTransactionIT,SensitiveDataMaskerTest' `
  test
```

如果 Maven 仍使用旧 target 编译类，先按上方命令删除三个 MinIO `.class`，不要删除整个 target。

## 本地手动上传验收

后端启动进程设置：

```powershell
$env:FILE_STORAGE_ENABLED='true'
$env:FILE_STORAGE_ROOT='D:\DHU-FIX\backend\var\private-files'
$env:FILE_MAX_PIXELS='20000000' # 本地测试示例值，不是冻结业务参数
$env:FILE_UNBOUND_TTL='PT24H'   # 本地测试示例值，不是冻结业务期限
```

在隔离/开发数据库上启动后端，登录后从现有文件服务测试入口上传有效 JPEG/PNG（≤5MiB）。核对磁盘 `var/private-files/uploads/` 和 `file_metadata` 记录。当前没有授权读取 HTTP、工单绑定/解绑接口，不能通过公开静态 URL 测试读取，也不要手工修改 `file_metadata`。

## M2/M3 接入说明

M2/M3 不需要安装或配置 MinIO，也不应直接依赖 `ObjectStorageClient` 或物理目录。跨模块依赖仍是冻结的 `com.dhu.fix.modules.files.contracts.FileStorageService`。当前完整生产 Bean 的 `bind/accessUrl` 及 M2 附件归属/可见性查询尚未完成，M2/M3 暂时不要直接注入并使用该接口；待 M1 提供完整 Bean 和联调通知后再接入。M2 继续拥有 `order_attachment`，M1 不反向写 M2 表。
