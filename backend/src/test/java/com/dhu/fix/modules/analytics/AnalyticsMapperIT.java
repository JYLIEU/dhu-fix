package com.dhu.fix.modules.analytics;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.analytics.controller.AnalyticsController;
import com.dhu.fix.modules.analytics.vo.OverviewStatisticsVO;
import com.dhu.fix.modules.analytics.vo.TrendPointVO;
import com.dhu.fix.modules.inventory.contracts.InventoryQueryService;
import com.dhu.fix.modules.stub.M4ActiveProfilesResolver;
import com.dhu.fix.modules.stub.M4TestSupportConfig;
import com.dhu.fix.modules.stub.TestIdentityStub;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * EXP-M4-04（E16）：黄金种子数据集 9 大统计指标 + 故障分布精确核对、与 M3 净成本交叉验证及 Fail-Closed 越权拦截。
 */
@SpringBootTest(properties = "dhu-fix.m4.scheduling.enabled=false")
@ActiveProfiles(resolver = M4ActiveProfilesResolver.class)
@Import(M4TestSupportConfig.class)
class AnalyticsMapperIT {

    @DynamicPropertySource
    static void configureH2IdentitySchema(DynamicPropertyRegistry registry) {
        if ("test".equals(new M4ActiveProfilesResolver().resolve(AnalyticsMapperIT.class)[0])) {
            registry.add("spring.datasource.url", () ->
                    "jdbc:h2:mem:m4_analytics_mapper_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");
            registry.add("spring.sql.init.schema-locations", () ->
                    "classpath:schema-h2.sql,classpath:schema-m2-h2.sql,classpath:schema-m4-h2.sql,"
                            + "classpath:schema-files-h2.sql,classpath:schema-m1-auth-h2.sql");
        }
    }

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AnalyticsController analyticsController;
    @Autowired
    private InventoryQueryService inventoryQueryService;
    @Autowired
    private TestIdentityStub identityStub;

    private static final LocalDate START = LocalDate.of(2026, 12, 1);
    private static final LocalDate END = LocalDate.of(2026, 12, 7);

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM stock_record");
        jdbc.update("DELETE FROM material_request_detail");
        jdbc.update("DELETE FROM material_request");
        jdbc.update("DELETE FROM repair_record");
        jdbc.update("DELETE FROM repair_evaluation");
        jdbc.update("DELETE FROM repair_acceptance");
        jdbc.update("DELETE FROM dispatch_record");
        jdbc.update("DELETE FROM order_phase_sla");
        jdbc.update("DELETE FROM order_flow");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM material");
        jdbc.update("DELETE FROM material_category");
        jdbc.update("DELETE FROM fault_category");
        jdbc.update("DELETE FROM campus_location");
        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM sla_rule WHERE version > 1");
        jdbc.update("UPDATE sla_rule SET enabled = TRUE WHERE version = 1");

        identityStub.clear();
        identityStub.registerAdminCampuses(901L, List.of(1L)); // 仅管辖校区 A
        identityStub.registerAdminCampuses(902L, List.of());   // 空校区权限（Fail-Closed 测试）
        identityStub.setActor(1L, RoleCodes.SYS_ADMIN);

        seedGoldenDataset();
    }

    @Test
    void shouldMatchManualGoldenCalculationsAndM3NetCostExactly() {
        OverviewStatisticsVO vo = analyticsController.overview(START, END, null, null).data();

        assertThat(vo.totalOrders()).isEqualTo(8L);
        assertThat(vo.completedOrders()).isEqualTo(4L);
        assertThat(vo.validOrders()).isEqualTo(6L);
        assertThat(vo.pendingOrders()).isEqualTo(1L);
        assertThat(vo.processingOrders()).isEqualTo(1L);
        assertThat(vo.toAcceptOrders()).isZero();
        assertThat(vo.reworkOrders()).isZero();
        assertThat(vo.cancelledOrders()).isEqualTo(1L);
        assertThat(vo.rejectedOrders()).isEqualTo(1L);
        assertThat(vo.statusDistribution()).extracting(s -> s.status() + ":" + s.orderCount())
                .containsExactlyInAnyOrder("COMPLETED:4", "PROCESSING:1", "TO_ASSIGN:1", "CANCELLED:1", "REJECTED:1");
        assertThat(vo.completionRate()).isEqualByComparingTo("66.67");
        assertThat(vo.autoDispatchSuccessRate()).isEqualByComparingTo("83.33");
        assertThat(vo.avgAcceptMinutes()).isEqualTo(34.17);
        assertThat(vo.avgRepairMinutes()).isEqualTo(152.00);
        assertThat(vo.slaComplianceRate()).isEqualByComparingTo("81.82");
        assertThat(vo.reworkRate()).isEqualByComparingTo("25.00");
        assertThat(vo.avgSatisfactionStar()).isEqualTo(4.00);
        assertThat(vo.evaluationCount()).isEqualTo(3L);
        assertThat(vo.totalMaterialCost()).isEqualByComparingTo("175.00");

        // 与 M3 InventoryQueryService.cost 逐单求和交叉核对一致
        Actor sysAdmin = new Actor(1L, Set.of(RoleCodes.SYS_ADMIN), false);
        BigDecimal sumFromM3 = BigDecimal.ZERO;
        for (long oid = 1; oid <= 8; oid++) {
            sumFromM3 = sumFromM3.add(inventoryQueryService.cost(oid, sysAdmin));
        }
        assertThat(vo.totalMaterialCost()).isEqualByComparingTo(sumFromM3);

        // 故障类型分布：Cat-1=4 (50%), Cat-2=3 (37.50%), Cat-3=1 (12.50%)
        assertThat(vo.faultCategoryDistribution()).hasSize(3);
        assertThat(vo.faultCategoryDistribution().get(0).orderCount()).isEqualTo(4L);
        assertThat(vo.faultCategoryDistribution().get(0).ratioPercent()).isEqualByComparingTo("50.00");
        assertThat(vo.faultCategoryDistribution().get(1).orderCount()).isEqualTo(3L);
        assertThat(vo.faultCategoryDistribution().get(1).ratioPercent()).isEqualByComparingTo("37.50");
        assertThat(vo.faultCategoryDistribution().get(2).orderCount()).isEqualTo(1L);
        assertThat(vo.faultCategoryDistribution().get(2).ratioPercent()).isEqualByComparingTo("12.50");

        // 按故障类别筛选：Cat-1 水电（O1, O2, O5, O8 -> 总量4、有效3、完成3、完成率100%、成本175.00）
        OverviewStatisticsVO cat1 = analyticsController.overview(START, END, null, 1L).data();
        assertThat(cat1.totalOrders()).isEqualTo(4L);
        assertThat(cat1.validOrders()).isEqualTo(3L);
        assertThat(cat1.completedOrders()).isEqualTo(3L);
        assertThat(cat1.cancelledOrders()).isEqualTo(1L);
        assertThat(cat1.completionRate()).isEqualByComparingTo("100.00");
        assertThat(cat1.totalMaterialCost()).isEqualByComparingTo("175.00");
    }

    @Test
    void shouldFilterCampusASubsetZeroDenominatorCampusCAndEnforceFailClosed() {
        // 1. 仅管辖校区 A 的 LOGISTICS_ADMIN
        identityStub.setActor(901L, RoleCodes.LOGISTICS_ADMIN);
        OverviewStatisticsVO campusA = analyticsController.overview(START, END, null, null).data();
        assertThat(campusA.totalOrders()).isEqualTo(6L);
        assertThat(campusA.completionRate()).isEqualByComparingTo("75.00");
        assertThat(campusA.reworkRate()).isEqualByComparingTo("33.33");
        assertThat(campusA.avgSatisfactionStar()).isEqualTo(4.50);
        assertThat(campusA.evaluationCount()).isEqualTo(2L);
        assertThat(campusA.totalMaterialCost()).isEqualByComparingTo("175.00");

        // 越界请求校区 B -> 403（看板与 CSV 导出保持同一 Fail-Closed 权限）
        assertThatThrownBy(() -> analyticsController.overview(START, END, 2L, null))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);
        assertThatThrownBy(() -> analyticsController.exportCsv(START, END, 2L, null))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);

        // 2. 空校区权限管理员 -> Fail-Closed 返回 0/null，绝不泄漏全校 8 单
        identityStub.setActor(902L, RoleCodes.LOGISTICS_ADMIN);
        OverviewStatisticsVO emptyScope = analyticsController.overview(START, END, null, null).data();
        assertThat(emptyScope.totalOrders()).isZero();
        assertThat(emptyScope.completionRate()).isNull();
        assertThat(emptyScope.totalMaterialCost()).isEqualByComparingTo("0.00");
        String emptyCsv = new String(analyticsController.exportCsv(START, END, null, null).getBody(), StandardCharsets.UTF_8);
        assertThat(emptyCsv).contains("\"报修总量\",\"0\"").doesNotContain("175.00");

        // 3. 校区 C（0 单）零分母边界
        identityStub.setActor(1L, RoleCodes.SYS_ADMIN);
        OverviewStatisticsVO campusC = analyticsController.overview(START, END, 3L, null).data();
        assertThat(campusC.totalOrders()).isZero();
        assertThat(campusC.completionRate()).isNull();
        assertThat(campusC.slaComplianceRate()).isNull();
        assertThat(campusC.faultCategoryDistribution()).isEmpty();
        assertThat(campusC.statusDistribution()).isEmpty();
    }

    @Test
    void shouldSupportTrendsWorkerEfficiencyMaterialCostsAndSafeCsvExport() {
        List<TrendPointVO> dayTrends = analyticsController.trends(START, END, null, null, "DAY").data();
        assertThat(dayTrends).isNotEmpty();
        assertThat(analyticsController.trends(START, END, null, null, "WEEK").data()).isNotEmpty();
        assertThat(analyticsController.trends(START, END, null, null, "MONTH").data()).isNotEmpty();
        // 验证趋势分母与总览一致：2026-12-04 含 1 单 PROCESSING(O4) + 1 单 CANCELLED(O5) -> validCount=1, completed=0, rate=0.00
        // 2026-12-05 仅 1 单 REJECTED(O6) -> validCount=0, completionRate=null（零分母不返回 0.00）
        var dec04 = dayTrends.stream().filter(t -> "2026-12-04".equals(t.timeBucket())).findFirst().orElseThrow();
        assertThat(dec04.totalCount()).isEqualTo(2L);
        assertThat(dec04.validCount()).isEqualTo(1L);
        assertThat(dec04.completionRate()).isEqualByComparingTo("0.00");
        var dec05 = dayTrends.stream().filter(t -> "2026-12-05".equals(t.timeBucket())).findFirst().orElseThrow();
        assertThat(dec05.totalCount()).isEqualTo(1L);
        assertThat(dec05.validCount()).isZero();
        assertThat(dec05.completionRate()).isNull();

        var workers = analyticsController.workers(START, END, null, null).data();
        assertThat(workers).hasSize(2);
        var worker101 = workers.stream().filter(w -> w.workerId() == 101L).findFirst().orElseThrow();
        var worker102 = workers.stream().filter(w -> w.workerId() == 102L).findFirst().orElseThrow();
        assertThat(worker101.reworkRate()).isEqualByComparingTo("33.33");
        assertThat(worker102.reworkRate()).isEqualByComparingTo("0.00");

        var materials = analyticsController.materials(START, END, null, null).data();
        assertThat(materials).hasSize(2);
        assertThat(materials.get(0).netCost()).isEqualByComparingTo("100.00");
        assertThat(materials.get(1).netCost()).isEqualByComparingTo("75.00");

        // 含中文、逗号、双引号、换行及公式前缀的 CSV 转义与空值验证
        jdbc.update("UPDATE material SET name = ? WHERE id = 2", "=水,管\"A\"\n二行");
        byte[] csvBytes = analyticsController.exportCsv(START, END, null, null).getBody();
        assertThat(csvBytes).isNotNull();
        String csv = new String(csvBytes, StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFF");
        assertThat(csv).contains("报修总量").contains("\"服务时限达标率(%)\"").doesNotContain("SLA达标率")
                .contains("\"待处理工单数\",\"1\"").contains("175.00")
                .contains("\"'=水,管\"\"A\"\"\n二行\"");
    }

    @Test
    void shouldAttributeReworkRateToRoundWorkerWhenReassignedAcrossWorkers() {
        // 第1轮由 worker 102 维修且验收不通过，第2轮改派给 worker 101 维修并通过，返修责任应归属 102 而非最终 101
        jdbc.update("UPDATE repair_record SET worker_id = 102 WHERE id = 2");
        var workers = analyticsController.workers(START, END, null, null).data();
        var worker101 = workers.stream().filter(w -> w.workerId() == 101L).findFirst().orElseThrow();
        var worker102 = workers.stream().filter(w -> w.workerId() == 102L).findFirst().orElseThrow();
        assertThat(worker101.reworkRate()).isEqualByComparingTo("0.00");
        assertThat(worker102.reworkRate()).isEqualByComparingTo("50.00");
    }

    @Test
    void shouldDecoupleActualDurationsFromMissingSlaSnapshotsAndKeepHistoricalSlaImmutable() {
        jdbc.update("DELETE FROM order_phase_sla");
        OverviewStatisticsVO withoutSnapshots = analyticsController.overview(START, END, null, null).data();
        assertThat(withoutSnapshots.avgAcceptMinutes()).isEqualTo(34.17);
        assertThat(withoutSnapshots.avgRepairMinutes()).isEqualTo(152.00);
        assertThat(withoutSnapshots.slaComplianceRate()).isNull();
        assertThat(withoutSnapshots.slaEvaluatedPhaseCount()).isZero();
        assertThat(withoutSnapshots.slaFinishedPhaseCount()).isEqualTo(11L);
    }

    @Test
    void countsClosedTimeoutAndInterruptedPhasesWithoutAddingDurationSamples() {
        insertPhaseSla(4, 2, "ACCEPT", "2026-12-04T04:00:00Z", 90, 60);
        insertPhaseSla(2, 3, "REPAIR", "2026-12-02T09:00:00Z", 90, 60);

        OverviewStatisticsVO overview = analyticsController.overview(START, END, null, null).data();
        assertThat(overview.avgAcceptMinutes()).isEqualTo(34.17);
        assertThat(overview.avgRepairMinutes()).isEqualTo(152.00);
        assertThat(overview.slaFinishedPhaseCount()).isEqualTo(13L);
        assertThat(overview.slaEvaluatedPhaseCount()).isEqualTo(13L);
        assertThat(overview.slaComplianceRate()).isEqualByComparingTo("69.23");
    }

    @Test
    void shouldKeepHistoricalCampusSnapshotWhenLocationTreeChangesAndIsolateNullCampus() {
        // 地点树变更：将教学楼 11 从校区 1 改挂到校区 2
        jdbc.update("UPDATE campus_location SET parent_id = 2 WHERE id = 11");
        OverviewStatisticsVO campusA = analyticsController.overview(START, END, 1L, null).data();
        assertThat(campusA.totalOrders()).isEqualTo(6L);

        // 历史未回填（campus_id IS NULL）的工单：全局可见（9单），但不隐式归属局部校区（校区1仍为6单）
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, priority, status, version, repair_round, sla_rule_version, created_at) "
                + "VALUES (9, 'O9-NULL', 2001, NULL, 1, 101, NULL, 'O9', 'NORMAL', 'TO_ASSIGN', 1, 1, 1, ?)", ts("2026-12-06T03:00:00Z"));
        assertThat(analyticsController.overview(START, END, null, null).data().totalOrders()).isEqualTo(9L);
        assertThat(analyticsController.overview(START, END, 1L, null).data().totalOrders()).isEqualTo(6L);
    }

    private void seedGoldenDataset() {
        // 3 级层级测试：楼栋11 -> 校区1；房间101 -> 楼栋11 -> 校区1；校区2；校区3
        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES (1, NULL, 1, '校区A')");
        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES (11, 1, 2, '教学楼1')");
        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES (101, 11, 3, '101室')");
        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES (2, NULL, 1, '校区B')");
        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES (3, NULL, 1, '校区C')");

        jdbc.update("INSERT INTO fault_category (id, name) VALUES (1, '水电'), (2, '空调'), (3, '网络')");
        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty) VALUES (101, 3001, TRUE), (102, 3002, TRUE)");

        jdbc.update("INSERT INTO material_category (id, name, status) VALUES (1, '五金', 1)");
        // 包含危险 '=' 前缀的物料名以验证 CSV 公式注入防护
        jdbc.update("INSERT INTO material (id, sku, category_id, name, unit, unit_price, stock_quantity, safe_stock, status) "
                + "VALUES (1, 'SKU-1', 1, '阀门', '个', 50.00, 100.00, 5.00, 1)");
        jdbc.update("INSERT INTO material (id, sku, category_id, name, unit, unit_price, stock_quantity, safe_stock, status) "
                + "VALUES (2, 'SKU-2', 1, '=公式测试', '米', 25.00, 100.00, 5.00, 1)");

        // O1 ~ O8
        insertOrder(1, "O1", 101, 1, 101, 1L, "HIGH", "COMPLETED", 1, "2026-12-01T02:00:00Z");
        insertOrder(2, "O2", 101, 1, 1, 1L, "HIGH", "COMPLETED", 2, "2026-12-02T02:00:00Z");
        insertOrder(3, "O3", 102, 2, 1, 1L, "NORMAL", "COMPLETED", 1, "2026-12-03T02:00:00Z");
        insertOrder(4, "O4", 102, 2, 1, 1L, "HIGH", "PROCESSING", 1, "2026-12-04T02:00:00Z");
        insertOrder(5, "O5", null, 1, 1, 1L, "NORMAL", "CANCELLED", 1, "2026-12-04T03:00:00Z");
        insertOrder(6, "O6", null, 3, 1, 1L, "NORMAL", "REJECTED", 1, "2026-12-05T02:00:00Z");
        insertOrder(7, "O7", null, 2, 2, 2L, "NORMAL", "TO_ASSIGN", 1, "2026-12-06T02:00:00Z");
        insertOrder(8, "O8", 101, 1, 2, 2L, "URGENT", "COMPLETED", 1, "2026-12-07T02:00:00Z");

        // dispatch_record (R1 重试去重计1次成功，R2,R3,R4,R6 成功，R5 失败，O3 为 MANUAL)
        insertDispatch(1, "R1", 101L, "AUTO", "NO_CANDIDATE");
        insertDispatch(1, "R1", 101L, "AUTO", "ASSIGNED");
        insertDispatch(2, "R2", 101L, "AUTO", "ASSIGNED");
        insertDispatch(2, "R3", 101L, "AUTO", "ASSIGNED");
        insertDispatch(3, "R3M", 102L, "MANUAL", "ASSIGNED");
        insertDispatch(4, "R4", 102L, "AUTO", "ASSIGNED");
        insertDispatch(7, "R5", null, "AUTO", "NO_CANDIDATE");
        insertDispatch(8, "R6", 101L, "AUTO", "ASSIGNED");

        // 接单耗时流转 (O1:10m, O2-r1:20m, O2-r2:40m, O3:30m, O4:90m[超时], O8:15m[压线])
        insertAcceptFlowPair(1, 1, 1, "2026-12-01T02:00:00Z", 10);
        insertAcceptFlowPair(2, 1, 10, "2026-12-02T02:00:00Z", 20);
        insertAcceptFlowPair(2, 2, 20, "2026-12-02T05:00:00Z", 40);
        insertAcceptFlowPair(3, 1, 30, "2026-12-03T02:00:00Z", 30);
        insertAcceptFlowPair(4, 1, 40, "2026-12-04T02:00:00Z", 90);
        insertAcceptFlowPair(8, 1, 50, "2026-12-07T02:00:00Z", 15);

        // 维修耗时记录 (O1:120m, O2-r1:60m, O2-r2:180m, O3:100m, O4:未完成, O8:300m[超时])
        insertRepairRecord(1, 1, 1, 101, "2026-12-01T02:10:00Z", 120);
        insertRepairRecord(2, 2, 1, 101, "2026-12-02T02:20:00Z", 60);
        insertRepairRecord(3, 2, 2, 101, "2026-12-02T05:40:00Z", 180);
        insertRepairRecord(4, 3, 1, 102, "2026-12-03T02:30:00Z", 100);
        jdbc.update("INSERT INTO repair_record (id, order_id, repair_round, worker_id, progress, started_at, finished_at) "
                + "VALUES (5, 4, 1, 102, 'PROCESSING', ?, NULL)", ts("2026-12-04T03:30:00Z"));
        insertRepairRecord(6, 8, 1, 101, "2026-12-07T02:15:00Z", 300);

        // 物料领用：O1 净100.00，O2 净75.00
        jdbc.update("INSERT INTO material_request (id, repair_record_id, requester_id, status) VALUES (1, 1, 3001, 'ISSUED')");
        jdbc.update("INSERT INTO material_request_detail (request_id, material_id, quantity, returned_qty, consumed_qty, issue_unit_price) "
                + "VALUES (1, 1, 2.00, 0.00, 2.00, 50.00)");
        jdbc.update("INSERT INTO material_request (id, repair_record_id, requester_id, status) VALUES (2, 2, 3001, 'ISSUED')");
        jdbc.update("INSERT INTO material_request_detail (request_id, material_id, quantity, returned_qty, consumed_qty, issue_unit_price) "
                + "VALUES (2, 2, 4.00, 1.00, 3.00, 25.00)");

        // 验收：O1, O2(r1=0, r2=1), O3, O8
        insertAcceptance(1, 1, true);
        insertAcceptance(2, 1, false);
        insertAcceptance(2, 2, true);
        insertAcceptance(3, 1, true);
        insertAcceptance(8, 1, true);

        // 评价：O1=5, O2=4, O8=3（O3未评）
        insertEvaluation(1, 101, 5);
        insertEvaluation(2, 101, 4);
        insertEvaluation(8, 101, 3);

        // 阶段 SLA 快照（11 个已完成阶段：6 ACCEPT + 5 REPAIR；O4 接单 90m>60m、O8 维修 300m>120m 超时，9/11=81.82%）
        insertPhaseSla(1, 1, "ACCEPT", "2026-12-01T02:00:00Z", 10, 60);
        insertPhaseSla(1, 1, "REPAIR", "2026-12-01T02:10:00Z", 120, 480);
        insertPhaseSla(2, 1, "ACCEPT", "2026-12-02T02:00:00Z", 20, 60);
        insertPhaseSla(2, 1, "REPAIR", "2026-12-02T02:20:00Z", 60, 480);
        insertPhaseSla(2, 2, "ACCEPT", "2026-12-02T05:00:00Z", 40, 60);
        insertPhaseSla(2, 2, "REPAIR", "2026-12-02T05:40:00Z", 180, 480);
        insertPhaseSla(3, 1, "ACCEPT", "2026-12-03T02:00:00Z", 30, 240);
        insertPhaseSla(3, 1, "REPAIR", "2026-12-03T02:30:00Z", 100, 2880);
        insertPhaseSla(4, 1, "ACCEPT", "2026-12-04T02:00:00Z", 90, 60);
        insertPhaseSla(8, 1, "ACCEPT", "2026-12-07T02:00:00Z", 15, 15);
        insertPhaseSla(8, 1, "REPAIR", "2026-12-07T02:15:00Z", 300, 120);
    }

    private void insertOrder(long id, String no, Integer workerId, long catId, long locId, Long campusId, String prio, String status, int round, String createdIso) {
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, priority, status, version, repair_round, sla_rule_version, created_at) "
                + "VALUES (?, ?, 2001, ?, ?, ?, ?, ?, ?, ?, 1, ?, 1, ?)",
                id, no, workerId, catId, locId, campusId, no, prio, status, round, ts(createdIso));
    }

    private void insertDispatch(long orderId, String reqId, Long workerId, String mode, String outcome) {
        jdbc.update("INSERT INTO dispatch_record (order_id, request_id, worker_id, dispatch_mode, outcome) VALUES (?, ?, ?, ?, ?)",
                orderId, reqId, workerId, mode, outcome);
    }

    private void insertAcceptFlowPair(long orderId, int round, long verBase, String assignIso, long acceptMinutes) {
        java.time.Instant assignAt = java.time.Instant.parse(assignIso);
        java.time.Instant acceptAt = assignAt.plusSeconds(acceptMinutes * 60);
        jdbc.update("INSERT INTO order_flow (order_id, version, repair_round, action, occurred_at) VALUES (?, ?, ?, 'ASSIGN', ?)",
                orderId, verBase, round, java.sql.Timestamp.from(assignAt));
        jdbc.update("INSERT INTO order_flow (order_id, version, repair_round, action, occurred_at) VALUES (?, ?, ?, 'ACCEPT', ?)",
                orderId, verBase + 1, round, java.sql.Timestamp.from(acceptAt));
    }

    private void insertRepairRecord(long id, long orderId, int round, long workerId, String startIso, long repairMinutes) {
        java.time.Instant startAt = java.time.Instant.parse(startIso);
        java.time.Instant finishAt = startAt.plusSeconds(repairMinutes * 60);
        jdbc.update("INSERT INTO repair_record (id, order_id, repair_round, worker_id, progress, started_at, finished_at) "
                + "VALUES (?, ?, ?, ?, 'PROCESSING', ?, ?)",
                id, orderId, round, workerId, java.sql.Timestamp.from(startAt), java.sql.Timestamp.from(finishAt));
    }

    private void insertAcceptance(long orderId, int round, boolean passed) {
        jdbc.update("INSERT INTO repair_acceptance (order_id, repair_round, reporter_id, passed, reason, created_at, updated_at) "
                + "VALUES (?, ?, 2001, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                orderId, round, passed, passed ? "ok" : "返修");
    }

    private void insertEvaluation(long orderId, long workerId, int star) {
        jdbc.update("INSERT INTO repair_evaluation (order_id, reporter_id, worker_id, speed_score, attitude_score, quality_score, content, created_at, updated_at) "
                + "VALUES (?, 2001, ?, ?, ?, ?, '评价', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                orderId, workerId, star, star, star);
    }

    private java.sql.Timestamp ts(String iso) {
        return java.sql.Timestamp.from(java.time.Instant.parse(iso));
    }

    private void insertPhaseSla(long orderId, int round, String phase, String startIso, long actualMinutes, long limitMinutes) {
        java.time.Instant startAt = java.time.Instant.parse(startIso);
        java.time.Instant endAt = startAt.plusSeconds(actualMinutes * 60);
        java.time.Instant deadline = startAt.plusSeconds(limitMinutes * 60);
        jdbc.update("INSERT INTO order_phase_sla (order_id, repair_round, phase, phase_started_at, phase_ended_at, deadline, rule_version, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 1, ?)",
                orderId, round, phase, java.sql.Timestamp.from(startAt), java.sql.Timestamp.from(endAt),
                java.sql.Timestamp.from(deadline), java.sql.Timestamp.from(startAt));
    }
}
