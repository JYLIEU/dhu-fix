# DHU-FIX B2：MyBatis 字典缓存补丁

本文记录旧补丁的文件范围。当前实现以[字典缓存修复说明](B2-MyBatis-字典缓存修复说明.md)和仓库源码为准，请勿用旧 ZIP 覆盖。

## 实现设计
- `CatalogMapper` 配置 MyBatis 二级缓存：LRU、最多 512 项、60 秒定时清理、`readOnly=false`。
- `CatalogMapper.items` 与 `CatalogMapper.countItems` 使用缓存。
- `DictionaryMapper` 的两项业务校验查询均设置 `useCache="false"`。`CatalogMapper` 的字典写入使本命名空间的列表和计数缓存失效。
- `CatalogMapper` 中与字典无关的查询，以及所有 `FOR UPDATE` 锁查询均显式 `useCache=false`，避免缓存人员目录或锁查询结果。
- `application.yml` 显式开启 `mybatis-plus.configuration.cache-enabled`。
- `DictionaryWriteService` 和 SERIALIZABLE 写入事务逻辑不修改。

## 边界与限制
这是 MyBatis JVM/进程内二级缓存，不是 Redis 分布式缓存。通过 JDBC、外部 SQL 或未共享此缓存的其他 Mapper 直接修改字典表，不会自动通知该缓存；当前已检查的正式字典写路径是 `DictionaryWriteService -> CatalogMapper`。
H2 测试通过 JDBC 临时改变内存数据，分别检查列表与计数缓存命中、业务校验实时读取，以及 `CatalogMapper.setStatus` 写入后的缓存失效。

## 本补丁包含
- `backend/src/main/resources/mapper/system/CatalogMapper.xml`
- `backend/src/main/resources/mapper/system/DictionaryMapper.xml`
- `backend/src/main/resources/application.yml`
- `backend/src/test/java/com/dhu/fix/modules/system/DictionaryServiceTest.java`
- `backend/src/test/resources/schema-dictionary-h2.sql`
- 本说明文件

## 验证入口
后端 `DictionaryServiceTest` 中的 `catalogCachesPagesAndCountsWhileValidationReadsCurrentData` 使用独立 H2 内存库。
