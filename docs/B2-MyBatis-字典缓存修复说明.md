# B2 MyBatis 字典缓存修复补丁（Fix 1）

## 本次修复原因
上一次测试报错 `NotSerializableException`，原因是 `DictionaryMapper` 的有效性校验返回 `CampusLocation` / `FaultCategory` 实体，而 MyBatis 默认二级缓存会通过序列化缓存对象；这两个实体没有实现 `Serializable`。

## 修复设计
1. 移除 `DictionaryMapper` 对 `CatalogMapper` 的 `<cache-ref>`，不再把实体校验结果放入二级缓存。
2. `DictionaryMapper.findValidLocation` 和 `findActiveCategory` 显式设置 `useCache="false"`，保持有效性校验实时读取数据库。
3. `CatalogMapper` 保留独立二级缓存。字典目录查询 `items` 和 `countItems` 位于该命名空间；该命名空间内字典新增、改名、状态修改等 DML 默认 `flushCache=true`，可清理本命名空间缓存。
4. `CatalogMapper` 中锁查询、人员查询和其他非字典查询显式 `useCache=false`。
5. `CatalogModels.Item` 实现 `Serializable`，因为它是 `CatalogMapper.items` 的缓存结果类型。
6. 显式启用 MyBatis 二级缓存。

## 文件
- `backend/src/main/resources/mapper/system/CatalogMapper.xml`
- `backend/src/main/resources/mapper/system/DictionaryMapper.xml`
- `backend/src/main/resources/application.yml`
- `backend/src/main/java/com/dhu/fix/modules/system/dto/CatalogModels.java`

## 重要说明
- 不修改数据库结构、不执行 SQL、不触碰共享数据库。
- 不修改 `CampusLocation` / `FaultCategory` 实体。
- 缓存是单 JVM MyBatis 二级缓存，不是 Redis 分布式缓存。
- 字典目录查询的缓存失效依赖正式写入继续通过 `CatalogMapper` 执行。直接 JDBC/外部 SQL 修改不在自动失效范围内。
- 本次未运行 Maven、IDEA 测试或启动服务；请先重新编译，再运行 `DictionaryServiceTest`。随后还需要单独验证 `CatalogMapper.items` 的缓存命中与写入失效。
