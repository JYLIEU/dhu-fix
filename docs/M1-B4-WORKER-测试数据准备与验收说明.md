# DHU-FIX M1-B4：WORKER 测试数据准备与验收说明

## 1. 本补丁的边界

本补丁只提供 **只读 SQL 检查脚本** 和通过现有业务接口准备测试数据的操作说明。

它刻意不通过 SQL 插入或修改以下业务数据：

- 不创建管理员；继续使用项目已有的 `dhu_admin`。
- 不创建 `sys_user`、`sys_user_role` 中的 WORKER 账号或角色关联。
- 不直接插入 `worker_profile`。
- 不直接插入 `worker_skill`、`worker_area`。
- 不修改已有字典或正式业务数据。
- 不包含删除、清空、重置或回滚数据的 SQL。

原因：项目已经实现了 WORKER 账号创建、独立建档、技能管理、区域管理、容量和在岗状态管理。若用 SQL 直接写入这些表，会绕过并重复验证已有业务逻辑。

## 2. 必须遵守的数据库安全要求

1. 使用专门的 B4 MySQL 测试数据库，不能使用正式 `dhu_fix`。
2. 不要直接复用 `dhu_fix_m1_concurrency_test`，除非项目负责人明确批准；历史报告说明该库用于并发验收，应该保护已有证据。
3. 执行任何 SQL 前，先运行 `sql/test-data/m1_b4_mysql_precheck.sql`，核对数据库名、主机、端口和 `server_uuid`。
4. 如果数据库身份不明确、目标不是专用测试库、必要表缺失，立即停止。
5. 本补丁 SQL 均为 SELECT，只读，不创建表、不插入、不更新、不删除。
6. 不把管理员密码、测试密码、JWT、Token 或数据库凭据写入文档或 SQL。

## 3. 已有业务流程（必须复用）

### 3.1 使用已有管理员

使用现有 `dhu_admin` 正常登录，取得当前会话。不要新建 `m1-b4-admin`，不要修改 `dhu_admin` 的密码、角色或账号状态。

### 3.2 创建 WORKER 账号

接口：`POST /api/admin/workers/accounts`

请求示例（密码请在本地自行设置，不要把真实密码发给 ChatGPT）：

```json
{
  "username": "m1b4_worker_01",
  "password": "请在本地设置符合规则的测试密码",
  "displayName": "M1-B4测试维修人员01"
}
```

约束来自 `RegisterRequest`：
- username：非空，最多 64 个字符。
- password：非空，至少 8 个字符，UTF-8 编码不超过 72 字节。
- displayName：非空，最多 100 个字符。
- 客户端不传角色；服务端固定授予 `WORKER`。
- 此接口只创建账号及角色关联，不创建维修人员档案。

建议使用唯一的测试用户名，例如 `m1b4_worker_01`、`m1b4_worker_02`。如果用户名已存在，不要删除或覆盖；先查询确认它是否属于本轮测试。

### 3.3 查询未建档 WORKER 账号

接口：`GET /api/admin/workers/accounts?keyword=m1b4_worker_01&page=1&size=20`

从返回结果取得数据库生成的 `userId`。不要假设 ID，也不要手工指定 ID。

### 3.4 独立创建维修人员档案

接口：`POST /api/admin/workers`

请求示例：

```json
{
  "userId": 由上一步返回的数据库 userId,
  "capacity": 3,
  "baseLocationId": 由字典接口返回的二级楼栋 ID
}
```

注意：
- capacity 必须是 JSON 整数，且大于等于 0。
- baseLocationId 可空；非空必须是启用校区下的有效二级楼栋。
- 新档案初始 `on_duty=false`、`active_count=0`。
- 账号和档案是两个独立业务操作，不能合并为直接 SQL 插入。

### 3.5 准备字典数据

字典创建已有业务接口，应优先通过接口创建测试专用数据，避免 SQL 绕过 `DictionaryWriteService` 的 SERIALIZABLE 范围锁、父子层级验证和重名校验。

使用现有管理员会话：

- `POST /api/admin/dictionaries/locations`
  - 校区：`{"name":"M1-B4-测试校区","level":1}`
  - 楼栋：`{"name":"M1-B4-测试楼栋","level":2,"parentId":上一步返回的校区ID}`
  - 末级地点：`{"name":"M1-B4-测试地点","level":3,"parentId":上一步返回的楼栋ID}`
- `POST /api/admin/dictionaries/fault-types`
  - 故障类别：`{"name":"M1-B4-测试故障-水电"}`

每次使用接口响应中的数据库生成 ID，不要假设 ID。若同名记录已经存在，先查询并确认归属，不要重复创建或删除。

### 3.6 配置技能、服务区域、在岗和容量

假设已取得 `workerId`、`categoryId`、`campusId`、`buildingId`、`locationId`：

- 添加技能：`POST /api/admin/workers/{workerId}/skills`
  - `{"categoryId": categoryId, "proficiency": 80}`
- 添加服务区域：`POST /api/admin/workers/{workerId}/areas`
  - `{"locationId": campusId}` 或楼栋/末级地点 ID
- 设置在岗和容量：`PUT /api/admin/workers`
  - `{"workerId": workerId, "onDuty": true, "capacity": 3}`
- 设置基准楼栋：`PUT /api/admin/workers/{workerId}/base-location`
  - `{"baseLocationId": buildingId}`

服务层会校验管理员权限、档案存在、类别/位置有效性、重复关联及容量不能低于当前负载。不要直接写 `worker_skill`、`worker_area` 或 `worker_profile`。

## 4. 候选人员资格的关键条件

`WorkerDirectoryServiceImpl.findEligible(categoryId, locationId)` 是服务契约，不是本批 Controller 暴露的普通管理 REST 接口。

根据 `WorkerProfileMapper.xml`，候选资格至少要求：

- 用户账号启用并具有 WORKER 角色。
- `worker_profile.on_duty = true`。
- `capacity > 0` 且 `active_count < capacity`。
- 对应故障类别启用，维修人员已关联该技能。
- 报修目标必须是三级地点，且二级楼栋、一级校区均启用并符合层级关系。
- 维修人员服务区域必须覆盖目标地点、其楼栋或校区之一。
- 基准位置为空，或是有效启用校区下的二级楼栋。

候选目录应通过现有自动化测试或 M2 调用 `WorkerDirectoryService` 的集成链路验证，不要虚构一个未提供的 HTTP 候选查询接口。

## 5. SQL 文件说明

- `m1_b4_mysql_precheck.sql`：只读检查当前数据库身份、必要表、已有 `dhu_admin`、角色及测试标记数据。
- `m1_b4_mysql_verify.sql`：只读核对测试账号、角色、档案、技能、区域和字典数据。
- 两个脚本均不包含 INSERT、UPDATE、DELETE、DDL 或清理语句。

## 6. 建议验收记录

按以下顺序记录实际返回值和截图（ID 取自真实接口响应）：

1. 专用测试库身份核对。
2. `dhu_admin` 登录成功。
3. 创建 WORKER 账号成功，固定获得 WORKER 角色。
4. 未建档账号查询可见该账号。
5. 独立创建档案成功，初始负载为 0、不在岗。
6. 设置基准楼栋成功。
7. 添加技能及服务区域成功。
8. 设置容量及在岗状态成功。
9. 查询人员管理目录，确认账号、档案、技能、区域、容量和状态。
10. 通过候选服务/既有测试验证资格筛选。
11. 运行只读 SQL 复核结果；保存验收证据。

## 7. 已知历史验收证据

`m1-03-acceptance-report.md` 已记录：
- H2：198 项通过。
- 隔离 MySQL：19 项通过。
- WORKER 账号创建、档案创建、技能、区域、基准位置、容量及人员目录测试。
- 真实浏览器中的建档、技能/区域管理及删除失败恢复场景。

这些是历史验收记录，不代表本轮重新执行。此次补丁没有运行服务、测试或 SQL。
