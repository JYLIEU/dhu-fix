package com.dhu.fix.modules.sla;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.TransitionCommand;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.analytics.vo.OverviewStatisticsVO;
import com.dhu.fix.modules.analytics.vo.TrendPointVO;
import com.dhu.fix.modules.dispatch.contracts.DispatchService;
import com.dhu.fix.modules.inventory.contracts.InventoryQueryService;
import com.dhu.fix.modules.maintenance.dto.AcceptOrderDTO;
import com.dhu.fix.modules.maintenance.service.MaintenanceService;
import com.dhu.fix.modules.sla.service.impl.SlaEventServiceImpl;
import com.dhu.fix.modules.sla.spi.DispatchResult;
import com.dhu.fix.modules.sla.spi.SlaDispatchGateway;
import com.dhu.fix.modules.stub.InMemoryWorkOrderStub;
import com.dhu.fix.modules.stub.TestIdentityStub;
import com.dhu.fix.modules.workorder.contracts.WorkOrderService;
import com.dhu.fix.modules.dispatch.spi.M2SlaDispatchAdapter;
import com.dhu.fix.modules.workorder.spi.M2SlaOrderQueryAdapter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 无 Stub 真实联调集成测试：
 * 覆盖 E10 周期提醒、E11 真实 M2 超时重派上限/幂等/接单并发、R3 历史 SLA 快照不可变、E16 M3 成本核账与 E15 跨模块审计。
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:m4_real_sla_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:schema-h2.sql,classpath:schema-m2-h2.sql,classpath:schema-m4-h2.sql,classpath:schema-m1-auth-h2.sql",
        "dhu-fix.dev-actor.enabled=false",
        "dhu-fix.files.enabled=false",
        "dhu-fix.m4.scheduling.enabled=false",
        "dhu-fix.dispatch.redis-lock.enabled=false"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class M4RealSlaAndAnalyticsIT {

    private static final String PASSWORD = "test-only-valid-password";
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    @Autowired
    private ConfigurableApplicationContext context;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private Clock clock;
    @Autowired
    private SlaEventServiceImpl slaEventService;
    @Autowired
    private SlaDispatchGateway slaDispatchGateway;
    @Autowired
    private WorkOrderService workOrderService;
    @Autowired
    private DispatchService dispatchService;
    @Autowired
    private MaintenanceService maintenanceService;
    @Autowired
    private InventoryQueryService inventoryQueryService;

    @BeforeEach
    void setUp() {
        assertThat(context.getBeansOfType(InMemoryWorkOrderStub.class)).isEmpty();
        assertThat(context.getBeansOfType(TestIdentityStub.class)).isEmpty();
        assertThat(context.getBean(M2SlaOrderQueryAdapter.class)).isNotNull();
        assertThat(context.getBean(M2SlaDispatchAdapter.class)).isNotNull();

        jdbc.update("DELETE FROM order_phase_sla");
        jdbc.update("DELETE FROM dispatch_command");
        jdbc.update("DELETE FROM dispatch_record");
        jdbc.update("DELETE FROM order_flow");
        jdbc.update("DELETE FROM order_attachment");
        jdbc.update("DELETE FROM repair_acceptance");
        jdbc.update("DELETE FROM repair_evaluation");
        jdbc.update("DELETE FROM notification");
        jdbc.update("DELETE FROM sla_event");
        jdbc.update("DELETE FROM operation_log");
        jdbc.update("DELETE FROM stock_record");
        jdbc.update("DELETE FROM material_request_detail");
        jdbc.update("DELETE FROM material_request");
        jdbc.update("DELETE FROM repair_record");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM material");
        jdbc.update("DELETE FROM material_category");
        jdbc.update("DELETE FROM dispatch_config");
        jdbc.update("DELETE FROM worker_area");
        jdbc.update("DELETE FROM worker_skill");
        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM campus_location");
        jdbc.update("DELETE FROM fault_category");
        jdbc.update("DELETE FROM sys_user_campus");
        jdbc.update("DELETE FROM sys_user_role");
        jdbc.update("DELETE FROM sys_user");
        jdbc.update("DELETE FROM sys_role");
        jdbc.update("DELETE FROM sla_rule WHERE version > 1");
        jdbc.update("UPDATE sla_rule SET enabled = TRUE WHERE version = 1");

        jdbc.update("INSERT INTO sys_role (id, role_code, role_name) VALUES "
                + "(1, ?, '报修用户'), (2, ?, '维修人员'), (3, ?, '后勤管理员'), (4, ?, '系统管理员')",
                RoleCodes.REPORTER, RoleCodes.WORKER, RoleCodes.LOGISTICS_ADMIN, RoleCodes.SYS_ADMIN);

        insertUser(101L, "reporter-a", 1L);
        insertUser(201L, "worker-1", 2L);
        insertUser(202L, "worker-2", 2L);
        insertUser(203L, "worker-3", 2L);
        insertUser(301L, "sys-admin", 4L);
        insertUser(302L, "logistics-c3", 3L);
        insertUser(303L, "logistics-c4", 3L);
        insertUser(304L, "logistics-none", 3L);

        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, category_id, location_id, capacity, active_count, proficiency) "
                + "VALUES (1001, 201, TRUE, 1, 1, 5, 0, 90), "
                + "(1002, 202, TRUE, 1, 1, 5, 0, 85), "
                + "(1003, 203, TRUE, 1, 1, 5, 0, 80)");
        // M1 权威目录按技能与服务区域联合筛选，locationId=1 为三级地点
        jdbc.update("INSERT INTO worker_skill (worker_id, category_id, proficiency) "
                + "VALUES (1001, 1, 90), (1002, 1, 85), (1003, 1, 80)");
        jdbc.update("INSERT INTO worker_area (worker_id, location_id) "
                + "VALUES (1001, 1), (1002, 1), (1003, 1)");
        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES "
                + "(3, NULL, 1, '松江校区'), (2, 3, 2, '第一教学楼'), (1, 2, 3, '101 教室'), "
                + "(4, NULL, 1, '延安路校区'), (12, 4, 2, '中心大楼'), (11, 12, 3, '201 室')");
        jdbc.update("INSERT INTO sys_user_campus (user_id, campus_id, created_by, created_at) VALUES "
                + "(302, 3, 301, CURRENT_TIMESTAMP), (303, 4, 301, CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO fault_category (id, name) VALUES (1, '水电')");
        jdbc.update("INSERT INTO dispatch_config (strategy) VALUES ('ROUND_ROBIN')");
        jdbc.update("INSERT INTO material_category (id, name, status) VALUES (1, '五金', 1)");
        jdbc.update("INSERT INTO material (id, sku, category_id, name, unit, unit_price, stock_quantity, safe_stock, status) "
                + "VALUES (1, 'MAT-1', 1, '管件', '个', 20.00, 100.00, 5.00, 1)");
    }

    @Test
    void e10RealM2PeriodicReminderShouldBeIdempotentAcrossThreeScansAndHandleReentry() {
        Instant now = clock.instant();
        // 插入处于 TO_ACCEPT、deadline 为空且阶段已持续 25 小时的真实 M2 工单
        long orderId = insertOrder("WX-REAL-E10", 101L, 1001L, "TO_ACCEPT", 4L, 1,
                now.minus(Duration.ofHours(25)), null, 0);

        // 连续扫描 3 次，必须仅生成 1 条 sla_event (NOTIFIED) 与 1 条报修人通知
        for (int i = 0; i < 3; i++) {
            slaEventService.scanToAcceptReminders(now);
            slaEventService.processDueEvents(now);
        }

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM sla_event WHERE order_id = ? AND event_type = 'TO_ACCEPT_REMIND'",
                Long.class, orderId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM sla_event WHERE order_id = ? AND event_type = 'TO_ACCEPT_REMIND'",
                String.class, orderId)).isEqualTo("NOTIFIED");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = ? AND receiver_id = 101",
                Long.class, orderId)).isEqualTo(1L);

        // 模拟同轮次 version 变化再次进入 TO_ACCEPT，生成新事件键而不发生碰撞
        jdbc.update("UPDATE repair_order SET version = 6 WHERE id = ?", orderId);
        slaEventService.scanToAcceptReminders(now);
        slaEventService.processDueEvents(now);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM sla_event WHERE order_id = ? AND event_type = 'TO_ACCEPT_REMIND'",
                Long.class, orderId)).isEqualTo(2L);
    }

    @Test
    void e11RealM2TimeoutReassignCapReplayMismatchAndAcceptConcurrency() throws Exception {
        Instant now = clock.instant();
        Instant pastDeadline = now.minusSeconds(120);

        // 1. 真实连续 2 次接单超时重派（consecutive 0->1->2）+ 第 3 次触及 M2 MAX_RETRY_EXCEEDED -> M4 标 ESCALATED 并告警校区管理员
        jdbc.update("UPDATE worker_profile SET active_count = 1 WHERE id = 1001");
        long capOrderId = insertOrder("WX-REAL-E11-CAP", 101L, 1001L, "ASSIGNED", 2L, 1,
                now.minusSeconds(1200), pastDeadline, 0);

        slaEventService.scanAcceptTimeouts(now);
        slaEventService.processDueEvents(now);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM sla_event WHERE order_id = ? ORDER BY id DESC LIMIT 1",
                String.class, capOrderId)).isEqualTo("REASSIGNED");
        assertThat(jdbc.queryForObject(
                "SELECT consecutive_timeout_reassigns FROM repair_order WHERE id = ?",
                Integer.class, capOrderId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT active_count FROM worker_profile WHERE id = 1001",
                Integer.class)).isZero();

        // 模拟第 2 轮接单再次超时 -> consecutive 升至 2
        jdbc.update("UPDATE repair_order SET deadline = ? WHERE id = ?", Timestamp.from(pastDeadline), capOrderId);
        slaEventService.scanAcceptTimeouts(now);
        slaEventService.processDueEvents(now);
        assertThat(jdbc.queryForObject(
                "SELECT consecutive_timeout_reassigns FROM repair_order WHERE id = ?",
                Integer.class, capOrderId)).isEqualTo(2);

        // 模拟第 3 轮接单超时 -> 触及 M2 MAX_RETRY_EXCEEDED，M4 必须标为 ESCALATED、告警校区3管理员302，且不修改工单版本或释放容量
        long verBeforeCap = jdbc.queryForObject("SELECT version FROM repair_order WHERE id = ?", Long.class, capOrderId);
        int totalActiveBeforeCap = jdbc.queryForObject("SELECT COALESCE(SUM(active_count), 0) FROM worker_profile", Integer.class);
        jdbc.update("UPDATE repair_order SET deadline = ? WHERE id = ?", Timestamp.from(pastDeadline), capOrderId);
        slaEventService.scanAcceptTimeouts(now);
        slaEventService.processDueEvents(now);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM sla_event WHERE order_id = ? ORDER BY id DESC LIMIT 1",
                String.class, capOrderId)).isEqualTo("ESCALATED");
        assertThat(jdbc.queryForObject("SELECT version FROM repair_order WHERE id = ?", Long.class, capOrderId))
                .isEqualTo(verBeforeCap);
        assertThat(jdbc.queryForObject("SELECT COALESCE(SUM(active_count), 0) FROM worker_profile", Integer.class))
                .isEqualTo(totalActiveBeforeCap);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = ? AND type = 'SLA_ALERT' AND receiver_id = 302",
                Long.class, capOrderId)).isEqualTo(1L);

        // 2. commandId 重放与参数冲突 409
        long replayOrderId = insertOrder("WX-REAL-E11-REPLAY", 101L, 1001L, "ASSIGNED", 2L, 1,
                now.minusSeconds(1200), pastDeadline, 0);
        jdbc.update("UPDATE worker_profile SET active_count = active_count + 1 WHERE id = 1001");
        Actor sysActor = new Actor(null, Set.of(), true);
        DispatchResult firstRes = slaDispatchGateway.reassignExpired(replayOrderId, 2L, "real-cmd-replay-1", sysActor);
        assertThat(firstRes.assigned()).isTrue();
        DispatchResult replayRes = slaDispatchGateway.reassignExpired(replayOrderId, 2L, "real-cmd-replay-1", sysActor);
        assertThat(replayRes.workerId()).isEqualTo(firstRes.workerId());
        assertThat(replayRes.orderVersion()).isEqualTo(firstRes.orderVersion());

        assertThatThrownBy(() -> slaDispatchGateway.reassignExpired(replayOrderId, 99L, "real-cmd-replay-1", sysActor))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        // 3. 接单与超时重派真实并发竞态：仅允许一个合法结果，且已接单绝不被覆盖
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < 6; i++) {
                jdbc.update("UPDATE worker_profile SET active_count = 0");
                jdbc.update("UPDATE worker_profile SET active_count = 1 WHERE id = 1001");
                long raceOrderId = insertOrder("WX-REAL-RACE-" + i, 101L, 1001L, "ASSIGNED", 2L, 1,
                        now.minusSeconds(1200), pastDeadline, 0);
                slaEventService.scanAcceptTimeouts(now);

                CountDownLatch gate = new CountDownLatch(1);
                Future<?> fSla = pool.submit(() -> {
                    gate.await();
                    slaEventService.processDueEvents(now);
                    return null;
                });
                Future<?> fAccept = pool.submit(() -> {
                    gate.await();
                    try {
                        maintenanceService.accept(raceOrderId, new AcceptOrderDTO(2L),
                                new Actor(201L, Set.of(RoleCodes.WORKER), false));
                    } catch (BusinessException ignored) {
                        // 重派先赢时，接单按版本/归属冲突或404/409退出
                    }
                    return null;
                });
                gate.countDown();
                fSla.get();
                fAccept.get();

                String finalOrderStatus = jdbc.queryForObject(
                        "SELECT status FROM repair_order WHERE id = ?", String.class, raceOrderId);
                String finalSlaStatus = jdbc.queryForObject(
                        "SELECT status FROM sla_event WHERE order_id = ?", String.class, raceOrderId);
                int totalActive = jdbc.queryForObject(
                        "SELECT COALESCE(SUM(active_count), 0) FROM worker_profile", Integer.class);
                assertThat(totalActive).isEqualTo(1);
                assertThat(finalOrderStatus).isIn("PROCESSING", "ASSIGNED");
                if ("PROCESSING".equals(finalOrderStatus)) {
                    assertThat(finalSlaStatus).isEqualTo("SKIPPED_CONFLICT");
                } else {
                    assertThat(finalSlaStatus).isEqualTo("REASSIGNED");
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void r3E16AndE15ShouldPreserveHistoricalSlaVerifyM3CostAndRecordCrossModuleAudit() throws Exception {
        String reporterToken = login("reporter-a");
        String workerToken = login("worker-1");
        String adminToken = login("sys-admin");

        // 1. 真实经过 M2 流转写入 v1 规则下的 order_phase_sla，同时走 M3 出库 10 退库 3（锁定历史单价 20.00 -> 净成本 140.00）
        JsonNode created = postJson("/api/orders", reporterToken, Map.of(
                "title", "图书馆照明故障",
                "description", "三楼自习室灯管闪烁",
                "categoryId", 1,
                "locationId", 1,
                "priority", "NORMAL",
                "requestKey", "real-sla-hist-1"
        )).path("data");
        long orderId = created.path("id").asLong();
        long ver = created.path("version").asLong();

        ver = postJson("/api/orders/" + orderId + "/review", adminToken,
                Map.of("expectedVersion", ver, "decision", "APPROVE")).path("data").path("version").asLong();
        ver = postJson("/api/orders/" + orderId + "/manual-dispatch", adminToken,
                Map.of("expectedVersion", ver, "targetWorkerId", 1001)).path("data").path("orderVersion").asLong();
        ver = postJson("/api/orders/" + orderId + "/accept", workerToken,
                Map.of("expectedVersion", ver)).path("data").path("version").asLong();

        postJson("/api/orders/" + orderId + "/repair-progress", workerToken, Map.of(
                "expectedVersion", ver,
                "progress", "PROCESSING",
                "diagnosis", "镇流器损坏",
                "measures", "更换镇流器"
        ));
        Long rrId = jdbc.queryForObject("SELECT id FROM repair_record WHERE order_id = ?", Long.class, orderId);
        long reqId = postJson("/api/material-requests", workerToken, Map.of(
                "repairRecordId", rrId,
                "details", List.of(Map.of("materialId", 1, "quantity", 10))
        )).path("data").path("id").asLong();
        postJson("/api/material-requests/" + reqId + "/review", adminToken, Map.of("approved", true));
        postJson("/api/material-requests/" + reqId + "/outbound", adminToken, Map.of());
        postJson("/api/material-requests/" + reqId + "/return", workerToken, Map.of(
                "materialId", 1, "quantity", 3, "operationKey", "RET-HIST-1"
        ));

        ver = postJson("/api/orders/" + orderId + "/complete", workerToken,
                Map.of("expectedVersion", ver)).path("data").path("version").asLong();
        postJson("/api/orders/" + orderId + "/inspection", reporterToken,
                Map.of("expectedVersion", ver, "passed", true, "reason", "已亮"));

        // 2. 修改物料当前目录单价为 99.00 并发布 SLA v2（极短 1 分钟时限）
        jdbc.update("UPDATE material SET unit_price = 99.00 WHERE id = 1");
        mvc.perform(put("/api/admin/sla-rules")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "priority", "NORMAL", "acceptMinutes", 1, "repairMinutes", 1
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(2));

        // 3. 插入一条 CANCELLED 工单，并插入一条无 order_phase_sla 快照的已完成工单，核验总览、趋势与 M3 净成本一致
        LocalDate today = LocalDate.now(clock.withZone(SHANGHAI));
        Instant now = clock.instant();
        insertOrder("WX-REAL-CANCEL", 101L, null, "CANCELLED", 0L, 1, now, null, 0);

        String ovRaw = mvc.perform(get("/api/statistics/overview")
                        .param("startDate", today.toString())
                        .param("endDate", today.toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        OverviewStatisticsVO ov = json.readTree(ovRaw).path("data").traverse(json).readValueAs(OverviewStatisticsVO.class);

        assertThat(ov.totalOrders()).isEqualTo(2L);
        assertThat(ov.validOrders()).isEqualTo(1L);
        assertThat(ov.completedOrders()).isEqualTo(1L);
        assertThat(ov.completionRate()).isEqualByComparingTo("100.00");
        // 历史 SLA 快照依据 v1 (240m / 2880m) 仍为 100.00%，不受 v2 改短为 1m 影响
        assertThat(ov.slaComplianceRate()).isEqualByComparingTo("100.00");
        assertThat(ov.slaEvaluatedPhaseCount()).isEqualTo(2L);
        // 物料净成本必须为 (10-3) * 20.00 = 140.00，不受目录改价 99.00 影响，且与 M3 cost() 一致
        assertThat(ov.totalMaterialCost()).isEqualByComparingTo("140.00");
        BigDecimal m3Cost = inventoryQueryService.cost(orderId, new Actor(301L, Set.of(RoleCodes.SYS_ADMIN), false));
        assertThat(ov.totalMaterialCost()).isEqualByComparingTo(m3Cost);

        String trRaw = mvc.perform(get("/api/statistics/trends")
                        .param("startDate", today.toString())
                        .param("endDate", today.toString())
                        .param("granularity", "DAY")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<TrendPointVO> trends = json.readValue(
                json.readTree(trRaw).path("data").toString(),
                json.getTypeFactory().constructCollectionType(List.class, TrendPointVO.class));
        assertThat(trends).hasSize(1);
        assertThat(trends.get(0).validCount()).isEqualTo(1L);
        assertThat(trends.get(0).completionRate()).isEqualByComparingTo("100.00");

        // 4. E15：核验真实跨模块审计记录（M2 ORDER_CREATE/ORDER_TRANSITION/ORDER_MANUAL_DISPATCH + M4 ORDER_INSPECTION/SLA_RULE_PUBLISH）
        List<String> actions = jdbc.queryForList("SELECT action FROM operation_log WHERE outcome = 'SUCCESS'", String.class);
        assertThat(actions).contains("ORDER_CREATE", "ORDER_TRANSITION", "ORDER_MANUAL_DISPATCH", "ORDER_INSPECTION", "SLA_RULE_PUBLISH");

        // 验证主动业务回滚（M2 状态冲突）记录 ROLLED_BACK 且绝不记 SUCCESS
        assertThatThrownBy(() -> workOrderService.transition(
                new TransitionCommand(orderId, 0L, OrderAction.REVIEW_APPROVE, null, null),
                new Actor(301L, Set.of(RoleCodes.SYS_ADMIN), false)))
                .isInstanceOf(BusinessException.class);
        Long rolledBackCount = jdbc.queryForObject(
                "SELECT COUNT(1) FROM operation_log WHERE action = 'ORDER_TRANSITION' AND outcome = 'ROLLED_BACK'",
                Long.class);
        assertThat(rolledBackCount).isGreaterThanOrEqualTo(1L);

        // 5. 真实两校区统计隔离、无授权管理员 Fail-Closed 与 CampusBackfillService 历史回填对照
        String logisticsC3Token = login("logistics-c3");
        String logisticsC4Token = login("logistics-c4");
        String logisticsNoneToken = login("logistics-none");

        jdbc.update("INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, "
                + "priority, status, version, repair_round, sla_rule_version, created_at, updated_at) "
                + "VALUES ('WX-C4-1', 101, NULL, 1, 11, 4, '延安路报修', 'NORMAL', 'TO_ASSIGN', 1, 1, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, "
                + "priority, status, version, repair_round, sla_rule_version, created_at, updated_at) "
                + "VALUES ('WX-NULL-1', 101, NULL, 1, 1, NULL, '历史空校区', 'NORMAL', 'TO_ASSIGN', 1, 1, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");

        // 校区3管理员仅见校区3原有2单，越界查校区4被403拒绝；校区4管理员见1单；无授权管理员见0单
        mvc.perform(get("/api/statistics/overview")
                        .param("startDate", today.toString())
                        .param("endDate", today.toString())
                        .header("Authorization", "Bearer " + logisticsC3Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalOrders").value(2));
        mvc.perform(get("/api/statistics/overview")
                        .param("startDate", today.toString())
                        .param("endDate", today.toString())
                        .param("campusId", "4")
                        .header("Authorization", "Bearer " + logisticsC3Token))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/statistics/overview")
                        .param("startDate", today.toString())
                        .param("endDate", today.toString())
                        .header("Authorization", "Bearer " + logisticsC4Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalOrders").value(1));
        mvc.perform(get("/api/statistics/overview")
                        .param("startDate", today.toString())
                        .param("endDate", today.toString())
                        .header("Authorization", "Bearer " + logisticsNoneToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalOrders").value(0));

        // 触发 M2 正式历史校区回填后，WX-NULL-1 归入校区3，校区3总量变为3单
        postJson("/api/admin/orders/campus-backfill", adminToken, Map.of());
        mvc.perform(get("/api/statistics/overview")
                        .param("startDate", today.toString())
                        .param("endDate", today.toString())
                        .header("Authorization", "Bearer " + logisticsC3Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalOrders").value(3));
    }

    @Test
    void c4ShouldReproduceDeclineAndTimeoutSharedCounterBehavior() throws Exception {
        // 复现审查报告 C4：M2 WorkOrderServiceImpl DECLINE 将 consecutive_timeout_reassigns + 1，
        // 导致“拒单 1 次 -> 重新派单 -> 仅自动超时 1 次后第 2 次超时即提前触发 MAX_RETRY_EXCEEDED”，
        // 同时验证 REQUEST_REWORK 会将该计数清零。本测试作为提交 M2 确认 C4 契约的客观复现证据。
        String reporterToken = login("reporter-a");
        String worker1Token = login("worker-1");
        String adminToken = login("sys-admin");

        JsonNode created = postJson("/api/orders", reporterToken, Map.of(
                "title", "C4拒单与超时共用计数复现",
                "description", "验证 DECLINE 对超时重派上限的影响",
                "categoryId", 1,
                "locationId", 1,
                "priority", "NORMAL",
                "requestKey", "c4-repro-1"
        )).path("data");
        long orderId = created.path("id").asLong();
        long ver = postJson("/api/orders/" + orderId + "/review", adminToken,
                Map.of("expectedVersion", created.path("version").asLong(), "decision", "APPROVE")).path("data").path("version").asLong();
        ver = postJson("/api/orders/" + orderId + "/manual-dispatch", adminToken,
                Map.of("expectedVersion", ver, "targetWorkerId", 1001)).path("data").path("orderVersion").asLong();

        // 1. 维修人员拒单 1 次 -> consecutive_timeout_reassigns 变为 1
        ver = postJson("/api/orders/" + orderId + "/decline", worker1Token,
                Map.of("expectedVersion", ver, "reason", "暂无法前往")).path("data").path("version").asLong();
        assertThat(jdbc.queryForObject(
                "SELECT consecutive_timeout_reassigns FROM repair_order WHERE id = ?", Integer.class, orderId))
                .isEqualTo(1);

        // 2. 再次派单后发生第 1 次接单超时 -> consecutive_timeout_reassigns 达到 2
        ver = postJson("/api/orders/" + orderId + "/manual-dispatch", adminToken,
                Map.of("expectedVersion", ver, "targetWorkerId", 1002)).path("data").path("orderVersion").asLong();
        Instant now = clock.instant();
        jdbc.update("UPDATE repair_order SET deadline = ? WHERE id = ?", Timestamp.from(now.minusSeconds(60)), orderId);
        DispatchResult firstTimeout = slaDispatchGateway.reassignExpired(
                orderId, ver, "c4-timeout-1", new Actor(null, Set.of(), true));
        assertThat(firstTimeout.assigned()).isTrue();
        ver = firstTimeout.orderVersion();
        assertThat(jdbc.queryForObject(
                "SELECT consecutive_timeout_reassigns FROM repair_order WHERE id = ?", Integer.class, orderId))
                .isEqualTo(2);

        // 3. 仅发生过 1 次自动超时，但第 2 次自动超时即返回 MAX_RETRY_EXCEEDED（因拒单提前消耗 1 次额度）
        jdbc.update("UPDATE repair_order SET deadline = ? WHERE id = ?", Timestamp.from(now.minusSeconds(60)), orderId);
        DispatchResult secondTimeout = slaDispatchGateway.reassignExpired(
                orderId, ver, "c4-timeout-2", new Actor(null, Set.of(), true));
        assertThat(secondTimeout.outcome()).isEqualTo("MAX_RETRY_EXCEEDED");

        // 4. 完成维修并触发 REQUEST_REWORK 返修 -> consecutive_timeout_reassigns 清零为 0
        long assignedWorker = jdbc.queryForObject("SELECT worker_id FROM repair_order WHERE id = ?", Long.class, orderId);
        String workerToken = assignedWorker == 1001L ? worker1Token : login(assignedWorker == 1002L ? "worker-2" : "worker-3");
        ver = postJson("/api/orders/" + orderId + "/accept", workerToken, Map.of("expectedVersion", ver)).path("data").path("version").asLong();
        postJson("/api/orders/" + orderId + "/repair-progress", workerToken, Map.of(
                "expectedVersion", ver, "progress", "PROCESSING", "diagnosis", "d", "measures", "m"));
        ver = postJson("/api/orders/" + orderId + "/complete", workerToken, Map.of("expectedVersion", ver)).path("data").path("version").asLong();
        postJson("/api/orders/" + orderId + "/inspection", reporterToken, Map.of(
                "expectedVersion", ver, "passed", false, "reason", "返修重置验证"));
        assertThat(jdbc.queryForObject(
                "SELECT consecutive_timeout_reassigns FROM repair_order WHERE id = ?", Integer.class, orderId))
                .isZero();
    }

    private void insertUser(long id, String username, long roleId) {
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, auth_version, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, 'ENABLED', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                id, username, passwordEncoder.encode(PASSWORD), username + "-display");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?)", id, roleId);
    }

    private long insertOrder(String orderNo, long reporterId, Long workerId, String status, long version,
                             int round, Instant phaseStartedAt, Instant deadline, int consecutiveReassigns) {
        jdbc.update("INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, "
                        + "priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, "
                        + "consecutive_timeout_reassigns, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 1, 1, 3, ?, 'NORMAL', ?, ?, ?, 1, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                orderNo, reporterId, workerId, "真实集成-" + orderNo, status, version, round,
                phaseStartedAt == null ? null : Timestamp.from(phaseStartedAt),
                deadline == null ? null : Timestamp.from(deadline),
                consecutiveReassigns);
        return jdbc.queryForObject("SELECT id FROM repair_order WHERE order_no = ?", Long.class, orderNo);
    }

    private String login(String username) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).path("data").path("accessToken").asText();
    }

    private JsonNode postJson(String uri, String token, Object body) throws Exception {
        String raw = mvc.perform(post(uri)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(raw);
    }
}
