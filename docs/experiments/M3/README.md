# M3 库存事务与并发实验

> 责任：M3（维修执行与物料库存）
> 状态：自动化实验已在本机通过；MySQL 8.0 环境复跑待 G3 联调。
> 对应任务：M3-04 出库事务、M3-05 退库与成本、M3-06 并发库存/幂等/回滚。

## 1. 实验目标

验证以下不变量：

1. 多物料出库时，任一明细库存不足则整个事务回滚：库存、流水、领用单状态、明细消耗均保持原值。
2. 同一出库命令重复提交不会重复扣减；同一退库幂等键不会重复增加库存。
3. 并发争抢同一物料库存时，成功出库数量不超过初始库存，库存余额不为负，不产生重复流水。
4. 退库不超过领用未退数量，净成本 = Σ(领用数量 − 退库数量) × 出库时点单价。
5. 存在未结算领用时不能提交维修完成。

## 2. 环境与数据

| 项目 | 值 |
|---|---|
| JDK | 21.0.10 |
| Spring Boot | 3.3.4 |
| MyBatis-Plus | 3.5.7 |
| 测试数据库 | H2 2.2.224（MODE=MySQL，内存库，每次测试重建） |
| 目标数据库 | MySQL 8.0.16+（`sql/migrations/03_inventory.sql`、`03b_maintenance.sql`） |
| 事务 | Spring `@Transactional(rollbackFor = Exception.class)` |

并发实验输入：

- 物料 A：初始库存 5.00，单价 5.00。
- 10 张已审批领用单，每单 1 件 A，明细分别关联不同 `request_id`。
- 10 个线程同时调用 `MaterialRequestService.confirmOutbound`。

回滚实验输入：

- 物料 A 库存 10.00、物料 B 库存 1.00。
- 一张已审批领用单包含 A×2、B×2。
- 明细按 `material_id` 升序处理，A 扣减成功后 B 因库存不足失败。

## 3. 复现命令

```bash
cd backend
# 全部单元与集成测试
mvn clean test

# 只运行并发实验
mvn -Dtest=ConcurrentStockTest test

# 只运行事务回滚与退库成本实验
mvn -Dtest=InventoryTransactionTest test
```

测试代码位置：

- `backend/src/test/java/com/dhu/fix/modules/inventory/ConcurrentStockTest.java`
- `backend/src/test/java/com/dhu/fix/modules/inventory/InventoryTransactionTest.java`
- `backend/src/test/java/com/dhu/fix/modules/inventory/service/impl/MaterialRequestServiceImplTest.java`
- `backend/src/test/java/com/dhu/fix/modules/inventory/service/impl/InventoryServiceImplTest.java`
- `backend/src/test/resources/schema-h2.sql`

## 4. 原始结果（2026-12-01 本机执行）

`mvn test` 结果：16 个测试全部通过。

| 实验 | 观测结果 |
|---|---|
| 并发出库 10 单争抢库存 5 | 成功 5 单、失败 5 单（409）；最终库存 0.00；OUTBOUND 流水 5 条；领用单 ISSUED 5 张、APPROVED 5 张 |
| 第二项物料不足 | 抛出 409；物料 A 仍为 10.00、B 仍为 1.00；领用单仍为 APPROVED；`stock_record` 0 条；第一项明细 `consumed_qty` 仍为 0 |
| 正常出库 + 退库 A×1 | 出库后 A=8.00、B=3.00，成本 30.00；退库后 A=9.00，成本 25.00；退库流水单价沿用出库时点 5.00 |
| 重复出库 | 已 ISSUED 的领用单再次调用直接返回当前结果，不重复扣减、不新增流水 |
| 退库超量 | 可退 2 时申请退 3，返回 409，库存不变 |
| 未结算领用提交完成 | `MaintenanceServiceImpl.complete` 返回 409，不调用 M2 状态服务、不写完成时间 |
| 入库幂等 | 相同 `operationKey` 相同物料/数量返回原流水；不同命令复用同一键返回 409 |

数据库快照核对 SQL：

```sql
SELECT id, stock_quantity FROM material ORDER BY id;
SELECT movement_type, COUNT(*) FROM stock_record GROUP BY movement_type;
SELECT status, COUNT(*) FROM material_request GROUP BY status;
SELECT id, quantity, returned_qty, consumed_qty, issue_unit_price
FROM material_request_detail ORDER BY id;
```

## 5. 结论与限制

- 库存扣减使用 `UPDATE material ... WHERE stock_quantity >= ?` 条件更新并校验影响行数，配合 `SELECT ... FOR UPDATE` 按 material_id 升序锁定，满足“无负库存、无重复流水、无部分提交”。
- 出库幂等由领用单状态条件更新和流水唯一键共同保证；退库使用独立 `operationKey`。
- 成本读取 `material_request_detail.issue_unit_price` 历史快照，不使用 `material.unit_price` 反算。
- 本实验在 H2 完成，H2 中 `request_detail_key` 为普通可空列，不等于生产 MySQL 的生成列；MySQL 的 NULL 去重语义需在 G3 用真实库复跑确认。
- 并发测试验证的是服务与数据库约束的组合效果；HTTP 层限流、M2 工单锁不在本实验范围内。
