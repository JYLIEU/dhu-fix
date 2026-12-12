# M1-03 完整验收报告

验收日期：2026-12-07 至 2026-12-08。分支：`feature/m4-quality`。

## 范围与结论

覆盖字典查询、创建、改名、启停，以及人员目录、在岗/容量、基准位置、技能、服务区域和档案创建。保留既有接口、候选资格及负载语义；不实现 G1 待确认映射或校区数据权限。

自动化回归和隔离 MySQL 验证通过。浏览器验收使用单独的前后端实例及隔离数据库，不使用正式库进行维护操作。最后两项技能/区域删除及重复删除404已完成真实浏览器验收；临时重建的两条关联最终均为0，档案、账号、字典和其他测试数据校验值保持不变。范围内验收证据已齐备，等待用户最终验收；G1与调用方联调边界仍按下文保留。

## 第四批交付

- `GET /api/admin/workers/accounts`：SYS_ADMIN 专用，参数 keyword/page/size，返回统一分页结构，账号项仅 userId、username、displayName、status。只列启用、有数据库 WORKER 角色、尚无档案的已有账号，不查询或返回密码哈希。
- `POST /api/admin/workers`：SYS_ADMIN 专用，独立 `WorkerProfileCreate(Long userId, Integer capacity, Long baseLocationId)`，返回 `ApiResponse<Long>`，data 为数据库生成的 workerId。
- capacity 必须显式填写，为 0 至 Integer.MAX_VALUE 的 JSON 整数，无默认容量；小数、数字字符串、溢出、null 和负数拒绝。baseLocationId 可空，非空时复用有效二级楼栋及根校区校验。
- userId 是管理员选择的已有账号引用，不代表调用者身份。操作权限来自可信 Actor；客户端不能写 workerId、active_count、on_duty、角色或账号关联以外的字段。初始 active_count=0、on_duty=false；不复制姓名，不创建账号或授权角色，技能/区域为空。
- 页面提供远程账号搜索、更多分页、容量和可空基准楼栋表单；写入成功刷新人员列表，失败保留选择和输入；复用公共 Axios 和原 Pinia 内存认证。

### 事务与锁

创建是独立管理事务，REPEATABLE_READ、超时15秒；拒绝在已有事务中调用，避免外层持有账号/已有档案锁时引入反向锁序。

同一事务先 INSERT 尚未提交的新档案取得唯一索引及新档案锁，再 SELECT FOR UPDATE 锁账号、复核启用状态和数据库 WORKER 角色，再校验可选基准位置，最后提交。任何验证或提交失败都回滚初始 INSERT，不发布未经验证的档案。采用 INSERT 而非空索引间隙锁升级；原有工单→已有档案锁协议及容量实现未改变。

user_id 唯一约束作为并发最终保护。同账号重复插入失败后，先完整回滚，再在新事务确认关联确实存在才映射409；其他数据库故障继续传播。MySQL1213/SQLState40001 最多执行5次完整事务，超过后返回并发409。绕过 M1 锁协议修改账号角色的外部程序不由本次应用锁保证；唯一约束仍防重复档案。

## 自动化验收

使用 JDK17、现有 IDEA Maven3.9.11 和 `D:\maven-repository`，未安装依赖。

| 测试类 | 本轮通过 | 失败 | 错误 | 跳过 |
|---|---:|---:|---:|---:|
| DictionaryServiceTest | 29 | 0 | 0 | 0 |
| CatalogManagementTest | 24 | 0 | 0 | 0 |
| WorkerProfileCreationTest | 19 | 0 | 0 | 0 |
| WorkerSkillManagementTest | 29 | 0 | 0 | 0 |
| WorkerAreaManagementTest | 29 | 0 | 0 | 0 |
| WorkerBaseLocationTest | 18 | 0 | 0 | 0 |
| WorkerDirectoryServiceTest | 28 | 0 | 0 | 0 |
| WorkerCapacityTransactionTest | 22 | 0 | 0 | 0 |
| **H2 合计** | **198** | **0** | **0** | **0** |
| DictionaryMysqlConcurrencyTest | 12 | 0 | 0 | 0 |
| WorkerProfileMysqlTest | 7 | 0 | 0 | 0 |
| **真实 MySQL 合计** | **19** | **0** | **0** | **0** |

H2 新增专项使用独立 `m1_creation` Schema，覆盖401/403、安全账号搜索、无效账号、显式容量边界、初始字段、防伪造字段、重复409、同/不同账号并发、外层事务拒绝及真实 beforeCommit 异常回滚。没有降低既有断言，也不将历史79项当成本轮结果。

H2回归命令（backend目录）：

```powershell
& 'D:\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3\bin\mvn.cmd' '-Dmaven.repo.local=D:\maven-repository' -o '-Dtest=DictionaryServiceTest,CatalogManagementTest,WorkerProfileCreationTest,WorkerSkillManagementTest,WorkerAreaManagementTest,WorkerBaseLocationTest,WorkerDirectoryServiceTest,WorkerCapacityTransactionTest' test
```

MySQL命令使用同一 Maven，加 `-Dtest=DictionaryMysqlConcurrencyTest,WorkerProfileMysqlTest`。必须由运行环境显式提供 `M1_MYSQL_CONCURRENCY_TEST=true`、`M1_MYSQL_TEST_URL`、`M1_MYSQL_TEST_USER`、`M1_MYSQL_TEST_PASSWORD`、`M1_MYSQL_EXPECTED_UUID`；不在文档保存凭据。测试每次获取连接均核对限定 URL、DATABASE() 和 server_uuid，不匹配即拒绝写入。

## 真实 MySQL 验收边界

- 仅 `127.0.0.1:3306/dhu_fix_m1_concurrency_test`，MySQL8.0.44、InnoDB、REPEATABLE-READ。允许的测试表创建及测试数据写入均在该隔离库，正式 `dhu_fix` 不变；没有新增/执行正式迁移。
- 同账号并发创建20轮，每轮恰有一次成功和一次409；不同账号20轮均各自成功。循环不是额外测试数。
- 验证真实唯一约束拒绝绕过应用的重复 INSERT，以及服务对应409。
- 基准位置/技能/区域分别与容量管理竞争，确实等待同一档案锁；提交后负载、容量、在岗状态保持预期，容量低于当前负载返回409。另验证整组维护异常后回滚。
- 字典12项验证空表/已有表同名、不同名称、并发改名、父级区分、停用项重名及重试；本轮实际观察到23次死锁重试，此数属于字典测试，不代表档案创建出现同样次数。
- 锁行为证据为真实事务阻塞与解除、最终数据和唯一约束断言；没有采集所有场景的 performance_schema 锁图，不能声称枚举了全部锁范围或证明任意外部写入程序安全。

## 真实浏览器验收

使用原生 Windows Chrome，前端 `127.0.0.1:5174` 代理独立后端 `127.0.0.1:8082`，后端仅连接隔离库。验收账号及 BCrypt 测试数据仅在 src/test 配置，未使用正式管理员密码或输出 Token。

| 场景 | 实际结果 |
|---|---|
| 目录加载及安全账号选择 | 通过；初始目录1条，仅未建档 WORKER 用户20可选 |
| 创建档案 | 通过；生成档案89，关联用户20，容量3、负载0、不在岗、基准位置空，刷新列表为2条 |
| 基准楼栋修改 | 通过；保存后目录显示“验收楼栋” |
| 基准楼栋清空 | 通过；保存提示成功，列表基准列为空 |
| 技能添加及刷新 | 通过；“验收水暖”熟练度40出现在列表 |
| 技能修改及刷新 | 通过；熟练度由40更新为75 |
| 失败保留输入 | 通过；重复添加提示“维修人员已具备该技能”，类别与熟练度输入保留，已有75分不变 |
| 服务区域添加及刷新 | 通过；“验收校区”显示为有效校区关联 |
| 技能删除及自动刷新 | 通过；管理员点击删除并确认后提示“技能已删除”，技能列表自动刷新为No Data |
| 服务区域删除及自动刷新 | 通过；管理员点击删除并确认后提示“服务区域已删除”，区域列表自动刷新为No Data |
| 重复技能删除及失败恢复 | 通过；另一个预加载旧列表的管理员标签页再次删除，Chrome Network显示404 Not Found，提示“维修人员技能不存在”；重新查询后为空，页面仍可操作 |
| 重复服务区域删除及失败恢复 | 通过；旧列表再次删除，Chrome Network显示404 Not Found，提示“服务区域关联不存在”；重新查询后为空，页面仍可操作 |
| 非管理员页面拒绝 | REPORTER账号携带管理目录回跳地址登录后，实际进入quality/workbench，未进入管理目录；后端接口401/403另由自动化验证 |

### 2026-12-08 限定清理复查

清理前只读连接明确指定 `dhu_fix_m1_concurrency_test`，`SELECT DATABASE()` 与实例UUID均匹配隔离环境。展示并确认档案89仅有：

| 表 | 关联键 | 内容 |
|---|---|---|
| worker_skill | worker_id=89，category_id=8 | 验收水暖，proficiency=75 |
| worker_area | worker_id=89，location_id=1 | 验收校区，level=1 |

同一事务先锁档案89及其技能/区域关联，再核对库名、实例、档案对应用户20、关联总数恰好2和上述精确键/熟练度。条件不匹配则不删除；每项删除数不为1或删除后总关联数不为0则ROLLBACK。实际 `scope_verified=1`、两项删除数分别1、剩余0，执行COMMIT。提交后独立查询技能0、区域0，档案89、用户20、类别8、位置1各仍1条；没有删除档案、账号或字典，也没有写其他测试数据。

管理员重新登录隔离前端后目录仍显示档案89（容量3、负载0、不在岗）；分别打开技能和服务区域列表均显示No Data。空类别提交实际显示“请选择有效类别，熟练度须为0到100的整数”，未写入数据。这只证明清理后的读取和参数提示，不替代成功DELETE或删除失败提示的浏览器证据。

以上是第一次限定清理的证据；随后取得用户对临时重建相同两条关联的明确批准，继续完成下述浏览器验收，未扩大关联范围。

### 2026-12-08 最后浏览器删除验收

1. 再次核对DATABASE()=`dhu_fix_m1_concurrency_test`及同一实例UUID；档案89对应用户20、账号启用且有数据库WORKER角色，类别8启用，位置1为启用且无父级的一级校区。两类关联初始均为空。
2. 单一事务只INSERT `worker_skill(89,8,75)`和`worker_area(89,1)`各1条，条件或数量不符即回滚；实际核验通过后提交。没有UPDATE档案、用户或字典。
3. 两个管理员标签页通过原有数据库登录各自建立Pinia内存会话，预加载同一条关联。第一个标签页成功删除，第二个保留旧列表以复现真实重复删除，而非伪造响应或再插入额外关联。
4. 技能成功提示、自动空列表和重复删除404均在真实页面完成；区域同样完成。404由Chrome Network请求行直接观察，前端同时显示各自“不存在”提示。失败不会清空登录态，弹窗与重新查询按钮仍可用；重新查询均显示No Data。未使用DevTools脚本、响应替换或HTTP重放冒充页面交互。
5. 首次使用较早的管理员标签页时凭证已过期，删除被401拒绝并提示“登录状态已失效，请重新登录”；未当成删除成功。重新登录后才执行成功删除，未调整Token期限或认证实现。
6. 最终只读查询目标技能、区域分别0条，全表技能/区域也恢复本轮初始0条；档案89仍为user_id=20、capacity=3、active_count=0、on_duty=false、base_location_id=NULL，账号、类别和位置仍存在。

下表为本次临时重建前与全部浏览器操作后的MySQL CHECKSUM TABLE值；仅作为本轮数据一致性辅助证据，不替代备份或密码学完整性证明。

| 隔离表 | 操作前 | 操作后 |
|---|---:|---:|
| worker_profile | 2452991112 | 2452991112 |
| sys_user | 122555585 | 122555585 |
| sys_role | 2730026065 | 2730026065 |
| sys_user_role | 4253758654 | 4253758654 |
| fault_category | 2275270047 | 2275270047 |
| campus_location | 2377453662 | 2377453662 |
| worker_skill | 0 | 0 |
| worker_area | 0 | 0 |

本次收尾只更新本报告及m1-delivery-record.md，未修改业务源码、测试、配置或迁移；没有连接正式dhu_fix。未重复运行前面已经通过的198项H2、19项MySQL自动化或构建，新增证据是本节真实浏览器和数据库核验。git diff --check另行执行通过。

## 构建、变更与剩余事项

- 后端 compile、test-compile：BUILD SUCCESS（最终检查2026-12-08 00:01:54）。前端 `npm run typecheck`、`npm run build` 通过；保留既有 chunk 体积警告。`git diff --check`通过。未运行无关完整后端测试。
- 新增：WorkerProfileCreate.java、WorkerProfileCreationService.java、WorkerProfileCreationController.java、WorkerProfileCreationTest.java、WorkerProfileMysqlTest.java、schema-worker-create-h2.sql、本报告。
- 修改：CatalogModels.java、CatalogMapper.java、mapper/system/CatalogMapper.xml、frontend/src/api/system.ts、DirectoryManagementView.vue、docs/m1-delivery-record.md。
- 原有源码及未提交修改保留；本批不修改其他成员业务、账号登录注册、JWT、Token存储、迁移或现有候选/容量业务。没有 Git 提交、推送、合并、重置或切换分支。
- 隔离测试保留验收表/账号以支持复查，不代表正式业务初始化；H2、MySQL、浏览器证据分别报告。
- G1 workerId/userId增量映射、校区管理员范围与查询仍待确认；M2仍负责工单锁及同单容量释放幂等，M3/M4调用方联调不由本次单模块测试代替。
