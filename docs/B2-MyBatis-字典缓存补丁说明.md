# DHU-FIX B2：MyBatis 字典缓存补丁

## 安装
将 ZIP 内容解压覆盖到 `D:\\DHU-FIX`，保持目录结构。

## 实现设计
- `CatalogMapper` 配置 MyBatis 二级缓存：LRU、最多 512 项、60 秒定时清理、`readOnly=false`。
- `CatalogMapper.items` 与 `CatalogMapper.countItems` 使用缓存。
- `DictionaryMapper` 通过 `<cache-ref>` 共享 `CatalogMapper` 的缓存，因此该命名空间的字典写操作可使字典查询缓存失效。
- `CatalogMapper` 中与字典无关的查询，以及所有 `FOR UPDATE` 锁查询均显式 `useCache=false`，避免缓存人员目录或锁查询结果。
- `application.yml` 显式开启 `mybatis-plus.configuration.cache-enabled`。
- `DictionaryWriteService` 和 SERIALIZABLE 写入事务逻辑不修改。

## 边界与限制
这是 MyBatis JVM/进程内二级缓存，不是 Redis 分布式缓存。通过 JDBC、外部 SQL 或未共享此缓存的其他 Mapper 直接修改字典表，不会自动通知该缓存；当前已检查的正式字典写路径是 `DictionaryWriteService -> CatalogMapper`。
数据库结构未修改。H2 测试 schema 增加了 `created_at`、`updated_at` 两列，以便测试调用 `CatalogMapper.setStatus` 验证跨命名空间失效。

## 本补丁包含
- `backend/src/main/resources/mapper/system/CatalogMapper.xml`
- `backend/src/main/resources/mapper/system/DictionaryMapper.xml`
- `backend/src/main/resources/application.yml`
- `backend/src/test/java/com/dhu/fix/modules/system/DictionaryServiceTest.java`
- `backend/src/test/resources/schema-dictionary-h2.sql`
- 本说明文件

## 验证状态
已检查 ZIP 完整性、目标路径和关键 XML/测试改动。没有启动服务、连接数据库、执行 SQL、运行 Maven 或测试。请在本地解压后先运行 `DictionaryServiceTest`，再运行现有字典相关测试。
