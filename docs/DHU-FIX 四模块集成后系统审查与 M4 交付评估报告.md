# DHU-FIX 四模块集成后系统审查与 M4 交付评估报告

## 1. 执行摘要与最终结论

**存在阻塞项，暂不具备最终验收条件。** 当前工作分支是完整的本地集成基线，可以直接进入 M4 收尾。验收调用 M2 事务状态机，评价与关闭解耦，通知已接数据库，SLA 与统计都已消费真实业务数据。仍有三项直接影响演示和数据边界的问题：合法用户取已绑定附件会收到 503；M2 允许维修中转派时没有调用 M3 未结算检查；工单及维修记录按普通管理员角色放行，覆盖范围大于 M1 校区授权。截图、Mock 页面及前端测试通过都无法排除这些问题。

以本轮复跑、源代码和数据库分别取证。第 12 节列实际次数；第 13 节说明端到端尚缺哪一层。分支已合入、生产实现可调用、H2 使用真实模块、MySQL 已验证、浏览器完成验收是五种不同结论。

## 2. 审查范围、方法与环境

2026-12-13，Windows、PowerShell、JDK 19（编译 release 17）、IDEA Maven 3.9.11、Vitest 2.1.4、MySQL 8.0.44。读取根 AGENTS.md、.agents/agents、.agents/rules、docs/agent-workflow\.md。按默认单 Agent 只读流程，未启用 Implementer。查到两份同名目标附件《DHU-Fix-系统设计与四人开发分工(2).md》（782 行）、《M4-development-plan.md》（607 行）并读取；仓库根部分工文件不带 (2)，开发计划附件是待执行稿。另核对根目录《DHU-Fix-M4-跨模块接口补充契约.md》、docs/M1-M4-cross-module-directory-contract.md、部署文档、M2/M3 清单、实验手册。分工表用于确定优先级，成员说明仅作历史线索。

以 git archive HEAD 在独立工作目录展开已提交文件，复用现有锁定依赖；Maven、Vitest、Vite 产物及 MySQL 新实例数据目录均在副本。生产库和原项目的 target、dist 未作为测试目标。MySQL 先核对新进程、端口与数据目录才执行正式迁移。未调用开发库回填。本文中的 Java 简名均可按第 19 节的唯一仓库路径定位。

## 3. Git 分支与集成状态

本地 main、HEAD、缓存 origin/main 均为 12694e4。起始 git status --short 为空。git fetch origin 不能写入 .git/FETCH_HEAD；git ls-remote 遇到 DNS 错误，GitHub 连接器按仓库和分支查询返回 404。因此下表“进入 main”指已核实的 12694e4，远端此刻是否有更新尚无法确认。

| 模块 | 缓存远程分支 | 最新提交 | 进入 main | 进入当前 M4 | main 独有 / 分支独有 | 结论 |
| - | - | - | - | - | - | - |
| M1 | origin/feature/m1-stage-delivery | 612a93e | 是 | 是 | 20 / 0 | 目录、校区、文件绑定在基线内 |
| M2 | origin/feature/m2-dispatch | 65c10c1 | 是 | 是 | 22 / 0 | 后续主要交付直接在 main；e0b760d、35b0eb7、c6798da 全是祖先 |
| M3 | origin/feature/m3-inventory | 37614bb | 是 | 是 | 12 / 0 | main..M3 的日志为空，历史五提交争议在该版本已消除 |
| M4 | origin/feature/m4-quality | 4d602e3 | 是 | 是 | 19 / 0 | 当前本地 feature/m4-quality 比自身上游领先 19 个，HEAD...origin/main = 0 / 0 |

以上用 rev-list --left-right --count、git log --all --graph 以及指定提交的 merge-base --is-ancestor（均返回 0）交叉核对。无需以 squash 或 cherry-pick 推定等价。26df672 引入 M1，2552318 汇合主线，ad48912 引入 M4，随后 35b0eb7 / c6798da 调整目录及测试，12694e4 修改开发身份提供者优先级。未见上述提交被整体撤销。

## 4. M4 已完成任务及实现证据

- **验收与评价**。AcceptanceServiceImpl:57–111 在同一声明式事务中锁工单、校验报修人/状态/版本，失败必须填原因；先插入本轮验收，再调用 WorkOrderService.transition。04_quality.sql:37–67 约束每轮验收和每单评价唯一、分数 1–5。EvaluationServiceImpl:39–73 检查本人、COMPLETED、维修档案。REQUEST_REWORK 增加轮次，redispatchAfterRework 锁内重新派单；ACCEPT_RESULT 可先关闭，后续独立评价。M4RealLifecycleAndEvaluationIT:148 起使用正式登录和业务 Service、MockMvc/H2；不覆盖真实网络、图片及浏览器。

- **审计**。OperationLogAspect:69–151 覆盖 OperationLog 和 PerformanceMonitor，解析操作者、动作、目标、耗时及异常；明确摘要经过 SensitiveDataMasker。外围事务未完成时注册事务同步，OperationLogWriter:24 使用独立 REQUIRES_NEW。审计 Mapper 的应用写入口为追加；数据库账号禁止手工 UPDATE/DELETE 尚无授权实测。OperationLogQueryServiceImpl:32 仅允许 SYS_ADMIN，未向后勤开放校区审计。AuditTransactionIT、SensitiveDataMaskerTest、OperationLogAspectIsolationTest 对应回滚、脱敏及业务异常隔离。

- **统计**。AnalyticsMapper.xml:18–73 日期转 UTC 后采用左闭右开，COUNT 分母剔除 CANCELLED、REJECTED；返修先按单归并，满意度取三维均值并计样本。AnalyticsServiceImpl:238–245 零分母返回 null；OverviewDashboard.vue:40–41 将指标送入格式化组件。request_id 去重见 SQL:92–104。成本 SQL:187–199 按已出库明细和锁定单价计算。跨日期、校区快照仍有下述口径差异。

- **通知**。NotificationServiceImpl:69、104–113 在提交后接事件，按当前账号标记已读；04_quality.sql:86 的 (event_key,receiver_id) 唯一。M4RealLifecycleAndEvaluationIT 有 PATCH、重复 PATCH、未读数和重新请求未读列表断言。前端 api/notification.ts 在 VITE_USE_MOCK=true 才返回固定记录。真实模式已读有持久化代码及服务端往返覆盖；硬刷新后还涉及 Pinia 内存令牌、重新登录及页面重新取数，仍待浏览器复验。

- **SLA**。SlaRuleServiceImpl:65–87 只允许系统管理员发布新版；SlaRuleDeadlineAdapter 与 M2 状态写入保存阶段期限和规则版本。SlaScanTask、可注入 Clock、SlaEventServiceImpl:271–358 分离接单重派与维修/待派/待验收提醒；事件键唯一，接单过期调用 M2 锁内复核状态、版本、deadline，结果决定告警和重试。测试 profile 默认关闭调度和 Redis 锁，直接调用扫描可验证算法，不能证明生产定时器触发。

- **M3 审计覆盖**。InventoryServiceImpl:60/93/131/148/173 对应物料新增、更新、类别新增、更新及入库；MaterialRequestServiceImpl:66/149/176/239 对应领用、审核、出库、退库；MaintenanceServiceImpl:80/117/131/179 对应接单、拒单、维修登记、完成，共 5+4+4=13。M2 的 dispatch/workorder 有 7+3 处；M1 system 下未找到同一注解。M4RealSlaAndAnalyticsIT:297 起在库存业务后断言的成功动作集中于 M2/M4，不能据此签认 M3 全部 13 个方法逐个生成正确日志。

## 5. M4-01 至 M4-07 逐项完成度矩阵

下表按可分别验收的 18 个子项计数。前端“无”指本项不需要页面；H2 和真库结果分别见第 12 节。最终状态按该行全部要求判定。

| 任务 | 具体子任务 | 优先级 | 后端 | 前端 | 数据库 | 跨模块 | 自动化证据 | 真实联调 | 最终状态 |
| - | - | - | - | - | - | - | - | - | - |
| 01a | 本人验收、版本、原因、事务及唯一 | P0 | 验收 Service | InspectionModal | 唯一+CHECK | M2 锁和状态服务 | AcceptanceTransactionIT | H2，待真库 | 已实现但尚未完成真实验证 |
| 01b | 返修轮次、历史、容量 | P0 | redispatchAfterRework | ReworkTimeline 展示验收史 | order_flow 等 | M2/M3 | M4RealLifecycleAndEvaluationIT | H2 | 已实现但尚未完成真实验证 |
| 01c | 完成后可选评价与评分 | P0 | EvaluationServiceImpl | EvaluationModal | 每单唯一 | 调度读历史质量评分 | 同上 | H2 | 已实现但尚未完成真实验证 |
| 01d | 待验收列表、维修详情及图片 | P0 | 订单列表已接 | 工作台仅首 20 单，未见维修图片读取 | 附件关系有 | 授权读缺口 | 附件测试只到关联 | 未闭环 | 部分完成 |
| 02a | 审计成功、回滚、失败隔离、脱敏及耗时 | P0 | 切面与独立 writer | 无 | operation_log | M2/M3 方法有注解 | AuditTransactionIT 等 | 逐动作未验证 | 已实现但尚未完成真实验证 |
| 02b | 授权筛选、分页、跨成员覆盖 | P0 | SYS_ADMIN 查询 | OperationLogView | 查询 Mapper | M1 关键业务覆盖待确认 | M4ContractsAndWebMvcTest | 待四角色 | 部分完成 |
| 03a | 总量、完成率、趋势、类型和筛选 | P0 | AnalyticsServiceImpl | ECharts | AnalyticsMapper | 工单/目录 | AnalyticsMapperIT | 待页面核账 | 已实现但尚未完成真实验证 |
| 03b | 各状态独立计数及授权快照 | P0 | 总览 DTO 无待处理/维修中独立值 | 当前卡片只给总/有效/完成等 | 按地点树解析 | 与 M2 工单快照未统一 | 跨校区固定样本不足 | 待验证 | 部分完成 |
| 04a | 通知写入、去重、已读、未读 | P1 | NotificationServiceImpl | 中心和角标 | 唯一键/读时间 | 真实工单事件 | M4RealLifecycleAndEvaluationIT | 待浏览器重登 | 已实现但尚未完成真实验证 |
| 04b | 催办、冷却、补偿和定向管理员 | P1 | UrgeService、补扫 | 质量工作台 | 持久化流转/消息 | M1 目录+M2 流转 | NotificationCompensationIT | 真库恢复待验 | 已实现但尚未完成真实验证 |
| 05a | 版本和不可变阶段快照 | P1 | 规则+M2 adapter | 规则页 | order_phase_sla | M2 消费 | M4RealSlaAndAnalyticsIT | H2 | 已实现但尚未完成真实验证 |
| 05b | 提醒、扫描去重、故障退避 | P1 | 扫描任务与事件执行 | 事件页 | sla_event | M1/M2 | SlaIdempotencyIT | 待定时器实跑 | 已实现但尚未完成真实验证 |
| 05c | 接单竞态、计数上限及升级 | P1 | M2 上限 2 | 事件页 | 命令及工单行锁 | 拒单也递增 | DispatchLifecycleIT:234 | 缺混合事件对照 | 部分完成 |
| 06a | 成本、满意度、返修、调度效率 | P1 | 多粒度聚合 | 成本/效率/总览 | 历史单价、去重 | M3 权威公式相同 | AnalyticsMapperIT | 待全栈核账 | 已实现但尚未完成真实验证 |
| 06b | 历史 SLA 日期和校区口径 | P1 | 直接 SQL | 日期筛选 | 阶段表 JOIN 工单 | 消费快照，但未见约定候选 SPI | M4RealSlaAndAnalyticsIT | 跨日期待验 | 部分完成 |
| 07a | CSV 权限、公式防护 | P2 | exportOverviewCsv | 总览导出 | 复用范围查询 | M1 目录 | CsvFormulaSanitizerTest | 待文件实导 | 已实现但尚未完成真实验证 |
| 07b | 高级性能看板 | P2 | 有耗时采集 | 未定位独立高级看板 | 已有日志 | 无 | 无完整验收 | 无 | 尚未开发完整功能 |
| 07c | 多级超时升级 | P2 | 有封顶告警 | 无多级规则配置证据 | 无完整多级模型证据 | M2 上限 | 无完整验收 | 无 | 尚待决定是否开发 |

分母为上表：16/18 有可定位的主体或部分实现（含 CSV，不含 07b/c）；其中按表中“已实现但尚未完成真实验证”有 11 项、部分完成 5 项，其余 2 项无完整交付。各组 P0 为 8 个子项、P1 为 7 个、P2 为 3 个。七个任务包中，按真实用户入口及全部验收项一并签认计 P0 0/3、P1 0/3、P2 0/1；18 个子项完整真链验收 0/18。此口径不抵消已验证的单项数据库行为。未发现对两个高级扩展的正式裁剪决议。

## 6. M1、M2、M3 对 M4 的依赖交付核查

以下 14 项按独立业务契约计数。供方实现完整或有等价数据能力 12 项（D05 附件授权和 D11 指定阶段查询契约除外）。已进入本地 main 指对应代码已进入，未给未实现部分计功。完整业务链还须包含实际消费方及真实环境验证，本轮可签认四条件全部满足 0/14。

| ID | 提供→消费 | 正式能力 | 已交付 / 入 main | 消费情况 | 验证及遗留 | 责任人 |
| - | - | - | - | - | - | - |
| D01 | M1→M4 | WorkerDirectoryService.findUserIdByWorkerId | 是/是 | 通知经 IdentityDirectoryGateway 转换 | 历史档案查询保留停用人员；1001/201 等错位样本有覆盖，待实际收件 | M1/M4 |
| D02 | M1→M4 | AdminScopeService.listCampusIds | 是/是 | 看板与 SLA 后勤范围读取；审计限 SYS_ADMIN | 无授权时返回空，指定越界受限；M2/M3 普通管理查询尚缺同一边界 | M1/2/3/4 |
| D03 | M1→M4 | listAdminUserIdsByCampus | 是/是 | SlaEventServiceImpl:408–413 定向通知 | AdminScopeMapper.xml 过滤启用账号、角色及根校区，DISTINCT；空集合不会全校广播。待补偿路径真库对照 | M1/M4 |
| D04 | M1→M2→M4 | resolveCampusId / DictionaryCampusResolverAdapter | 是/是 | 创建可存根校区；历史回填可用 | M4 看板仍沿地点树计算，回填不一定改变其结果 | M2/M4 |
| D05 | M2→M1→M3/M4 | 附件归属→工单可见性→授权读取 | 否/仅部分 | FileStorageServiceImpl.accessUrl 对已绑定文件仍抛 503 | M1 bind 校验上传人/锁/重复绑定；M2 报修和 M3 照片入口写 order_attachment，未见调用 M1 bind。元数据与业务关联可能不一致 | M2/M1 |
| D06 | M1→M2 | DispatchWorkerDirectoryAdapter | 是/是 | M2 派单采用技能+区域+容量 | DispatchLifecycleIT 与 M4Real 采用权威目录种子；真实跨实例并发待验 | M1/M2 |
| D07 | M2→M4 | requireVisible / lockForBusiness / transition | 是/是 | 验收通过锁和状态机提交 | AcceptanceServiceImpl:73–105；未见 M4 直接更新 repair_order | M2/M4 |
| D08 | M2→M4 | redispatchAfterRework / ACCEPT_RESULT | 是/是 | 新轮次、归还容量、保留历史 | DispatchLifecycleIT:99/134、生命周期用例；验收场景待浏览器 | M2/M4 |
| D09 | M4→M2 | SlaRuleDeadlineAdapter / EvaluationQualityScoreAdapter | 是/是 | 派单规则及质量评分有正式实现 | 未评价返回空，三维评分折算，真实 H2 用例核对 93 | M4/M2 |
| D10 | M2→M4 | reassignExpired、阶段候选、命令重放 | 是/是 | M4 调 M2，消费封顶/冲突结果 | 最大 2；拒单增量含义待确认 | M2/M4 |
| D11 | M2→M4 | 已结束阶段分页/日期查询 | 部分/表已入 | M4 直接读 order_phase_sla；未找到 SlaPhaseQuery、findCompletedPhases 或同签名生产网关 | 已有 SQL 能算部分指标；按创建日与按阶段结束日并非等价，需要双方冻结 | M2/M4 |
| D12 | M3→M4 | MaintenanceQueryService.listRecords(long,Actor) | 是/是 | 有可见性和 DTO；质量面板主要读取验收历史 | 维修明细、照片与验收页面的一体化未证实 | M3/M4 |
| D13 | M3→M4 | InventoryQueryService.cost(long,Actor) | 是/是 | 单单权威成本已提供；看板批量走自有聚合 SQL | 两端均按历史单价；M4Real 对 10 件出库、3 件退回、单价20 的净额140有断言；批量聚合无需逐单调用 | M3/M4 |
| D14 | M3→M2 | isSettled(long,int) | 是/是 | M3 完工查未结算；M2 doTransfer 未调用 | 处理中的工单释放容量、改状态、重新分配前缺少同事务守卫 | M2 主责、M3 配合 |

M3 七项契约逐条定位：① InventoryQueryServiceImpl.cost 校验 OrderAccessGuard 后查询，空值归零；② MaterialRequestServiceImpl.returnMaterial 更新退回数量，已出库单仍以 ISSUED 参与计算；③ MaintenanceQueryServiceImpl:36 起映射 recordId、轮次、档案 ID、进度、原因、措施、起止时间；④ 03b_maintenance.sql 建维修表；⑤ MaterialRequestStatus 表达草稿至出库/取消状态；⑥ 03_inventory.sql 与 MaterialRequestDetailMapper.xml 保存数量、净消耗、退量和 issue_unit_price；⑦ 出库负值、入库/退库正值，历史成本不含人工和当前目录价。提供方对字段的交付可以确认，应用访问范围继承 M3 OrderAccessGuard，后勤权限仍需修订。

## 7. 合并影响与 M4 回归风险

| 对比范围 | 实际差异 | 对 M4 的判断 |
| - | - | - |
| 4d602e3..12694e4 的 M4RealLifecycleAndEvaluationIT | IdentityDirectoryGateway 断言从 isEmpty 改成 isNotEmpty；保留 InMemoryWorkOrderStub/TestIdentityStub 为空和生产 Service 存在的断言 | 符合 M1 已供目录的新事实，但任意非空实现亦能满足；建议准确定向到生产适配器并保留行为断言 |
| 同一区间的 M4RealSlaAndAnalyticsIT 及上一个类 | 清理、插入 worker_skill/worker_area；location=1 从根改成教室，父链 1→2→3；人员档案和账号故意不同 | 恢复真实候选所需数据；普通授权样本不能证明无授权/停用/跨校区，也不能检出统计忽略快照 |
| 35b0eb7，schema-m2-h2.sql、schema-m4-h2.sql、assignment-directory-h2.sql | base_location_id、创建更新时间、坐标/status、fault_category.status、授权及技能/区域；目录 DDL 允许重复创建 | 避免重复建表；IF NOT EXISTS 不会修正已存在而缺列的旧结构。H2 的初始化成功不涵盖 MySQL 生成列、排序规则、外键与锁 |
| d7b5a39、c6798da | 派单测试改权威目录，新增创建工单按地点保存 campus_id 用例 | 改变实际校区归属来源；M4 SQL 文件未改，但相同地点迁移、历史 NULL 工单可能与 M2 快照产生不同结果 |
| e0b760d | RepairOrderMapper.xml:23、79、123、163 读写计数，普通详情和 selectByIdForUpdate 引用 OrderColumns | 修复从 1 到 2 读回。DispatchLifecycleIT:234–264 断言状态、计数、流转；未在该用例逐项断言上限时版本和各人容量不变 |
| 12694e4 | DevActorProvider 成为 @Primary，仅在 dev-actor.enabled=true 时注册 | 有生产影响；开发固定身份可优先于真实提供者。验收前核对开关为 false，四个账户分别登录 |

M2 DispatchServiceImpl:237–269 在锁内重读状态、deadline 和 expectedVersion，超限仅保存命令结果；旧扫描跳过已接单；M4 调用端按事件唯一键处理。WorkOrderServiceImpl:160–180 在 ACCEPT/REQUEST_REWORK 清零，但 DECLINE 也加一；转派路径保留已有计数。若需求只数“连续自动超时”，一次拒单会提前消耗额度。请用“拒单→再派→超时”和“返修新轮”确认政策。未发现此次合并直接改写 M4 生产统计 XML 或验收 Service；身份、归属、派单及计数依赖的运行行为确有变化。

## 8. M1—M4 全系统功能完整性审查

| 任务 | 代码与现状 | 交付缺口 |
| - | - | - |
| M1-01 P0 | Boot、Mapper、健康检查、Vite/Axios；HealthStartupIntegrationTest | 空库到完整登录及运行待验 |
| M1-02 P0 | AuthController、JwtAuthenticationFilter、CredentialService，注册、BCrypt、auth_version、改密退出 | 四角色真会话及角色管理范围待验 |
| M1-03 P0 | DictionaryService、WorkerDirectoryService、AdminScopeController | 真实授权及历史停用档案联调 |
| M1-04 P0 | LocalDiskObjectStorageClient、FileStorageServiceImpl | 合法授权读 503、业务关系未完整绑定 |
| M1-05 P0 | GlobalExceptionHandler、api/http.ts、路由守卫 | 统一 traceId 全链与四角色异常反馈待验 |
| M1-06 P1 | CatalogMapper.xml 二级缓存，RateLimitAspect 单 JVM，账号级凭证撤销 | 原方案 Redis 缓存/Lua、刷新凭证的等价交付或裁剪未得到确认 |
| M1-07 P1 | ThumbnailService、ExpiredFileCleanup、OpenApiConfig | 先对账未绑定文件再启清理；文档与部署流程需统一 |
| M2-01 P0 | WorkOrderServiceImpl.create、RepairOrderMapper 多条件读、去重 | 图片归属及后勤数据范围不完整 |
| M2-02 P0 | WorkOrderStateMachine、OrderStateWriter 同事务工单版本及 order_flow | 校区约束需覆盖写操作 |
| M2-03 P0 | DispatchServiceImpl 自动/手工派单、权威候选和容量 | Redis 多实例下压测待验 |
| M2-04 P0 | 接单/完工/验收/返修生产接口 | 转派结算缺检查 |
| M2-05 P1 | 三策略、OrderLockService、RedissonLockConfig、ClaimHallIT 和 ConcurrentAssignmentIT | H2 锁关闭时不代表分布式锁可用 |
| M2-06 P1 | reassignExpired、order_flow、DispatchExperimentTest | 拒单计入超时需冻结；重复报修提醒的完整 UI 路径待验 |
| M2-07 P2 | 已有精确去重及命令重放 | 模糊匹配、批量逐单结果待确认 |
| M3-01 P0 | MaintenanceServiceImpl 接单、拒单、进度，维修工作台 | 管理员范围需收窄 |
| M3-02 P0 | 同一轮次维修记录、前后图类型、未结算拦截完工 | 文件绑定和读图阻塞 |
| M3-03 P0 | InventoryServiceImpl 目录、入库、库存流水 | 实际角色页面待验 |
| M3-04 P0 | MaterialRequestServiceImpl 领用、审批、事务出库 | 真库多明细与幂等结果见第 12 节 |
| M3-05 P1 | 退库更新明细并记流水；历史出库价、净消耗和库存阈值 | 需浏览器与报表对照 |
| M3-06 P1 | ConcurrentStockTest、InventoryTransactionTest、isSettled | M2 转派入口尚缺守卫 |
| M3-07 P2 | 单单 cost 及 M4 MaterialCostView | 单工单明细和分组汇总语义需按交付样例区分 |
| M4-01 至 07 | 详见第 5 节 18 项 | 涉及真库、图片、权限、指标和 P2 决策 |

按分工原始 28 个任务包计算，全系统 P0 共 16（5+4+4+3），P1 共 9（2+2+2+3），P2 共 3。按全链真实验收口径，本轮完整签认 P0 0/16、P1 0/9；代码证据和分层测试另列。这里不把授权读等单个缺陷扩大为整个模块未实现。

## 9. 前后端集成及四角色权限审查

frontend/src/router/index.ts 汇合全部模块，404 最后；M4 有八个页面。角色守卫及 API 走统一入口。部分模块保留独立布局；真实浏览器中侧栏切换、默认落点、刷新后身份恢复仍需实测。验收、评价、通知、SLA、统计、审计均有对应 API 模块。工作台用 Pinia currentUser，调用 listOrders({page:1,size:20}) 和 getOrder；超过 20 条工单时，较早待验收单可能不在选择列表，需要按状态分页。前端有 409 刷新提示、筛选、空数据态；应使用两个校区的真实数据验证重置后范围。质量面板引入验收历史、评价和催办，未见逐轮维修详情和授权图像组件。

| 角色 | 可核实的入口/限制 | 待修或需实际验证 |
| - | - | - |
| REPORTER | 本人列表、详情、验收、评价、通知；后端对 actor.userId 再校验 | 本人能看维修照片，非本人不能；真实刷新已读 |
| WORKER | 身份按 user_id→档案，维修接单/用料 | WorkOrderAttachmentServiceImpl:56–64 单独服务允许 WORKER 类角色，未按分配关系核验；需审查各上游入口，不能直接推断 HTTP 可绕过 |
| LOGISTICS_ADMIN | 看板和 SLA 从目录取有效校区，审计页面受限 | WorkOrderQueryServiceImpl:168、185 的 RoleGuard.isAdmin 放行，M3 OrderAccessGuard 同样提前放行；列表/详情和库存成本范围可能宽于图表 |
| SYS_ADMIN | 全局统计、日志、SLA 规则写入；管理员校区授权及回填 | 用真实令牌复核成功与越权拒绝、回填重复执行和审计追踪 |

## 10. 数据库、事务与数据一致性审查

正式迁移 13 份，依次 01_system、01b_dictionary、01c_worker_directory、01d_file_metadata、01e_worker_profile_m2_compat、01f_file_binding、01g_sys_user_campus、02_workorder、03_inventory、03b_maintenance、04_quality、05_order_phase_sla、06_dispatch_command_expected_version。01f 依赖 01d、原表重命名留存；01g 依赖账号、地点。部署文档列到 06 但从 01e 跳到 02，且称无启动脚本，实际有 scripts/start-backend.ps1 和 start-frontend.ps1。无统一提交的 schema.sql/seed.sql，现靠迁移、角色初始化及分散种子。第 12 节说明物理表数的取证限制；设计的 26 个逻辑实体不可直接当物理表数。

报修、维修接单、验收按工单锁和版本更新；库存流水与明细在事务内，材料价格使用 DECIMAL/BigDecimal，历史退库按原价冲减。M4 通知在成功后处理并以唯一键去重，审计独立写入。跨服务事务需包含 M3 转派结算查询与校区写权限。后勤缺权限与并发竞态应分别测试。

历史回填入口 WorkOrderController:124–130 仅 SYS_ADMIN；CampusBackfillService:44–62 事务内更新订单和流转。RepairOrderMapper.xml:269 起限定 campus_id IS NULL、location_id IS NOT NULL；无法解析保留 NULL，返回 totalNull/resolved/unresolved。未更新状态、轮次、deadline 或历史时间；重复单次运行数据幂等。totalNull 实为符合地点条件的候选数，resolved 按解析成功而非 UPDATE 受影响行累计，并发回填可能高报。M4 AnalyticsMapper.xml:18–47 使用地点 COALESCE 而非 o.campus_id：有地点链的 NULL 校区也可能入局部报表；地点调整后历史报表归属可能漂移。另，已结束 SLA 的统计沿订单创建日筛选、接单阶段需匹配成功接单、维修阶段每轮取最后一条，不能直接解释成“日期内结束的所有有效阶段”。

## 11. 企业 Java 课程知识覆盖与代码证据

| 成员 | 可独立用于答辩的实现 | 证据及限制 |
| - | - | - |
| M1 | Spring MVC、IoC、Security JWT、MyBatis 字典与授权 | AdminScopeController→AdminScopeServiceImpl→AdminScopeMapper.xml；CatalogMapper 的 LRU 缓存；身份鉴权和缓存命中要分别演示 |
| M2 | 状态机、事务原子性、调度策略、关联映射 | OrderStateWriter、DispatchTransactionService、RepairOrderMapper.xml:52 的 association、DispatchExperimentTest |
| M3 | 多明细 collection、库存事务、历史成本 | MaterialRequestMapper.xml:17、MaterialRequestServiceImpl、MaterialRequestDetailMapper.xml，出库回滚、退库和去重有独立测试 |
| M4 | Spring AOP、事务传播、任务调度、复杂聚合、ECharts | OperationLogAspect + OperationLogWriter；SlaScanTask；AnalyticsMapper.xml 的 COUNT DISTINCT、AVG、SUM、JOIN、GROUP BY 及日期/多校区动态条件 |

生产 Mapper XML 检索到 if、choose、where、set、foreach、association 与 collection；本次未检出显式 trim 标签，where/set 自带裁剪语义。统计参数用 #{…}；该项不能证明所有文本展示及文件读取安全。隔离测试能发现部分 Bean 注入冲突；生产配置与所有功能开关组合尚未穷尽。M4 使用 ObjectProvider 在缺依赖时返回业务错误，不能把这些守卫字符串都算成缺失接口。

## 12. 自动化测试及真实环境测试结果

所有本轮代码均来自 12694e4 的干净归档。以下只计取得了最终退出状态或产物的命令。

| 命令/环境 | 本轮结果 | 结论边界 |
| - | - | - |
| frontend: npm run typecheck | 退出 0 | vue-tsc 类型检查通过 |
| npm run test（Vitest） | 11 个文件、153 通过、0 失败；退出 0 | 组件/工具/路由测试，未操作浏览器 |
| npm run build | 退出 0，Vite 构建 21.81 秒；analytics 分块约 1,032 kB | 有分块体积提示，构建成功 |
| backend: mvn -o clean verify，test/H2；另以 JVM 预加载测试代理复跑 | 首次编译 298 个生产源；Surefire 已生成 7 个 TEST XML，日志进入 AnalyticsMapperIT；复跑也已开始 | 随后 Windows 执行器断连，未取得最终退出码、通过/失败/错误/跳过合计。pom.xml:101–106 同时纳入 \*Test、\*IT，用 Surefire；未见另设 Failsafe 阶段 |
| 隔离 MySQL 8.0.44，127.0.0.1:34673，全新数据目录；mysql 按序执行 sql/migrations 的 13 份脚本 | 从 01 到 06 均完成，随后启动真库测试；逐脚本日志检索未见 ERROR | 可证本次空库迁移成功。SHOW TABLES 的完整输出随进程断连未取回，不能认定成员所说的 28 张。01g 新增授权关系，05 增阶段历史，01f 保留迁移前元数据备份表；技术备份应与逻辑业务表分列 |
| mvn -o -Dm3.it.profile=mysql-m3 -Dtest=ConcurrentStockTest,InventoryTransactionTest,MaterialReturnIT,MaintenancePermissionIT,MaintenanceAttachmentIT,MaintenanceEndToEndIT test | 当前版本已启 mysql-m3，ConcurrentStockTest 已连上独立 MySQL；最终汇总未取回 | 20/20 仍属于 37614bb 的历史记录 |
| M4 MySQL 专项、M1 MySQL 并发、Redis、多角色真实浏览器 | 本轮无完整验收结果 | M4TestSupportConfig 显式校验 3306 与库名，正式脚本也固定 3306；本轮独立实例是 34673，未为运行测试更改守卫。两个 M4Real 自身固定 H2 URL。真实 Redis 未验证 |

**历史“605 通过、19 跳过”不能计入本轮。** 已找到 M1 DictionaryMysqlConcurrencyTest:12 和 WorkerProfileMysqlTest:23 的环境门禁 M1_MYSQL_CONCURRENCY_TEST=true。默认 H2 时这些类会跳过，涉及真库死锁、隔离、字典唯一性、档案约束与回滚。前一类存在参数化/重复执行的可能；仅数 @Test 不能还原 Surefire 用例数量。取回与该提交绑定的 XML 后，逐项列 classname、name、skipped/message，并将 tests 减去 skipped/errors/failures 后再报告 passed。现有证据不能可靠给出历史 19 项的逐项归因。执行器断连也使最后一次隔离 MySQL 的退出状态未能确认；不触碰现有开发服务。

## 13. E01—E16 系统端到端验收矩阵

以下列出遍历场景时应保留的证据。测试类表示已检查到的覆盖线索；本轮任何单项均无四角色真实浏览器验收记录。真库启动不计通过。人工步骤应在独立校区、工单、文件根和数据库执行。

| 场景 | 自动化/模块真实性 | 本轮真库或实际结果 | 人工验收及预期 | 主责 |
| - | - | - | - | - |
| E01 登录/上传/报修 | AuthIntegrationTest、FileBindingTest、M4Real 生命周期分别覆盖 | 全链未验，文件关系有缺口 | 报修人上传一张图片建单，核对 metadata、attachment 和本人可读 | M1/2 |
| E02 审核/自动派单 | DispatchLifecycleIT、真实目录；M4Real 中手动派单不能替代自动 | 无整链结果 | 后勤审核后自动选有技能、在岗、有容量人员；无候选保留待派 | M1/2 |
| E03 50 并发抢同单 | ConcurrentAssignmentIT；测试配置与 Redis 环境有别 | 未验分布式锁 | 用现有并发验收套件，核对唯一成功和单条有效流转 | M2 |
| E04 同一人容量并发 | ConcurrentAssignmentIT、WorkerCapacityTransactionTest | 真库多实例未验 | 检查同一人员容量从未超上限，失败请求释放预占 | M1/2 |
| E05 接单/维修/多物料 | MaintenanceEndToEndIT、M4Real、MaterialRequestServiceImpl | M3 真库套件无汇总 | 领用两种物料，审核后库存不变，出库后库存与流水一致 | M2/3 |
| E06 第二项库存不足 | InventoryTransactionTest | 真库结果未取回 | 一项充足、一项不足，核对两项余额、领用单和流水均回滚 | M3 |
| E07 重复出库 | InventoryTransactionTest、MaterialReturnIT | 同上 | 同单重复确认，余额与出库流水只变一次 | M3 |
| E08 失败返修及历史 | M4RealLifecycleAndEvaluationIT:148，真实模块/H2 | 未获本轮最终状态 | 失败填写原因→协调重派→第二轮完工，第一轮维修/物料/验收可查 | M2/3/4 |
| E09 验收暂不评价 | 同类，真实 M1 登录和 M2 状态机 | 未验浏览器 | 先关闭，查容量释放，再评价，重复评价被拒 | M2/4 |
| E10 重扫 SLA | M4RealSlaAndAnalyticsIT:174；SlaIdempotencyIT 有替身 | 真调度器未验 | 推进测试时间、连续扫三次，按事件/收件人数消息 | M2/4 |
| E11 超时重派/接单竞态 | M4RealSlaAndAnalyticsIT:206、DispatchLifecycleIT:234 | Redis/MySQL 组合待验 | 核对状态、版本、容量、命令结果、flow 以及封顶告警仅一次 | M2/4 |
| E12 越权及他人图片 | OrderAuthorizationIT、MaintenancePermissionIT、FileBindingTest | 合法读也被 503 阻塞，后勤范围有缺口 | 两个校区分别登录；合法读成功，跨校区/他人资源拒绝；另测无授权管理员 | M1/2/3/4 |
| E13 特殊字符输入 | 参数化 Mapper、Vue 转义；未定位全系统浏览器闭环 | 未验 | 含引号和尖括号的普通报修文本显示为原文，筛选只返回授权记录 | M1/2/4 |
| E14 Redis/存储异常 | OrderLockServiceTest、LocalDiskObjectStorageClientTest、FileStorageServiceTest | 真实故障环境未验 | 在独立实例模拟不可用，确认错误响应和无部分业务写入 | M1/2 |
| E15 回滚审计 | AuditTransactionIT、M4RealSlaAndAnalyticsIT:297 | 历史 MySQL+替身；当前未获结果 | 制造合法的版本冲突，查业务回滚、失败审计且无 SUCCESS | M4/各入口 |
| E16 固定样本核账 | AnalyticsMapperIT、M4RealSlaAndAnalyticsIT，固定成本 140 | 历史 SQL 快照；当前浏览器未核 | 两校区、无样本、取消/驳回、跨日期阶段，核对 SQL、接口及页面 | M4/2/3 |

完整系统 E2E 签认 0/16。E01、E12 已有静态缺陷；其余待验不等于测试失败。

## 14. 四项独立技术实验与交付材料审查

| 实验 | 已有可复核材料 | 尚缺 |
| - | - | - |
| M1 缓存/限流 | docs/B2-JVM-AOP-RateLimit-Implementation.md、字典缓存补丁、RateLimitAspectTest、CatalogMapper.xml | 未找到对应完整 M1 实验目录及 Redis 原方案、替代方案的统一对照数据、负载、指标和组内裁剪确认 |
| M2 调度对照 | docs/experiments/M2/README.md 与 DispatchExperimentTest，记录固定输入/可复现性及 12-04 控制台结果 | 对比的是分配决策，不测端到端时延；新权威目录下重新核对 |
| M3 库存并发、回滚、幂等 | docs/experiments/M3/README.md 记录 12-01 的 16 个测试；后续说明记录 MySQL 20 项 | 本轮真库结果未收齐；补上本基线原始 SQL 余额和流水证据 |
| M4 SLA、竞态、审计、核账 | docs/experiments/M4/mysql8 的 3 个 SQL、5 个入口、总脚本；sql-snapshots 黄金核账；本机有 5 个历史 .log | git ls-files 未列这些 .log；M4 手册明确 MySQL+替身范围。本地有原始结果不等于压缩包会包含它们。核对快照库名、版本与现脚本一致性 |

四组中 3/4 找到专门的实验手册及历史结果，0/4 完成本提交的整组真实验收。仓库有前后端源码、pom、package-lock、环境示例、本地启动脚本和 OpenAPI 配置；未定位成套独立 schema/seed 或 Compose。分工稿含设计材料，未核实最终架构/ER/状态/时序图与现表逐一一致。没有足够证据签认最终测试报告、四人贡献证明包、课设压缩包、PPT 和视频。先冻结实际部署和测试版本再制作终稿。

## 15. 未完成任务、缺陷及阻塞项

| ID / 类别 | 问题及证据 | 原优先级 / 严重度 | 负责人及前置 | 处理与可观察的验收标准 |
| - | - | - | - | - |
| C1 | FileStorageServiceImpl:78–85 合法 BOUND 读仍 503；WorkOrderAttachmentServiceImpl 只插业务关系 | P0 / 高 | M2 归属、M1 文件授权，再由 M3/M4 展示 | 在同一绑定事务验证属主及工单，正式可见性查询返回授权；本人/授权维修人员可读，其他账户不能读，跨单冲突/重复不留脏记录 |
| C2 | WorkOrderQueryServiceImpl:168、185；OrderAccessGuard 对两种管理员均放行 | P0 / 高 | M2、M3 使用 M1 目录 | 列表、详情、成本、转派分校区核验，越界拒绝，无授权结果为空或拒绝；SYS_ADMIN 仍全局 |
| C3 | DispatchServiceImpl.doTransfer:210 起先释放容量，未见 isSettled | P1（M3-06），关联 M2-04 P0 / 高 | M2 主责、M3 共同确认工单锁保护下的结算一致性 | 待结算时转派返回业务冲突、版本/容量/流转均不变；结算后可转，竞态无漏判 |
| A1 | AnalyticsMapper.xml:18–47，公共筛选用地点树和订单创建时间 | P1 / 高 | M4，M2 提供快照语义 | 跨日、历史空校区、地点移动的黄金样本能按签字口径核账 |
| A2 | QualityWorkbenchView\.vue:47 首 20 条；面板未见维修记录/图片展示 | P0 / 中 | M4；图片读依赖 C1 | 分页或按待验收筛选可找第 21 单，逐轮维修、验收历史可区分 |
| B1 | M3 listRecords 正式 DTO 已供，M4 面板仍以验收历史为主 | P0 / 中 | M4 + M3 确认适用 HTTP 入口 | 工作台/QualityActionPanel 使用正式 RepairRecordView 字段，维修 ID 与用户 ID 区分 |
| C4 | DECLINE 与超时都累计，WorkOrderServiceImpl:160–180 | P1 / 中 | M2/M4 确认计数语义 | 拒单、超时、接单、返修各步骤的计数及告警一致 |
| A3 | M3 13 处注解有静态证据，跨模块测试只抽查部分 action | P0 / 中 | M4 联 M3；M1 决定其动作覆盖 | 每类关键操作成功及失败均可追溯，无重复、无敏感摘要；保留原始业务异常 |
| D1 | 部署清单漏 01f/01g、历史日志未入 Git、缺当前完整测试汇总 | P0 / 高（交付） | 四人，M1 统筹 | 干净机器按 README 启动，完整 XML、迁移表清单、四角色 E01–E16 同一 SHA |
| D2 | M4 真实定时扫描、Redis、文件、硬刷新及故障恢复未签认 | P1 / 中 | 四人共用隔离实例 | 四角色双校区联调，确认已读刷新、文件可见、并发上限及失效处理 |
| E1 | 性能高级看板与多级升级未形成完整交付；CSV 已有 | P2 / 低 | M4/全组 | 决定裁剪或提供必要案例；不阻塞核心缺陷整改 |

## 16. 各成员责任归属与待协作事项

M1 提供目录筛选和文件绑定，不需重写身份服务；负责合法下载链后半段、迁移说明、认证/缓存/限流现行方案及原设计偏差说明。M2 负责可见性入口、附件归属与业务绑定、结算检查、计数与阶段日期契约。M3 校正管理员读维修记录和成本范围，核对维修前后图、历史价格和库存并发证据。M4 可以立即改进工作台入口、补指标和权限样本、验证消息刷新、整理实验及审计断言。M4 不直接写其他成员业务表；各自的写入口由对应模块维护。

## 17. M4 下一轮开发建议及优先级

1. 先提交给 M1/M2/M3 三个可定位的 P0/一致性问题（C1–C3）；同时用 21 条以上订单、两校区、四角色确定工作台与权限验收样本。

2. 独立完善 M4 待验收筛选、分页、维修/验收历史区分、通知刷新验收。图片依赖可授权读取，先与提供方对齐 DTO。

3. 与 M2 冻结统计日期、工单校区快照、NULL 样本和拒单计数后再调整 SQL；用 M3 真库历史成本校验图表/CSV。

4. 回到统一 SHA，先跑全量后端及真库专项，再运行四角色浏览器、真实调度器、Redis 和文件异常验收。留下每个场景的输入、结果、数据库记录与命令。

5. 最后决定两项 P2 范围，统一部署说明、实验原始结果和演示材料。

## 18. 全系统最终验收建议

**M4 可以独立进入收尾，全系统暂不具备最终签收条件。** 条件为 C1–C3 有正式生产接入及成功/拒绝两类用例、指标按书面口径核账、统一版本后端全量/真库/前端及 E01–E16 可追溯、从零启动和演示可重现。判定不要求先实现所有 P2。

## 19. 审查证据索引与限制说明

Java 包位于 backend/src/main/java/com/dhu/fix/modules/，本报告的 ServiceImpl 通常位于对应模块 service/impl/；XML 位于 backend/src/main/resources/mapper/，测试类位于 backend/src/test/java/com/dhu/fix/。优先复看 workorder/service/impl/WorkOrderQueryServiceImpl.java:168、maintenance/support/OrderAccessGuard.java、dispatch/service/impl/DispatchServiceImpl.java:210、files/service/FileStorageServiceImpl.java:78、analytics/AnalyticsMapper.xml:24、evaluation/service/impl/AcceptanceServiceImpl.java:57，以及两个 M4Real 测试。Git 证据来自当前检出，未把无法读取的远端实时状态视为事实。

**逐项答复**

1. M4 已实现验收共享事务、返修与评价、AOP、消息读写、SLA 规则与扫描、统计和 CSV；各入口实现与可定位证据见第 4、5 节。

2. 待验收分页/明细图像、独立状态分布、历史快照口径仍有缺口，高级性能与多级升级未签收。

3. 服务端已读、回滚审计、扫描补偿、真实身份范围、跨日 SLA、成本与看板仍缺本轮完整全栈证据。

4. M1 目录大部分交付，文件合法读未闭环。

5. M2 状态机、返修、超时和快照已交付；附件、校区权限、转派守卫和阶段口径未全部解决。

6. M3 正式维修/成本/结算查询及 13 处审计接入可定位；权限、消费端接入和真库逐项结果仍需补齐。

7. M4 无需等待即可处理工作台列表、通知刷新、统计对照数据、审计与实验回归。

8. M1/M2 完成文件，M2/M3 完成校区与转派；M2/M4 共同冻结指标和计数语义。

9. 合并未直接改 M4 生产统计和验收实现，改动了实际目录、校区来源、计数读回及开发身份优先级。

10. 已核对的本地 main 含四个缓存分支最新成果；远端此刻状态未取得。

11. 代码和隔离用例已有核心业务链；带图片、跨校区、真实库存/运维的全面端到端尚未签收。

12. 本轮空库迁移已跑通；空环境完整启动、完整部署说明及最终提交条件仍不足。

13. 可以进入 M4 独立收尾，不能以此签认整组最终验收。

14. 顺序为权限和文件→转派一致性→M4 工作台和已读→统计/计数契约→同一版本真库与浏览器→交付材料及 P2。

**文件变更核验**：起始 git status --short 为空；查看过目标报告位置，当时未见已有文件。测试和数据库均建在仓库外，未执行对业务/测试/SQL/配置的修改，未切换、合并、提交或推送。Windows 会话断连后，原目录不可用，未执行末次 git status --short / git diff --stat / git diff --name-only，亦未将此报告写入指定的 D 盘 docs 路径。本私人报告副本保留本轮可核对结果，未以 605/19 或 20/20 历史数字替代实测。
