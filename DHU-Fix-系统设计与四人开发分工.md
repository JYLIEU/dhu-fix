# DHU Fix｜东华校园智能报修与工单协同管理系统

## 系统设计与四人开发实施计划（Implementation Plan）

> 版本：v1.0 · 2026-11-29 · 小组立项评审稿
>
> 适用对象：企业 Java 期末大作业四人开发小组。
>
> **Goal：** 构建一个可本地部署、可独立测试、具备完整报修业务闭环的校园后勤服务系统，重点实现自动派单、工单并发控制、维修库存事务、安全防护和服务质量分析。
>
> **Architecture：** Vue 前后端分离 + Spring Boot 模块化单体；模块内部采用 Controller–Service–Mapper 分层，模块之间使用明确的 Java 接口协作；MySQL 是业务事实来源，Redis 提供缓存、限流与锁；M1 使用 Java NIO 将文件存放在 Web 静态资源目录之外的本地私有目录。
>
> **Tech Stack：** Java 17、Spring Boot 3.x、Spring MVC、Spring Security、JWT、MyBatis-Plus + Mapper XML、Spring AOP、MySQL、Redis、Redisson、Java NIO 本地私有文件存储、Spring Task、Vue 3、Element Plus、ECharts。
> 2026-12-10 方案修订：M1-04 文件对象存储由 MinIO 调整为 Java NIO 本地私有磁盘目录，保留 `FileStorageService` 跨模块契约；当前部署目标为单实例课程环境，多实例共享存储不在本方案保证范围内。
>
> **实施方法：** 参考 Superpowers 的 brainstorming 与 writing-plans：先冻结需求和接口，再将四个子系统拆解为可独立验收的小任务；执行阶段采用测试先行、短周期提交、交叉评审及集成验证。支持 Superpowers 的开发代理可以按 executing-plans 或 subagent-driven-development 流程执行。本文合并设计说明与四人任务计划，尚未实施代码；成员实名、具体版本及课件升级许可待小组确认，不代表已经完成教师或小组评审。

## 目录

1. [项目背景与目标](#1-项目背景与目标)
2. [总体方案及技术栈](#2-总体方案及技术栈)
3. [角色、工单与完整业务流程](#3-角色工单与完整业务流程)
4. [四人分工总览](#4-四人分工总览)
5. [成员一：系统架构与安全服务](#5-成员一系统架构与安全服务)
6. [成员二：报修工单与智能调度](#6-成员二报修工单与智能调度)
7. [成员三：维修执行与物料库存](#7-成员三维修执行与物料库存)
8. [成员四：验收评价与自动化运维](#8-成员四验收评价与自动化运维)
9. [数据库与接口契约](#9-数据库与接口契约)
10. [工程结构与协作规则](#10-工程结构与协作规则)
11. [测试、实验及验收](#11-测试实验及验收)
12. [里程碑、工作量与交付](#12-里程碑工作量与交付)
13. [参考资料与设计边界](#13-参考资料与设计边界)

---

## 1. 项目背景与目标

### 1.1 需求切入点

高校宿舍、教学楼及实验室中的水电、空调、门窗、网络等故障，需要多角色协同处理。拟解决的场景包括：报修记录分散、人工派单效率低、任务负载不均、处理进度不透明、材料消耗无法追踪、超时催办缺乏机制、维修质量缺乏反馈。上述为拟定需求，并非对东华大学现有系统的实地调查结论。

| 实际问题 | 系统能力 | 主负责人 |
|---|---|---|
| 报修入口与身份管理不统一 | 统一用户入口、权限、位置及故障字典、安全图片上传 | M1 |
| 人工派单和人员负载不均 | 技能/区域筛选、距离/负载综合评分、自动派单、抢单兜底 | M2 |
| 维修过程、材料和成本不透明 | 维修过程记录、材料审批、出入库流水、库存事务 | M3 |
| 维修超时及质量反馈缺乏闭环 | 验收、返修、评价、SLA、消息、数据分析与审计 | M4 |

### 1.2 范围与优先级

- **P0（必交）：** Vue 与 SSM 核心整合；四类角色；JWT/RBAC；安全文件上传（本地私有磁盘存储）；在线报修、审核、自动派单、手动兜底、接单、维修、验收及评价；基础库存入库/领用/出库；合法状态流转、事务、AOP 审计、基础看板。
- **P1（重点扩展，计划完成）：** Redis 字典缓存、Lua 限流、Redisson 抢单、三种调度策略及对照实验、图片压缩、SLA 定时监控与催办、返修重派、退库、库存预警、站内信、Docker Compose。P1 是本项目企业级创新的主要来源，应在 P0 联通后优先实现。
- **P2（可裁剪）：** 模糊重复报修、复杂自动重派升级规则、CSV 导出、高级性能看板等。不得牺牲 P0/P1 验收换取 P2。
- **不做：** Spring Cloud 微服务、Flowable/Activiti、XXL-JOB、实时 GPS 追踪、真实支付、微信小程序、付费云 API、生产环境上线。只预留必要的接口扩展能力。

### 1.3 期末验收要求

小组展示不超过 5 分钟，包含需求、技术、架构、关键实现、挑战、成果视频、实名分工与比例。每人独立编写覆盖**整个系统**的完整报告，并单列真实个人贡献、代码与实验；小组提交完整压缩代码、SQL 和运行说明。

## 2. 总体方案及技术栈

### 2.1 方案取舍

| 方案 | 优缺点 | 决策 |
|---|---|---|
| 传统 SSM + JSP | 最贴近课件，XML 配置完整；页面交互与多人前端协作较繁琐 | 保留为课程限制下的备选 |
| Spring Boot + Vue + MyBatis XML | 自动配置减少重复工作，保留 Spring 核心及手写 SQL，前端独立开发 | 采用，按上一轮升级方向拟定 |
| 微服务 + 工作流引擎 | 可扩展但部署、分布式事务与学习成本明显增加 | 本期不采用 |

Spring Boot 是整合手段，不是替代 Spring MVC 或 MyBatis。MyBatis-Plus 只用于简单 CRUD；核心调度、库存、复杂映射、报表必须手写 Mapper XML。若教师要求传统 XML SSM，则需重新评审工程启动、认证与部署选型，不能直接宣称现代化方案符合未确认的评分要求。

### 2.2 技术选型及所有权

| 技术 | 用途 | 负责人 |
|---|---|---|
| JDK 17、Maven、Spring Boot 3.x | 工程与依赖整合 | M1，其他人遵守统一 BOM |
| Spring MVC、REST、Bean Validation | JSON API、参数验证 | 全员 |
| Spring IoC / DI、Service 接口 | 依赖解耦 | 全员 |
| MyBatis-Plus Boot 3 Starter、Mapper XML、MySQL 8、HikariCP | 持久层与数据源 | M1 配置，全员实现 |
| Spring Security、JWT、BCrypt | 认证、授权、密码哈希 | M1 |
| Redis / Spring Data Redis / Lua | 字典缓存、撤销及限流 | M1 |
| Redisson | 派单/抢单互斥 | M2 |
| Java NIO（Files/Path）、Spring MVC MultipartFile | 本地私有图片存储、原子写入、受控读取；图片压缩由现有ImageIO处理 | M1，M2/M3通过FileStorageService接入 |
| Spring `@Transactional` | 多表操作原子性 | 全员，M3 重点 |
| Spring AOP + AspectJ | 限流、操作日志、性能记录 | M1 限流；M4 审计 |
| Spring Task | SLA 扫描、超时处理 | M4 |
| Vue 3、TypeScript、Vite、Element Plus、Router、Pinia、Axios | 前端与接口 | M1 公共框架；全员页面 |
| ECharts | 数据看板及统计 | M4 |
| OpenAPI、JUnit 5、Mockito、MockMvc、JMeter | 接口文档、单元/集成/并发测试 | 全员 |
| Docker Compose、Git | 一致环境、协同开发 | M1 配置；全员联调 |

具体小版本由 M1 在共同启动阶段选定兼容且仍获安全维护的版本，写入 `pom.xml`、lockfile 及 Compose 镜像标签；禁止使用浮动 `latest`。Spring Boot 3 使用 Jakarta 命名空间，不混用旧 `javax.servlet` 依赖。文件目录通过 `FILE_STORAGE_ROOT` 配置，必须位于静态资源目录之外，并限制操作系统账户访问权限；本地磁盘方案面向当前单实例课程部署，不提供多实例共享存储保证。

### 2.3 系统结构

```mermaid
flowchart TD
    U[报修用户 / 维修人员 / 后勤管理员 / 系统管理员] --> V[Vue 3 + Element Plus]
    V -->|REST / JSON| SEC[Spring Security + JWT]
    SEC --> C[Spring MVC Controller]
    C --> S[Spring Service / IoC / DI]
    S --> A[M1 用户安全与基础服务]
    S --> B[M2 工单与调度]
    S --> D[M3 维修与库存]
    S --> E[M4 验收与运维]
    A --> P[MyBatis Mapper / XML]
    B --> P
    D --> P
    E --> P
    P --> DB[(MySQL)]
    A --> R[(Redis)]
    B --> R
    A --> O[(本地私有文件目录)]
    E --> T[Spring Task]
    X[Spring AOP / 事务 / 异常处理] -.-> S
```

### 2.4 老师 PPT 知识覆盖

| 课件 | 核心知识 | 项目对应实现 |
|---|---|---|
| Week 10 持久化框架 MyBatis | JDBC 局限、SqlSessionFactory、SqlSession、Mapper | M1 整合数据源与会话管理；全员 Mapper 实现 |
| Week 11 MyBatis 的核心配置 | Mapper XML、resultMap/resultType、SQL 片段 | M1 用户角色映射、M2 工单详情、M3 领用明细、M4 统计映射 |
| Week 12 动态 SQL（第4页） | if、choose、where、trim、set、foreach | 每人实现至少一个动态查询，M1/M3 动态更新，M2 筛选，M3 批量明细，M4 时间维度统计 |
| Week 13 Spring 框架（第4–8页） | IoC、DI、声明式事务、测试 | Service 接口、构造器注入、业务事务、JUnit |
| Week 14 Spring AOP（第5–6页、第24页） | 切面、切入点、通知、动态代理 | M1 限流切面；M4 审计切面；M2/M3 关键操作标注与测试 |
| Week 15 SSM 整合（第4–5页） | Spring MVC、Service、Mapper 分工，整合框架 | 保留三层调用关系、显式映射配置，文档解释 Boot 自动配置与传统 XML 的对应关系 |

## 3. 角色、工单与完整业务流程

### 3.1 角色与数据范围

| 角色 | 权限范围 |
|---|---|
| REPORTER 报修用户（学生/教师） | 创建工单、上传图片、查询本人记录、撤销、催办、验收、评价 |
| WORKER 维修人员 | 查看自己的任务、符合资格的待抢单摘要，接单、拒单/转派申请、记录维修、申请物料、提交完成 |
| LOGISTICS_ADMIN 后勤管理员 | 负责校区内审核、派单、转派、物料审批、工单监督、统计 |
| SYS_ADMIN 系统管理员 | 用户角色、基础字典、配置、全局审计；不默认绕过业务状态规则 |

注册只授予 REPORTER；维修及管理员账号由授权管理员创建或分配。抢单大厅仅显示必要信息，不能暴露学生联系方式或完整宿舍隐私。角色校验和数据归属校验必须都在后端执行。

### 3.2 状态机（M2 唯一所有者）

```mermaid
stateDiagram-v2
    [*] --> PENDING_REVIEW
    PENDING_REVIEW --> NEED_INFO: 补充资料
    NEED_INFO --> PENDING_REVIEW: 重新提交
    PENDING_REVIEW --> REJECTED: 驳回
    PENDING_REVIEW --> TO_ASSIGN: 审核通过
    PENDING_REVIEW --> CANCELLED: 用户撤销
    NEED_INFO --> CANCELLED: 用户撤销
    TO_ASSIGN --> CANCELLED: 用户撤销
    TO_ASSIGN --> ASSIGNED: 自动/手动派单或抢单
    ASSIGNED --> TO_ASSIGN: 拒单或接单超时重派
    ASSIGNED --> PROCESSING: 接单
    PROCESSING --> TO_ASSIGN: 管理员批准转派且完成物料交接
    PROCESSING --> TO_ACCEPT: 提交维修结果
    TO_ACCEPT --> COMPLETED: 验收通过
    TO_ACCEPT --> REWORK: 验收失败
    REWORK --> TO_ASSIGN: 协调返修
    COMPLETED --> [*]
    REJECTED --> [*]
    CANCELLED --> [*]
```

`COMPLETED` 为终态，评价是完成后的独立操作，不因用户未评价而阻塞关闭。等待材料是维修记录的子状态，不增加工单主状态。撤销仅限分配前；维修中转派必须先处理未结算物料。拒单、超时重派和转派需清空当前 worker_id、记录原因并释放容量；返修保存原维修记录，增加维修轮次 `repair_round`，不可覆盖旧记录。每次主状态变更在同一 MySQL 事务中写入 `order_flow`；使用 version 条件更新和影响行数校验；M3/M4 不直接更新 `repair_order`。

### 3.3 跨模块业务主线

```mermaid
sequenceDiagram
    actor U as 报修用户
    participant A as M1 安全/文件
    participant B as M2 工单/调度
    participant C as M3 维修/库存
    participant D as M4 质量/运维
    U->>A: 登录、获取字典、上传故障照片
    U->>B: 提交工单
    B->>B: 审核、过滤候选人、自动派单
    B-->>D: 已提交派单事件
    D-->>U: 工单进度通知
    C->>B: 确认接单（调用状态服务）
    C->>C: 维修、物料申请与出库事务
    C->>A: 上传维修结果照片
    C->>B: 提交维修完成
    B-->>D: 已提交待验收事件
    U->>D: 验收与评价
    D->>B: 验收通过或返修状态转换
    D->>D: SLA、审计与统计
```

自动派单失败时进入待分配队列，由管理员人工派单或开启符合条件人员的抢单；系统可重试但不无限循环。工单在处理过程中由 M4 监控超时。紧急安全隐患须提示联系学校应急渠道，不能仅等待系统工单；不虚构真实校方时限或联系电话。

## 4. 四人分工总览

四人均承担完整业务模块的前端、后端、数据表、Mapper XML、测试和个人报告；没有纯前端、纯文档成员。下列 M1–M4 是人员占位符，实际姓名由小组填写。

| 成员 | 核心模块 | 老师知识重点 | 企业级创新 | 计划比例 |
|---|---|---|---|---:|
| M1 | 系统架构、安全、基础服务 | SSM、IoC/DI、MyBatis 核心配置、AOP | Security/JWT、Redis Lua、本地私有文件存储 | 25% |
| M2 | 报修与智能调度 | Spring MVC、动态 SQL、事务、resultMap | 加权派单、策略模式、Redisson、并发控制 | 25% |
| M3 | 维修与库存 | collection/association、foreach、事务 | 多物料事务、原子扣减、成本追踪 | 25% |
| M4 | 服务质量及运维 | AOP、动态 SQL、IoC/DI、事务 | SLA 幂等调度、审计、可视化分析 | 25% |

**职责边界：** M1 提供账号、字典、文件、安全公共服务；M2 拥有工单主表和状态机；M3 拥有维修过程和库存；M4 拥有验收评价、消息、SLA 与审计。M3 发起接单/完成，M4 发起验收/返修，实际状态写入均由 M2 的统一 Service 执行。每人独立开发并交叉评审，不按角色数或文件数量强行判断贡献。

以下任务中 P0/P1 表示优先级；每个任务执行统一的五步闭环：先写预期失败的测试 → 运行并确认失败原因 → 实现最小可用功能 → 运行测试及构建 → 形成可审查的提交与证据。初始脚手架以启动/集成测试代替业务单测；前端任务以组件或端到端验收为准。

## 5. 成员一：系统架构与安全服务

### 5.1 功能与具体交付

| 编号 | 优先级 | 任务与实现边界 | 验收标准 |
|---|---|---|---|
| M1-01 | P0 | 初始化 Maven/Boot、Vue/Vite、MySQL、MyBatis Mapper XML、数据源、事务、统一配置、开发环境 | 后端启动、健康检查、Mapper 实际查库，前端能通过 Axios 调用 |
| M1-02 | P0 | 注册、登录、退出、密码修改；JWT 认证与 BCrypt；用户/角色分配、路由菜单 | 未登录 401，越权 403，禁用账号不能继续使用，注册无法自行提升角色 |
| M1-03 | P0 | 校区/楼栋/房间层级、故障类别、维修人员技能/区域/在岗状态、基准位置和容量 | 能以技能、区域、状态筛选维修人员；前端表单可选字典；有效位置才可报修 |
| M1-04 | P0 | `FileStorageService`、本地私有文件存储、图片上传/授权读取、文件元数据 | 支持有效 JPEG/PNG，拒绝伪装文件、超限和越权读取；报修/维修可关联文件ID |
| M1-05 | P0 | 统一 API 响应、DTO 校验、异常处理、安全响应、前端公共布局与 Axios | 参数非法 400；系统异常不返回堆栈；统一错误提示与登录跳转 |
| M1-06 | P1 | Redis 数据字典缓存及失效；短期 JWT + 刷新凭证/撤销；Redis Lua 防刷与 AOP 限流 | 缓存命中和回源可验证；修改后不长期返回旧值；超频 429；退出撤销生效 |
| M1-07 | P1 | 图片压缩、缩略图、清理未绑定图片；环境编排、接口文档 | 图片仍可读且尺寸受限；过期未绑定对象可清理；环境无真实密钥入库/提交 |

### 5.2 核心技术实现细节

1. **身份安全：** Access Token 建议 15 分钟、Refresh Token 7 天（拟定参数），刷新轮换且旧凭证失效；签名密钥由环境变量注入，验证 issuer、过期时间和签名。访问令牌采用 Authorization Bearer，前端优先内存保存；若 Refresh Token 使用 HttpOnly Cookie，必须限制 SameSite/Secure、来源及 CSRF 风险。Redis 保存刷新凭证摘要及撤销标识，TTL 不超过有效期。禁用/角色变更同步撤销或校验用户版本。
2. **安全边界：** Security Filter Chain 处理认证、403 与 401；`@RestControllerAdvice` 处理 MVC 层异常。限流对匿名登录按 IP 和账号分别计数、报修按认证用户、催办按用户和工单。不要信任未受控代理的 X-Forwarded-For。使用 `@RateLimit` + `@Around` 调用 Lua 原子脚本。初始参数：登录每账号/IP 每分钟5次、报修每小时5次、催办每工单每30分钟1次；配置可调，非学校实际制度。
3. **缓存：** 缓存故障类别和位置字典（默认 TTL 10 分钟）；MySQL 为真源，提交事务后失效缓存，允许有限 TTL 内的最终一致性；Redis 故障时字典回源，敏感限流/撤销检查失败则拒绝敏感请求，返回 503，不静默绕过。
4. **图片：** 单张最多 5 MiB、单次最多 6 张，限制解码后像素（例如 20 MP），按内容解码验证后重新编码，清理 EXIF，最长边 1600px，随机 object key，拒绝 SVG/可执行文件。用户上传后得到 fileId；业务事务绑定到工单，访问由文件模块结合业务授权检查，短期签名 URL（默认 5 分钟），禁止公开桶。对象存储与 DB 不共享事务；上传成功、元数据失败时补偿删除，未绑定图片定时清理并避免与正在绑定的事务竞争。M2/M3 各自决定附件用途，不自行实现存储。
5. **老师知识：** `UserMapper.xml` 实现角色映射和用户动态搜索，`WorkerProfileMapper.xml` 实现技能关联；用构造器注入服务、`@Transactional` 管理用户角色变更、AOP 实现限流。

### 5.3 工程交付与页面

- 后端目录 `modules/system/`、`modules/files/`、`security/`、`config/`、`common/result/`、`common/exception/`、`common/ratelimit/`；对应 `resources/mapper/system/`、`resources/mapper/files/`。
- 前端 `views/system/`、`views/auth/`、`api/system.ts`、`api/auth.ts`、`api/files.ts`、`layouts/`；登录、注册、个人中心、用户角色、位置字典、故障字典、维修档案、公共上传组件。
- 交付接口：`IdentityService`、`WorkerDirectoryService`、`DictionaryService`、`FileStorageService`（签名见第9节）。提供示例 DTO、种子用户、API 文档与 Mock 数据。
- 测试目标：`SecurityIntegrationTest`、`DictionaryCacheTest`、`RateLimitIntegrationTest`、`FileStorageIntegrationTest`。M1 的实验为缓存/限流对比，详见第11节。
- 依赖 M2 提供附件归属授权查询、M4 提供审计注解；初期用测试替身，禁止将临时绕过鉴权的实现带入主分支。

## 6. 成员二：报修工单与智能调度

### 6.1 功能与具体交付

| 编号 | 优先级 | 任务与实现边界 | 验收标准 |
|---|---|---|---|
| M2-01 | P0 | 在线报修、位置及类别校验、图片绑定、我的工单、详情与多条件查询 | 创建唯一工单号；重复请求不生成重复工单；只能读取自己或授权工单 |
| M2-02 | P0 | 审核、补充、驳回、撤销；统一状态机与流转记录 | 非法转换返回409，合法转换与日志原子提交 |
| M2-03 | P0 | 候选筛选、加权评分、自动派单、手动兜底、调度记录 | 自动选中符合资格的最优人员；无候选保持待派单；记录评分与策略 |
| M2-04 | P0 | 对外接单/完成/验收/返修状态接口、拒单/转派执行 | M3/M4 调用统一服务，不需要直接修改工单表 |
| M2-05 | P1 | 轮询、最小负载策略；Redisson 分布式锁、抢单大厅、并发容量控制 | 并发同一工单只分配一次；同一维修人员不超过容量；三策略可切换 |
| M2-06 | P1 | 重派、重复报修提醒、历史时间线；调度对比实验 | 重派校验版本与超时条件；原始记录保留；实验可复现 |
| M2-07 | P2 | 模糊重复匹配、批量派单（逐单结果） | 不自动合并不同故障；批量不能绕过单工单校验 |

### 6.2 自动派单算法

**输入：** 工单 ID、故障类别、位置坐标、优先级；维修人员 ID、技能等级、服务区域、在岗状态、基准楼栋、最大容量、未结束任务数、历史评分。坐标与位置采用模拟校园数据，不持续追踪个人 GPS。

**候选硬约束：** 在岗且账号启用、具备对应故障技能、服务区域覆盖工单位置、容量大于0且未满、重派时排除本轮拒单人员。历史评分缺失采用中性默认 80 分；缺失位置时距离分采用中性默认 50 分并标记估计，禁止把未知距离当作0米。优先在同校区使用楼栋距离矩阵；没有矩阵时采用平面坐标直线距离。

设距离 d（米）、容量 C、当前负载 n、技能 K 与质量 Q（0–100），距离分 D = 100 × max(0, 1 − d/1000)，负载分 L = 100 × max(0, 1 − n/C)。普通工单得分 S = 0.30D + 0.40L + 0.20K + 0.10Q；紧急/特急采用 0.60D + 0.20L + 0.15K + 0.05Q。权重是待实验的初始配置，不是实测最优值。分数保留完整精度排序，同分按最久未派单时间优先，再按 ID 稳定排序。人工派单仍须满足技能、区域、容量等安全条件。

| 策略 | 实现类 | 规则 |
|---|---|---|
| 轮询 | RoundRobinDispatchStrategy | 在通过约束的候选集合中按稳定顺序轮询，持久化游标或最近派单时间 |
| 最小负载 | LeastLoadDispatchStrategy | 按 n/C 升序，平局按距离、最近派单时间及 ID |
| 加权 | WeightedDispatchStrategy | 按综合评分降序，平局规则如上 |

```java
public interface DispatchStrategy {
    Optional<WorkerCandidate> select(DispatchContext context,
                                     List<WorkerCandidate> candidates);
}
```

Spring 注入各策略实现；配置记录策略名称、权重及版本；每次派单保留候选数量、得分明细和选择结果。紧急/特急策略可提升距离权重，但不得跳过技能约束。若无候选人，保留 TO_ASSIGN，通知管理员；仅当管理员允许且候选人符合资格时开放抢单。抢单为维修人员主动领取的兜底，不与自动派单并行写入不同数据源。

### 6.3 并发与事务设计

自动、人工、抢单、重派共用一个分配命令。Redis 锁 key 为 `lock:order:{id}`；同一工单锁覆盖数据库事务提交后再释放。锁包装层调用另一个 Spring Bean 的事务方法（避免自调用导致事务失效），finally 仅由持锁线程解锁。数据库事务内先锁工单行，再锁维修人员档案行（多人员按 ID 排序）；重新验证候选及容量，条件更新工单、写流转与调度记录。负载统一由档案的 `active_count` 持久化计数，任何分配/释放均与工单状态同一事务；每日/测试阶段核对实际工单数，Redis 不保存权威容量。减少旧候选评分与并发实际容量的偏差，失败后有限重选（最多3次）或人工处理。

```sql
UPDATE repair_order
SET worker_id = #{workerId}, status = 'ASSIGNED', version = version + 1
WHERE id = #{orderId} AND status = 'TO_ASSIGN'
  AND worker_id IS NULL AND version = #{expectedVersion};
```

受影响行数不为1则回滚并返回409；Redis 锁不是唯一保障。Redis 不可用时本期采用拒绝并发派单/抢单（503），不绕过锁；原工单保留，后续重试。API 的幂等键由 `(reporter_id, request_key)` 唯一索引约束，同一键不同请求体返回409。编号 `WX` + 日期 + 全局唯一 ID（不依赖每日非原子计数）。

### 6.4 工程交付与页面

- 后端 `modules/workorder/`、`modules/dispatch/`、`resources/mapper/workorder/`、`resources/mapper/dispatch/`。关键类：`WorkOrderController`、`WorkOrderServiceImpl`、`WorkOrderStateMachine`、`DispatchServiceImpl`、`DispatchTransactionService`、三个 Strategy、`RepairOrderMapper.xml`、`DispatchRecordMapper.xml`。
- 前端 `views/workorder/`、`views/dispatch/`、`api/orders.ts`、`api/dispatch.ts`；报修表单、我的工单、审核列表、工单详情/时间线、调度配置及评分详情、抢单大厅。
- MyBatis：`if/where/choose` 查询工单和候选；`resultMap + association` 映射用户、位置、维修人员；`sql/include` 复用基础列；`@Transactional` 保障流转和分配一致性。
- 测试目标：`WorkOrderStateMachineTest`、`DispatchStrategyTest`、`ConcurrentAssignmentIT`、`OrderAuthorizationIT`。M2 独立完成算法与并发实验。
- 依赖 M1 的身份/技能/位置/文件接口，M4 的质量查询（历史数据不足采用默认分）、M3 的物料交接查询。跨模块通知通过事务提交后事件触发，不形成 Spring Bean 构造器循环。

## 7. 成员三：维修执行与物料库存

### 7.1 功能与具体交付

| 编号 | 优先级 | 任务与实现边界 | 验收标准 |
|---|---|---|---|
| M3-01 | P0 | 维修工作台、接单、拒单/转派申请、维修过程登记 | 仅授权维修人员可操作；接单/拒单实际调用 M2 服务；历史不覆盖 |
| M3-02 | P0 | 维修原因、措施、检查/等待材料/处理中、维修前后图片、完成提交 | 当前轮次记录完整；有未结算领用时不能提交完成；状态进入 TO_ACCEPT |
| M3-03 | P0 | 物料分类、规格、单价、库存及入库 | 正数量入库、生成库存流水；不允许直接编辑库存余额 |
| M3-04 | P0 | 领用单与多个明细、审批、确认出库 | 审批不扣库存；确认出库一次且仅一次；任一明细不足整体回滚 |
| M3-05 | P1 | 退库、净用量与材料成本、安全库存预警 | 退库不超过领用未退数量，库存与流水一致，成本按历史出库单价计算 |
| M3-06 | P1 | 并发库存、幂等与回滚实验、联调转派检查 | 无负库存、无重复流水、转派前未结算领用被拒绝 |
| M3-07 | P2 | 维修成本明细报表 | 与物料净消耗一致，不混入人工成本 |

### 7.2 业务与事务规则

维修记录关联工单、当前维修轮次和维修人员；首次接单创建 `repair_record`，返修产生新记录。每个领用单含多条明细。领用单状态：PENDING → APPROVED → ISSUED（可部分/全部退回，以退库数量反映）或 REJECTED/CANCELLED。审批仅许可，实际确认出库才扣库存。不同工单可共用物料库存，不允许负库存。维修完成前必须确认所有领用申请均处于已出库结算、拒绝或取消状态，已领用材料记录实际消耗或退库，未使用材料不得遗留未结算。

库存事务先锁工单、再锁维修记录/领用单、按 material_id 升序锁定物料；先合并重复明细并验证数量为正，条件扣减并检查影响行数，写入对应流水和历史单价，再更新领用单状态。主工单如有合法状态变更需求，由 M2 服务在同一事务执行；普通出库不强行变更工单主状态。任何数据库写入失败均回滚，不把 Redis 或本地文件系统操作误当作数据库事务的一部分。

```sql
UPDATE material
SET stock_quantity = stock_quantity - #{quantity}
WHERE id = #{materialId} AND stock_quantity >= #{quantity};
```

```java
@Transactional(rollbackFor = Exception.class)
public void confirmOutbound(long requestId, Actor actor) {
    // 按统一锁顺序校验工单和领用单
    // 逐项原子扣减；受影响行数异常则抛出业务异常
    // 写库存流水、固定历史单价、更新领用单
    // 任一操作失败，事务整体回滚
}
```

库存流水使用 `request_detail_id + movement_type + operation_key` 唯一约束；领用单出库用状态条件保证一次性，退库需独立幂等键。金额用 `BigDecimal` / DECIMAL，禁止浮点；净成本 = Σ(实际领用 − 退回) × 出库时单价。库存不足返回409，其他物料不得部分扣减。入库、退库和出库全部记账，禁止直接覆盖库存。

### 7.3 工程交付与页面

- 后端 `modules/maintenance/`、`modules/inventory/`、对应 Mapper XML；关键类：`MaintenanceServiceImpl`、`InventoryServiceImpl`、`MaterialRequestServiceImpl`、`RepairRecordMapper.xml`、`MaterialRequestMapper.xml`、`StockRecordMapper.xml`。
- 前端 `views/maintenance/`、`views/inventory/`、`api/maintenance.ts`、`api/inventory.ts`；维修任务、维修过程、物料目录、领用单、审批/出库、入库/退库、库存流水、预警。
- 老师知识：`resultMap/collection/association` 映射领用单明细；`foreach` 批量插入；`set/trim` 动态更新物料基础字段；Spring 事务和接口注入；调用 M4 审计注解。
- 测试目标：`InventoryTransactionIT`、`ConcurrentStockIT`、`MaterialReturnIT`、`MaintenancePermissionIT`。交付事务回滚前后数据库快照、库存并发报告。
- 依赖 M1 文件和身份、M2 工单状态及锁契约、M4 审计；对外提供物料是否结算、维修成本与维修记录只读查询。

## 8. 成员四：验收评价与自动化运维

### 8.1 功能与具体交付

| 编号 | 优先级 | 任务与实现边界 | 验收标准 |
|---|---|---|---|
| M4-01 | P0 | 维修结果验收、失败原因、返修历史、星级评价 | 仅报修人可验收，当前轮次只验收一次；验收与 M2 状态写入原子提交；评价不阻塞关闭 |
| M4-02 | P0 | AOP 操作审计、自定义注解、执行耗时和异常日志 | 标注方法自动记录人、动作、对象、结果与时间；不泄漏敏感数据；回滚不被记录为成功 |
| M4-03 | P0 | 基础统计 SQL 与 ECharts 看板 | 工单数量、完成率、类型分布与数据库查询一致 |
| M4-04 | P1 | 站内通知、未读、催办；业务事件订阅及去重 | 重复事件不重复创建消息；用户仅见自己的通知；催办按限流规则 |
| M4-05 | P1 | SLA 规则与定时扫描、超时事件、提醒、未接单重派 | 超时正确识别，重复扫描幂等；重派调用 M2，不直接更新工单 |
| M4-06 | P1 | 质量、返修率、材料成本、人员效率、调度效果报表及实验 | 指标口径清晰，支持日期/校区过滤；统计不虚构结果 |
| M4-07 | P2 | CSV 导出、性能高级看板、多级超时升级 | 防 CSV 公式注入；仅导出授权范围；不影响核心流程 |

### 8.2 验收、返修、消息

验收写 `repair_acceptance`，与 M2 状态更新共享同一事务。验收失败必须填写原因，工单进入 REWORK；管理员协调后调用 M2 重新派单，旧维修及物料记录保留。每工单轮次唯一验收；最终 COMPLETED 后可提交一次评价（速度、态度、质量 1–5 分，均值为总分），不得由维修人员代填。M2 只通过 `EvaluationQueryService` 获取候选人的历史评分；无评价默认80分。

通知用站内消息（轮询，不引入 WebSocket），业务事件在事务提交后产生通知，唯一键 `(event_key, receiver_id)` 防重复。提交后事件处理失败不应回滚已提交业务；采用 `order_flow` 作为持久事件来源，定时补扫缺失通知，保证能够重试；非工单事件使用自身业务表唯一事件标识。消息接收者必须根据实际工单授权关系确定，不能由前端指定任意用户。

### 8.3 SLA 与超时自动处理

| 优先级 | 接单目标（自本轮派单起） | 维修目标（自本轮接单起） |
|---|---:|---:|
| URGENT 特急 | 15分钟 | 2小时 |
| HIGH 紧急 | 1小时 | 8小时 |
| NORMAL 普通 | 4小时 | 48小时 |

规则为模拟配置。另设置待分配工单每4小时提醒、待验收每24小时提醒；不把待验收时长计入实际维修时长。工单优先级由后勤管理员审核确认；本期按自然时间计算，不引入节假日排班。Spring Task 每分钟扫描，使用可注入 `Clock` 进行测试，数据库统一存储 UTC 时间，前端展示 Asia/Shanghai。每次状态转换记录当前阶段开始时间、SLA 规则版本及 deadline 快照，配置修改不追溯历史。

`event_key = orderId:repairRound:phaseVersion:eventType` 唯一索引；扫描只处理目标状态且 deadline <= now 的记录，事件插入与通知同一事务或通过待处理状态补偿重试。接单超时允许自动重派，每轮最多2次，之后提醒管理员；重派检查工单当前版本和状态，若维修人员已接单则不重派。修理超时只提醒，不自动中断维修。定时任务由单实例执行；扩展多实例时仍依赖事件唯一键与 M2 条件更新。M2 与 M4 共同验证竞态，M4 不持有工单表写权限。

### 8.4 Spring AOP 设计

定义 `@OperationLog(action=...)` 与 `@PerformanceMonitor`，通过 `@Aspect`、`@Pointcut`、`@Around`、`@AfterThrowing` 采集关键方法、当前身份、业务对象、耗时、异常类型及脱敏摘要。成功日志以实际事务提交为准（使用事务同步或提交后事件；无事务方法正常返回才标为成功）；失败日志独立持久化，日志失败不得掩盖原始业务异常。避免重复记录同一业务，禁止记录密码、Token、完整图片 URL、个人隐私。审计表只允许追加，界面仅管理员按权限查询。工单流转日志由 M2 管理，AOP 审计不能替代业务流转记录。

### 8.5 数据分析指标

| 指标 | 计算口径 |
|---|---|
| 报修总量 | 按工单创建时间及权限范围统计 |
| 完成率 | 同一创建时间区间的 COMPLETED / 全部非取消、非驳回工单；分母为0显示无数据 |
| 自动派单成功率 | 自动分配成功的调度请求数 / 自动调度请求数；重试按请求 ID 去重 |
| 接单耗时 | 成功接单时间 − 对应轮次派单时间 |
| 维修耗时 | 本轮提交维修结果时间 − 本轮接单时间 |
| SLA 达标率 | 已结束且具备有效 deadline 的阶段中按时完成阶段占比 |
| 返修率 | 存在失败验收的工单数 / 已有验收记录的工单数（工单去重） |
| 满意度 | 已提交评价的总评分均值，展示样本量 |
| 材料成本 | 已出库历史金额 − 已退库对应历史金额 |

不同粒度（工单/维修轮次/调度请求）必须明示，不混用分母。MyBatis SQL 使用 JOIN、COUNT、SUM、AVG、GROUP BY、动态日期和校区条件；多明细 JOIN 前先聚合避免重复计数。ECharts 图表从真实 API 数据生成；演示数据明确标注为模拟种子数据。

### 8.6 工程交付与页面

- 后端 `modules/evaluation/`、`modules/notification/`、`modules/sla/`、`modules/analytics/`、`modules/audit/` 与相应 Mapper XML；关键类 `EvaluationServiceImpl`、`SlaScanTask`、`SlaEventService`、`OperationLogAspect`、`AnalyticsMapper.xml`。
- 前端 `views/quality/`、`views/notification/`、`views/analytics/`、`views/audit/`；验收、评价、返修详情、消息中心、SLA 配置/超时工单、看板、审计查询。
- 老师知识：切面/切入点/通知/代理机制；MyBatis 动态 SQL 与结果映射；IoC/DI、事务；明确 Spring 代理自调用限制。
- 测试目标：`AcceptanceTransactionIT`、`SlaIdempotencyIT`、`AuditTransactionIT`、`AnalyticsMapperIT`。独立完成 SLA 幂等及审计实验。
- 依赖 M2 状态服务及流转记录、M3 维修与成本、M1 身份与限流；向 M2 暴露历史质量查询。

## 9. 数据库与接口契约

### 9.1 数据库归属与关键字段

以下为26张核心表的逻辑设计。各模块负责人编写自己的 DDL 和 Mapper，M1 负责统一合并，任何跨模块字段变更须通知依赖人。使用 MySQL InnoDB、utf8mb4；ID 为 BIGINT，时间字段统一 UTC，所有业务时间由后端生成。除特别标注外，主表有 id、created_at、updated_at；关键业务记录禁止物理删除，用户及字典优先禁用。历史单据引用的记录不得随意级联删除。

| 负责人 | 表名 | 关键字段 / 约束 |
|---|---|---|
| M1 | sys_user | id, username UNIQUE, password_hash, display_name, status, auth_version |
| M1 | sys_role | id, role_code UNIQUE, role_name |
| M1 | sys_user_role | user_id, role_id；联合唯一 |
| M1 | campus_location | id, parent_id, level, name, x_meter, y_meter, status；父级自关联 |
| M1 | fault_category | id, name, status |
| M1 | worker_profile | id, user_id UNIQUE, base_location_id, on_duty, capacity, active_count, last_assigned_at；0≤active_count≤capacity |
| M1 | worker_skill | worker_id, category_id, proficiency；联合唯一 |
| M1 | worker_area | worker_id, location_id；联合唯一 |
| M1 | file_metadata | id, owner_id, object_key UNIQUE, media_type, size, binding_state, expires_at |
| M2 | repair_order | id, order_no UNIQUE, reporter_id, worker_id（档案ID，可空）, category_id, location_id, title, description, priority, status, version, request_key, request_hash, repair_round, phase_started_at, deadline, sla_rule_version, claim_open；(reporter_id,request_key) UNIQUE |
| M2 | order_attachment | order_id, file_id, repair_round, attachment_type；file_id UNIQUE（单次绑定），关联工单与文件 |
| M2 | order_flow | id, order_id, actor_user_id（系统操作可空）, action, from_status, to_status, old_worker_id, new_worker_id, version, repair_round, reason, occurred_at；(order_id,version) UNIQUE |
| M2 | dispatch_record | id, order_id, request_id, attempt_no, strategy, config_version, candidate_count, score_detail, worker_id, outcome；(request_id,attempt_no) UNIQUE |
| M2 | dispatch_config | id, version UNIQUE, strategy, weights, distance_scale, enabled |
| M3 | repair_record | id, order_id, repair_round, worker_id, progress, diagnosis, measures, started_at, finished_at；(order_id,repair_round) UNIQUE |
| M3 | material_category | id, name, status |
| M3 | material | id, sku UNIQUE, category_id, name, specification, unit, unit_price, stock_quantity, safe_stock, status |
| M3 | material_request | id, repair_record_id, requester_id, status, approver_id, approved_at, issued_at |
| M3 | material_request_detail | id, request_id, material_id, quantity, returned_qty, consumed_qty, issue_unit_price；(request_id,material_id) UNIQUE |
| M3 | stock_record | id, material_id, request_detail_id（普通入库可空）, movement_type, quantity_delta, unit_price, operation_key UNIQUE, operator_id, balance_after |
| M4 | repair_acceptance | id, order_id, repair_round, reporter_id, passed, reason；(order_id,repair_round) UNIQUE |
| M4 | repair_evaluation | id, order_id UNIQUE, reporter_id, worker_id, speed_score, attitude_score, quality_score, content |
| M4 | notification | id, receiver_id, order_id（可空）, event_key, type, content, read_at；(event_key,receiver_id) UNIQUE |
| M4 | sla_rule | id, priority, version, accept_minutes, repair_minutes, enabled；(priority,version) UNIQUE |
| M4 | sla_event | id, order_id, event_key UNIQUE, phase_version, event_type, status, retry_count, deadline, detected_at |
| M4 | operation_log | id, actor_user_id, action, target_type, target_id, outcome, duration_ms, trace_id, error_type, occurred_at |

**特别说明：** `worker_id` 一律引用 `worker_profile.id`，用户账号一律使用 `user_id`，不得混用。M1 拥有 worker_profile 基础字段，M2 通过 M1 提供的容量更新接口在同一事务中维护 active_count 和 last_assigned_at；启用状态与容量调整也必须加锁并保证不低于现有负载。维修轮次在每次重新分配时递增（初次分配为1），拒单或未接单轮次可以没有 repair_record；转派完成交接后建立新轮次。这样同一轮次只需一个维修记录且不覆盖历史。SLA 规则版本快照由 M2 在状态转换时从 M4 的规则服务取得；扫描依据快照，不反向修改历史截止时间。

```mermaid
erDiagram
    SYS_USER ||--o{ SYS_USER_ROLE : has
    SYS_ROLE ||--o{ SYS_USER_ROLE : defines
    SYS_USER ||--o| WORKER_PROFILE : owns
    WORKER_PROFILE ||--o{ WORKER_SKILL : has
    FAULT_CATEGORY ||--o{ WORKER_SKILL : requires
    WORKER_PROFILE ||--o{ WORKER_AREA : serves
    CAMPUS_LOCATION ||--o{ WORKER_AREA : covers
    SYS_USER ||--o{ REPAIR_ORDER : reports
    WORKER_PROFILE o|--o{ REPAIR_ORDER : assigned
    FAULT_CATEGORY ||--o{ REPAIR_ORDER : categorizes
    CAMPUS_LOCATION ||--o{ REPAIR_ORDER : locates
    REPAIR_ORDER ||--o{ ORDER_ATTACHMENT : contains
    FILE_METADATA ||--o| ORDER_ATTACHMENT : binds
    REPAIR_ORDER ||--o{ ORDER_FLOW : tracks
    REPAIR_ORDER ||--o{ DISPATCH_RECORD : dispatches
    REPAIR_ORDER ||--o{ REPAIR_RECORD : repaired
    REPAIR_RECORD ||--o{ MATERIAL_REQUEST : consumes
    MATERIAL_REQUEST ||--|{ MATERIAL_REQUEST_DETAIL : includes
    MATERIAL ||--o{ MATERIAL_REQUEST_DETAIL : references
    MATERIAL ||--o{ STOCK_RECORD : changes
    REPAIR_ORDER ||--o{ REPAIR_ACCEPTANCE : inspected
    REPAIR_ORDER ||--o| REPAIR_EVALUATION : rated
    REPAIR_ORDER ||--o{ SLA_EVENT : monitored
```

索引建议：工单 `(status,deadline)` 支持 SLA 扫描，`(worker_id,status)` 支持任务量校验，`(reporter_id,created_at)` 支持个人列表，`(location_id,category_id,status)` 支持重复报修筛选；流水 `(material_id,created_at)`、通知 `(receiver_id,read_at,created_at)`、审计 `(actor_user_id,occurred_at)`。关键查询使用 EXPLAIN 验证，不盲目添加索引。

### 9.2 Java Service 接口（第一阶段冻结）

下列签名为小组开发契约，不是已存在的代码。每个成员在 `contracts/` 中提供自己的接口及 DTO；通过 Spring 构造器注入，避免跨模块直接调用 Mapper。所有涉及业务写入的方法均接收服务端构造的 Actor，禁止信任客户端传入的操作者 ID。查询返回不可变 DTO，不直接暴露数据库 Entity 或密码字段。

```java
// common/contract: 共享类型示意
public record Actor(Long userId, Set<String> roles, boolean system) {}
public record OrderSnapshot(long id, Long reporterId, Long workerId,
    long categoryId, long locationId, String priority, String status,
    long version, int repairRound, Instant deadline) {}
public record WorkerCandidate(long workerId, long userId, int capacity,
    int activeCount, Integer distanceMeters, int proficiency,
    int qualityScore, Instant lastAssignedAt) {}
public record TransitionCommand(long orderId, long expectedVersion,
    OrderAction action, Long targetWorkerId, String reason) {}
public record DispatchResult(boolean assigned, Long workerId,
    String outcome, long orderVersion) {}
```

Actor.system 仅限服务端定时任务创建，不得由 HTTP DTO 反序列化。`OrderAction` 枚举定义在 M2 契约中，包含 REVIEW_APPROVE、REVIEW_REJECT、REQUEST_INFO、RESUBMIT、CANCEL、ASSIGN、CLAIM、ACCEPT、DECLINE、TRANSFER、COMPLETE_REPAIR、ACCEPT_RESULT、REQUEST_REWORK、REQUEUE_REWORK、REQUEUE_TIMEOUT。分配类动作只允许通过 DispatchService 公共命令进入，普通状态转换接口拒绝绕过调度事务。`OrderSnapshot` 等 DTO 扩展时保持兼容。

| 提供方 | 接口 / 方法签名 | 消费方与约定 |
|---|---|---|
| M1 | `IdentityService.requireActor()` → Actor | 全员；取当前认证上下文 |
| M1 | `DictionaryService.isValidLocation(long id)` → boolean；`isActiveCategory(long id)` → boolean | M2；提交前验证字典 |
| M1 | `WorkerDirectoryService.findEligible(long categoryId,long locationId)` → List<WorkerCandidate> | M2；硬约束筛选，M2 补充质量分 |
| M1 | `WorkerDirectoryService.lockAndReserve(long workerId,long categoryId,long locationId)` → boolean；`release(long workerId)` → void | M2；必须在现有事务中调用，锁定档案并复验资格与容量；释放需核对工单旧状态 |
| M1 | `FileStorageService.upload(MultipartFile file,Actor actor)` → FileInfo；`bind(long fileId,long orderId,Actor actor)` → void；`accessUrl(long fileId,Actor actor)` → String | M2/M3；绑定与 order_attachment 写入同一 DB 事务；读取鉴权由 M2 查询归属 |
| M2 | `WorkOrderQueryService.requireVisible(long id,Actor actor)` → OrderSnapshot | M1/M3/M4；查询本人或授权工单 |
| M2 | `WorkOrderService.transition(TransitionCommand cmd,Actor actor)` → OrderSnapshot | M3/M4；统一状态检查、事务与流转；内部命令可复用当前事务 |
| M2 | `WorkOrderService.lockForBusiness(long orderId,Actor actor)` → OrderSnapshot | M3/M4；在已有事务中锁工单并校验当前版本、角色和归属，之后执行子模块写入 |
| M2 | `DispatchService.autoAssign(long id,long expectedVersion,Actor actor)` → DispatchResult；`claim(long id,long expectedVersion,Actor actor)` → DispatchResult | 后勤/维修人员；统一分配命令 |
| M2 | `DispatchService.reassignExpired(long id,long expectedVersion,Actor actor)` → DispatchResult | M4；复验阶段 deadline，限制重派次数，冲突返回可识别结果 |
| M2 | `WorkOrderAttachmentService.attach(long orderId,long fileId,int round,String type,Actor actor)` → void | M3；由 M2 写附件关联，调用 M1 绑定元数据；重复绑定拒绝 |
| M3 | `MaintenanceQueryService.isSettled(long orderId,int round)` → boolean | M2；转派/完成前检查维修物料已结算 |
| M3 | `MaintenanceQueryService.listRecords(long orderId,Actor actor)` → List<RepairRecordView>；`InventoryQueryService.cost(long orderId,Actor actor)` → BigDecimal | M4；只读维修及成本信息 |
| M4 | `EvaluationQueryService.workerQuality(long workerId)` → OptionalInt | M2；0–100 历史质量分；无值使用80 |
| M4 | `SlaRuleService.resolve(String priority,String phase,Instant start)` → SlaDeadline | M2；返回 deadline 和规则版本 |
| M4 | `NotificationService.publish(NotificationCommand cmd)` → void | 其他模块；以持久事件键去重，提交后触发 |

附加契约：`FileInfo(fileId, mediaType, size)`；`SlaDeadline(deadline, ruleVersion)`；`NotificationCommand(eventKey,receiverId,orderId,type,content)`；`RepairRecordView(recordId,repairRound,workerId,progress,diagnosis,measures,startedAt,finishedAt)`。缺失的读模型字段只能通过共同评审补充。`WorkerDirectoryService.findEligible` 返回的距离/质量允许后续补充；质量查询保持独立，避免 M1 依赖 M4。M1 文件绑定元数据方法不反向写 M2 表，M2 负责附件关联；上传鉴权和已绑定读取通过查询接口单向调用，禁止形成 Bean 循环。

### 9.3 REST API 路由与责任矩阵

| 负责人 | 方法与路径（统一 /api 前缀） | 请求/结果要点 |
|---|---|---|
| M1 | POST /auth/register、/auth/login、/auth/refresh、/auth/logout | 登录凭证、Token；错误不泄漏账号存在性 |
| M1 | GET /auth/me；PUT /users/me/password | 当前用户及权限；修改密码撤销旧凭证 |
| M1 | GET/POST/PUT /admin/users、/admin/roles | 管理员用户与角色管理；分页与版本校验 |
| M1 | GET /dictionaries/locations、/dictionaries/fault-types | 活跃字典；管理写接口在 /admin/dictionaries |
| M1 | GET/PUT /admin/workers | 技能、服务区域、位置、容量与状态 |
| M1 | POST /files/upload；GET /files/{id}/url | multipart 上传、授权签名 URL |
| M2 | POST /orders | title, description, categoryId, locationId, fileIds；Idempotency-Key |
| M2 | GET /orders；GET /orders/{id}；GET /orders/{id}/flows | 分页列表、详情与流转记录，按身份过滤 |
| M2 | POST /orders/{id}/review、/resubmit、/cancel | expectedVersion、审核动作/原因 |
| M2 | POST /orders/{id}/dispatch、/manual-dispatch、/claim、/transfer | expectedVersion、必要 targetWorkerId；授权与条件更新 |
| M2 | GET /dispatch/candidates；GET/PUT /admin/dispatch-config | 候选分数、策略配置，管理员专用 |
| M2 | GET /claim-pool | 仅返回符合资格且开放抢单的摘要 |
| M3 | GET /maintenance/tasks；POST /orders/{id}/accept、/decline | expectedVersion、原因；调用 M2 状态接口 |
| M3 | POST /orders/{id}/repair-progress、/complete | 当前轮次、描述、fileIds、expectedVersion |
| M3 | GET/POST/PUT /materials、/material-categories | 物料目录与安全库存，不允许直接更新 stock_quantity |
| M3 | POST /inventory/inbound；GET /inventory/records | 入库与流水；operationKey |
| M3 | POST /material-requests；POST /material-requests/{id}/review、/outbound、/return | 明细、审批、出库、退库；权限、状态、幂等 |
| M4 | POST /orders/{id}/inspection、/evaluation、/urge | 验收结果、评分或催办；当前轮次与授权 |
| M4 | GET /notifications；PATCH /notifications/{id}/read | 本人消息及已读状态 |
| M4 | GET/PUT /admin/sla-rules；GET /admin/sla-events | SLA 配置及超时记录 |
| M4 | GET /statistics/overview、/trends、/workers、/materials | startDate, endDate, campusId；指标口径见8.5 |
| M4 | GET /admin/operation-logs | 日志分页、过滤及权限 |

以上斜线并列的接口表示各自独立路由。统一成功响应 `{ "code": 200, "message": "操作成功", "data": {...} }`；分页 data 为 `{records,total,page,size}`，page 从1开始、size 默认20且最大100。错误使用真实 HTTP 状态码：400 参数错误、401 未认证、403 无权限、404 不存在或不应披露资源、409 状态/并发冲突、429 限流、503 依赖不可用、500 未知系统异常。错误体增加 traceId，禁止返回内部 SQL、堆栈、Token。所有写入操作均按服务端身份授权，工单状态写入要求 expectedVersion；库存以领用单状态和幂等键控制。

### 9.4 跨模块事务与事件统一规范

- 工单主状态更新 + 业务流转记录 + 容量计数使用同一 MySQL 事务；维修接单创建记录、完成维修提交记录、验收结果与对应状态也必须共享事务。
- 状态服务和容量服务使用 REQUIRED（需要已有事务的内部方法可用 MANDATORY），避免自调用绕过 Spring 代理；外部公共 Service 通过 Spring Bean 调用。
- 统一锁顺序：工单 → 维修人员档案（按 ID）→ 维修记录/领用单 → 物料（按 ID）。普通入库只锁物料；涉及工单的库存/验收操作先锁工单。跨模块读方法不能反向加锁形成死锁。数据库死锁或超时按有限次数重试幂等命令，不盲目重复写入。
- 业务通知在提交后发出，使用唯一事件键和持久业务记录补扫；审计记录需反映提交或回滚结果。Redis、对象存储和数据库之间不假设存在同一事务。
- M2 的重派入口在工单锁内重新校验当前状态、版本、截止时间以及重派次数；M4 只触发命令，不绕开状态机。

## 10. 工程结构与协作规则

### 10.1 规划目录

```text
dhu-fix/
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/dhu/fix/
│       │   │   ├── DhuFixApplication.java
│       │   │   ├── common/            # 统一响应、异常、基础契约
│       │   │   ├── config/            # M1
│       │   │   ├── security/          # M1
│       │   │   └── modules/
│       │   │       ├── system/        # M1
│       │   │       ├── files/         # M1
│       │   │       ├── workorder/     # M2
│       │   │       ├── dispatch/      # M2
│       │   │       ├── maintenance/   # M3
│       │   │       ├── inventory/     # M3
│       │   │       ├── evaluation/   # M4
│       │   │       ├── notification/ # M4
│       │   │       ├── sla/           # M4
│       │   │       ├── analytics/     # M4
│       │   │       └── audit/         # M4
│       │   └── resources/
│       │       ├── application.yml
│       │       ├── mybatis-config.xml
│       │       └── mapper/<module>/
│       └── test/java/com/dhu/fix/
├── frontend/
│   ├── package.json
│   ├── package-lock.json
│   └── src/
│       ├── api/
│       ├── views/<module>/
│       ├── components/
│       ├── layouts/
│       ├── router/
│       ├── stores/
│       └── utils/
├── sql/
│   ├── migrations/                    # 01_system.sql ... 04_quality.sql
│   ├── schema.sql                     # M1 合并并验证
│   └── seed.sql                       # 共同维护模拟数据
├── docs/
│   ├── api/
│   ├── tests/
│   ├── experiments/M1/ ... M4/
│   └── superpowers/                   # 可放置本设计和后续子任务计划
├── docker-compose.yml
├── .env.example
├── .gitignore
└── README.md
```

每个业务模块内包含 `controller/`、`service/`、`service/impl/`、`mapper/`、`entity/`、`dto/`、`vo/`、`contracts/`；按需增加 `enums/`、`strategy/`、`task/`、`aspect/`，不创建无意义空目录。Mapper XML 的 namespace 必须匹配 Java Mapper 全限定名；开启驼峰映射，明确 `resultMap`，复杂 SQL 可单测验证；不重复注册 Starter 或手工创建 SqlSession。

### 10.2 Git 分支及代码评审

- `main`：验收稳定版本；`develop`：集成分支；`feature/m1-security`、`feature/m2-dispatch`、`feature/m3-inventory`、`feature/m4-quality`：各自工作分支，可按任务再细分。
- 每次提交对应独立功能/测试，示例 `feat(dispatch): add weighted assignment strategy`、`test(inventory): verify rollback on insufficient stock`。提交前检查 `git status` 和暂存差异；不使用无审查的 `git add .`。
- M1 评审 M2（安全/并发），M2 评审 M3（工单状态/事务），M3 评审 M4（数据口径/事务），M4 评审 M1（审计/安全）；最终涉及状态、权限、数据库变更须对应所有者同意。
- 公共配置、路由、依赖由 M1 统筹；各模块的业务路由拆分到独立文件，由主路由导入。SQL migration 追加式修改，禁止私自改掉已合并字段；开发库可重建，但不得默认删除他人数据。
- 不提交 `.env`、本地密码、JWT 密钥、真实个人信息、`target/`、`node_modules/`、`var/private-files/` 本地上传内容及 IDE 缓存。仅提交 `.env.example` 与模拟种子数据。远程推送、部署、付费、破坏性操作由小组明确授权。

### 10.3 共同启动与并行开发条件

先由四人共同完成状态机、DTO、ER、API 和角色权限冻结；M1 负责可运行脚手架，M2/3/4 同时编写自己的 SQL、测试及前端 Mock。M1 不需要先完成全部 Security/Redis/文件服务才允许其他成员开始开发。测试替身仅存在于 test 或受控 Mock 前端，不进入生产配置。

| 集成点 | 提供方 | 消费方 | 首次联调内容 |
|---|---|---|---|
| 登录及字典 | M1 | M2/M3/M4 | 登录、角色数据范围、Axios 响应 |
| 图片存储 | M1 + M2 | M2/M3 | 上传、绑定、授权访问、失败补偿 |
| 工单状态契约 | M2 | M3/M4 | 接单、维修完成、验收与返修 |
| 维修物料查询 | M3 | M2/M4 | 结算校验、成本统计 |
| SLA 与历史质量 | M4 | M2 | deadline 快照、质量默认值、超时重派 |
| 业务事件和审计 | M4 | 全员 | 提交后通知、回滚日志 |

## 11. 测试、实验及验收

### 11.1 全局完成标准（Definition of Done）

- [ ] 本模块所有 P0 功能已联通 UI、Controller、Service、Mapper 和数据库；约定的 P1 功能逐项验收，未实现者明确列入限制。
- [ ] 至少一个自写 Mapper XML 动态查询、一个复杂映射、一个明确的事务或 AOP 使用，并附可解释代码证据。
- [ ] 正常、非法参数、权限越界、状态错误、并发/幂等（适用时）均有测试。
- [ ] 后端单元及集成测试通过；前端类型检查、构建和关键操作验证通过；错误响应遵守统一契约。
- [ ] 更新 OpenAPI、DDL、运行说明及个人工作记录；交叉评审已完成；没有真实密钥或私有用户信息。

统一执行命令（规划约定，初始化后以实际脚本为准）：

```bash
# 后端单元测试及集成测试（Maven Surefire/Failsafe 由 M1 配置）
cd backend
mvn clean verify
# 运行某个独立单元测试
mvn -Dtest=DispatchStrategyTest test
# 前端（约定 package.json 包含 typecheck 和 test 脚本）
cd ../frontend
npm ci
npm run typecheck
npm run test
npm run build
```

集成测试使用隔离测试库和临时文件目录，禁止连接真实业务库或写入开发人员的私有文件目录。若 Compose 服务未启动，应明确失败并记录，而不是跳过关键测试后宣称全部通过。

### 11.2 关键端到端验收用例

| ID | 场景 | 预期结果 | 负责 |
|---|---|---|---|
| E01 | 报修用户登录、上传照片、提交故障 | 工单及附件关联正确，仅本人能查看 | M1/M2 |
| E02 | 管理员审核、自动派单 | 满足技能/区域/容量，派单有评分与历史 | M2 |
| E03 | 同时50个请求领取同一工单 | 恰好1个合法分配，其他冲突/限流，容量只增加1 | M2 |
| E04 | 同一人员容量为1，两个不同工单并发派单 | 最多1个新任务成功，不能超容量 | M1/M2 |
| E05 | 维修人员接单、登记过程、领用多物料 | 维修记录及材料明细正确 | M2/M3 |
| E06 | 两项物料中第二项不足 | 两项库存、流水、领用单状态全部保持原值 | M3 |
| E07 | 同一出库命令重复提交 | 不重复扣减；相同请求幂等或冲突 | M3 |
| E08 | 维修完成→用户验收失败→返修→再次完成 | 新轮次，原维修和库存记录不丢失 | M2/M3/M4 |
| E09 | 验收通过但不评价 | 工单正常完成，不阻塞容量释放；随后可评价一次 | M2/M4 |
| E10 | 定时扫描同一超时工单3次 | 同一阶段/事件只生成一次有效提醒 | M4 |
| E11 | 超时重派与接单同时发生 | 仅一个合法状态结果，禁止已接单后被旧扫描重派 | M2/M4 |
| E12 | 低权限用户直接调用管理接口/读取他人图片 | 403/404，无信息泄漏 | M1/全员 |
| E13 | 报修描述包含脚本、SQL 特殊字符 | 作为文本安全展示；参数化查询不改变 SQL 语义 | M1/M2 |
| E14 | Redis 或对象存储异常 | 按约定返回503/回源，不绕过安全或创建坏数据 | M1/M2 |
| E15 | 业务事务故意回滚 | AOP 不记录为成功，错误日志可追踪且无敏感信息 | M3/M4 |
| E16 | 固定种子数据查询统计 | 与 SQL 手工核算一致，分母为0显示无数据 | M4 |

### 11.3 每人独立技术实验

| 人员 | 实验设计 | 指标与验收 |
|---|---|---|
| M1 | 固定字典数据和请求数，分别冷缓存/热缓存/禁用缓存；限流测试分别使用正常和突发请求 | 记录 P50/P95、数据库访问次数、允许/拒绝数量；受限请求返回429；缓存失效和撤销测试通过。不预设性能提升比例 |
| M2 | 固定随机种子，30名模拟维修人员、500个带时间与处理时长的模拟工单；轮询/最小负载/加权共享硬约束、初始状态和完成释放规则 | 比较平均距离、任务负载标准差、分配成功率、技能匹配率、紧急工单距离、算法耗时；技能匹配100%；单工单和容量并发不变量成立。不宣称加权必然最优 |
| M3 | 物料 A、B 的固定库存；并发出库、注入第二项不足或流水写入失败；重复提交及退库 | 负库存数0、重复流水数0、部分提交数0；库存余额=初始库存+流水净变动；保存事务前后 SQL 快照 |
| M4 | 注入固定 Clock，构造未超时/已超时/已完成/已提醒工单；多次扫描及并发接单；对照固定数据库样本 | 超时识别符合规则、重复提醒数0、状态合法；统计与手算一致；审计区分成功/回滚 |

每项实验保存 `docs/experiments/Mx/README.md`、脚本/测试代码、环境版本、输入数据、原始结果及结论；报告不得使用模拟图表冒充实际实验。JMeter 可用于接口级并发测试；事务正确性必须同时验证数据库最终状态，不能只看 HTTP 成功数。

## 12. 里程碑、工作量与交付

### 12.1 四周里程碑（以实际剩余时间为准）

| 阶段 | M1 | M2 | M3 | M4 | 共同验收门槛 |
|---|---|---|---|---|---|
| 第1周：设计与基础 | M1-01，认证与公共响应骨架 | M2-01/02 设计与状态测试 | M3-01/03 表及测试、Mock | M4-01/02 设计与测试 | G1：冻结角色、状态、接口、数据库；脚手架可运行 |
| 第2周：P0 业务 | M1-02/03/04/05 | M2-01/02/03/04 | M3-01/02/03/04 | M4-01/02/03 | G2：从报修、派单、维修、库存到验收全链路可运行 |
| 第3周：企业级创新 | M1-06/07 | M2-05/06 | M3-05/06 | M4-04/05/06 | G3：缓存限流、并发、库存、SLA、四项实验通过 |
| 第4周：交付 | 部署文档、安全复核 | 调度与流程回归 | 库存与数据核对 | 统计与审计复核 | G4：干净环境复现、全链路回归、报告及视频完成 |

任一门槛未通过，先修复本阶段问题，再增加下一阶段功能。P2 仅在 G3 完成且保留足够验收时间时实施。若实际不足四周，保持四人核心职责不变，优先裁剪 CSV、模糊重复识别、高级自动升级等 P2，再评审 P1，不应直接取消课程核心技术。

### 12.2 工时与分工公平性

| 工作类型 | M1 | M2 | M3 | M4 |
|---|---:|---:|---:|---:|
| 需求及数据库设计 | 7 | 8 | 8 | 7 |
| 基础架构与公共组件 | 14 | 3 | 3 | 4 |
| 后端业务开发 | 22 | 27 | 27 | 23 |
| 前端页面开发 | 13 | 16 | 17 | 18 |
| 特色技术与实验 | 12 | 15 | 14 | 15 |
| 测试及系统联调 | 10 | 10 | 10 | 10 |
| 个人报告及展示 | 8 | 8 | 8 | 8 |
| 规划工时（h） | 86 | 87 | 87 | 85 |
| 计划比例 | 25% | 25% | 25% | 25% |

合计345人时，是上一轮完整升级方案的粗估而非实测。每人约85–87小时只是均衡规划，不代表任务耗时精确相等。M1 公共架构是其他模块依赖，不能再要求 M1 单独承担全部部署或公共前端设计；M2 算法与并发、M3 事务、M4 运维与报表是各自风险点。每周根据实际任务复杂度、测试修复和审查负担调整，不按代码行数考核。最终 PPT 填写真实名字与实际贡献比例，总和100%。

### 12.3 最终交付清单

- [ ] 小组：后端及前端完整源码、数据库 schema/seed/migrations、依赖锁定、Compose、环境变量示例、README 与 API 文档。
- [ ] 小组：统一架构图、ER 图、工单状态图、关键业务时序图、测试报告、四项实验的可复现材料。
- [ ] M1：运行部署与安全配置说明、认证/限流/缓存/上传证据。
- [ ] M2：派单算法说明、状态机与并发测试、算法实验结果。
- [ ] M3：维修和库存设计、事务回滚证据、库存并发结果。
- [ ] M4：SLA、审计、统计口径及幂等实验结果。
- [ ] 全员：每人独立完成整个系统的期末报告，个人贡献章节具体到实现、测试、提交和问题解决；不得把四份模块报告拼成个人报告。
- [ ] 小组：项目压缩包、5分钟内 PPT、实际运行视频；不含真实密钥、私人数据、编译缓存或不必要的大文件。

建议 README 记录从空环境启动的具体命令：复制环境变量模板并填写本地测试凭据、启动 Compose、导入 SQL、运行 `mvn spring-boot:run`、前端 `npm ci && npm run dev`；写明端口、四种模拟角色登录方式及测试流程。只提供开发演示凭据，不复用任何真实账号密码。以上命令需要实际实现和验证后才能标记成功。

### 12.4 五分钟展示方案

| 内容 | 时长 |
|---|---:|
| 项目与成员 | 10秒 |
| 实际问题及需求 | 30秒 |
| 技术栈及架构 | 35秒 |
| 模块与流程 | 30秒 |
| 四人关键技术（安全/算法/事务/运维） | 55秒 |
| 挑战与测试成果 | 30秒 |
| 实际运行视频 | 85秒 |
| 分工比例及总结 | 15秒 |
| 合计 | 290秒（4分50秒） |

演示推荐：学生登录→上传故障图片→提交报修→后勤审核→系统显示候选评分并自动派单→维修人员接单→申请物料→管理员确认出库→提交维修结果→用户验收/评价→管理员查看看板、SLA 与审计。对并发抢单、库存回滚及超时幂等使用真实测试结果简短展示，不现场等待真实 SLA 时间。

## 13. 参考资料与设计边界

### 13.1 课程依据

用户提供的老师课件：`week10 持久化框架MyBatis .ppt`、`week11 MyBatis的核心配置.pptx`、`week12 动态SQL.pptx`、`week13 Spring框架.pptx`、`week14 Spring AOP.pptx`、`week15 SSM框架整合.pptx`。课程明确覆盖 MyBatis、动态 SQL、Spring IoC/DI、AOP 和 SSM 整合。Spring Boot、Vue、Redis、Security、JWT 等为本项目的课外扩展建议，不能描述成老师课件已明确要求的内容。

### 13.2 业务及开发方法参考（本轮核查）

- [obra/superpowers](https://github.com/obra/superpowers)：软件设计与任务执行方法参考。
- [brainstorming](https://github.com/obra/superpowers/blob/main/skills/brainstorming/SKILL.md)：明确目标、非目标、方案取舍与边界，再进行设计评审。
- [writing-plans](https://github.com/obra/superpowers/blob/main/skills/writing-plans/SKILL.md)：拆分可独立测试的小任务，明示文件和接口、先测试后实现、验证与提交。
- [srxing/campus-repair-system](https://github.com/srxing/campus-repair-system)：校园报修、派单、催办、评价、日志及界面参考。核查时公开根目录主要为 README 与界面截图，无完整源码工程。本项目的多因素算法、并发事务、四人模块契约等为自主设计，不宣称来自该仓库的已实现代码。原 README 的状态流转和时限不直接照搬。

### 13.3 后续定向学习资料（待各成员核实版本与许可证）

| 成员 | 项目/文档 | 学习目标 |
|---|---|---|
| 全员 | [MyBatis-Plus Samples](https://github.com/baomidou/mybatis-plus-samples)、[MyBatis](https://mybatis.org/mybatis-3/) | Mapper XML、动态 SQL、结果映射、框架整合 |
| M1 | [RuoYi-Vue](https://github.com/yangzongzhuan/RuoYi-Vue)、[Spring Security](https://docs.spring.io/spring-security/reference/)、[Redis](https://redis.io/docs/latest/)、[Java NIO Files](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/nio/file/Files.html) | 安全配置、缓存、限流、本地私有文件存储 |
| M2 | [Redisson](https://github.com/redisson/redisson) | 分布式锁及释放语义 |
| M3 | [jshERP](https://github.com/jishenghua/jshERP)、[Spring 事务](https://docs.spring.io/spring-framework/reference/data-access/transaction.html) | 物料、库存流水及事务 |
| M4 | [Apache ECharts](https://github.com/apache/echarts)、[Spring AOP](https://docs.spring.io/spring-framework/reference/core/aop.html) | 看板、审计及切面 |

参考代码前核实许可证和版本，标注来源，禁止直接将他人完整项目作为自主课程成果。本轮未克隆、编译或运行参考仓库，也未创建实际项目代码或执行测试。

### 13.4 立项待决策及风险控制

- [ ] 确认教师允许 Boot + Vue 替代传统 JSP/XML 配置式 SSM；保留原生 Mapper XML、明确 IoC/DI 与 AOP 的教学对应。
- [ ] 确认四名成员实名、实际可用时间与负责模块；以本计划25%为初始分配，不虚报最终贡献。
- [ ] 评审 DB 表结构、Service DTO、状态机、SLA 口径及并发锁顺序；定稿后分模块实施。
- [ ] 确认 JDK、Maven、Node、Spring Boot/Plus/Redisson/Java NIO 文件存储 等兼容版本与本机可部署性。
- [ ] 确认默认派单权重、SLA 时限、坐标与限流参数均为课程模拟配置，并用实验验证调整。
- [ ] 统一 P0/P1 验收范围；在完整系统可运行之前不引入新大型依赖。

**方法执行边界：** 本文为依据 Superpowers 公开说明整理的合并式系统设计与四人任务计划，而非运行了该插件、已完成独立代理评审或实施代码。交付后由小组确认设计，再按各任务细化具体文件与测试用例；实际执行时再进行独立代码审查、测试驱动实现和验证。本文已做一致性自查，不将计划当作实测结果。
