package com.dhu.fix.modules.dispatch;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.TransitionCommand;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.dispatch.contracts.DispatchResult;
import com.dhu.fix.modules.dispatch.contracts.DispatchService;
import com.dhu.fix.modules.sla.spi.SlaOrderCandidate;
import com.dhu.fix.modules.workorder.contracts.WorkOrderQueryService;
import com.dhu.fix.modules.workorder.contracts.WorkOrderService;
import com.dhu.fix.modules.workorder.dto.CreateOrderDTO;
import com.dhu.fix.modules.workorder.service.WorkOrderCommandService;
import com.dhu.fix.modules.workorder.spi.M2SlaOrderQueryAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M2-B / M2-A / M2-E / M2-C / M2-D 集成测试：
 * 容量释放、返修重新派单、超时重派幂等与锁内复验、周期提醒候选、阶段 SLA 快照。
 */
@SpringBootTest(properties = {
        "dhu-fix.m4.scheduling.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:dispatch_lifecycle_${random.uuid};MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000"
})
@ActiveProfiles("test")
@Sql(scripts = "classpath:assignment-directory-h2.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
class DispatchLifecycleIT {

    private static final Actor REPORTER = new Actor(1L, Set.of(RoleCodes.REPORTER), false);
    private static final Actor ADMIN = new Actor(9001L, Set.of(RoleCodes.SYS_ADMIN), false);
    private static final Actor SYSTEM = new Actor(null, Set.of(), true);

    @Autowired
    private DispatchService dispatchService;
    @Autowired
    private WorkOrderService workOrderService;
    @Autowired
    private WorkOrderQueryService workOrderQueryService;
    @Autowired
    private WorkOrderCommandService workOrderCommandService;
    @Autowired
    private M2SlaOrderQueryAdapter slaOrderQueryAdapter;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private Clock clock;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM order_phase_sla");
        jdbc.update("DELETE FROM dispatch_command");
        jdbc.update("DELETE FROM dispatch_record");
        jdbc.update("DELETE FROM order_flow");
        jdbc.update("DELETE FROM material_request_detail");
        jdbc.update("DELETE FROM material_request");
        jdbc.update("DELETE FROM repair_record");
        jdbc.update("DELETE FROM sys_user_campus");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM worker_area");
        jdbc.update("DELETE FROM worker_skill");
        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM dispatch_config");
        jdbc.update("INSERT INTO dispatch_config (strategy) VALUES ('WEIGHTED')");
    }

    // ---------------------------------------------------------------- M2-B

    @Test
    void createShouldPersistCampusResolvedByM1Directory() {
        CreateOrderDTO dto = new CreateOrderDTO();
        dto.setTitle("校区归属校验");
        dto.setDescription("验证创建工单时按 M1 地点层级写入 campus_id");
        dto.setCategoryId(1L);
        dto.setLocationId(1L);
        dto.setPriority("NORMAL");

        OrderSnapshot created = workOrderCommandService.create(dto, REPORTER);

        assertEquals(3L, jdbc.queryForObject(
                "SELECT campus_id FROM repair_order WHERE id = ?", Long.class, created.id()),
                "locationId=1 为三级地点，应解析到根校区 3");
    }

    @Test
    void acceptResultShouldReleaseWorkerCapacityExactlyOnce() {
        long workerId = insertWorker(501L, 1);
        long orderId = insertOrder("WX-ACCEPT-1", "TO_ACCEPT", 1, workerId, 3L, null, null);

        OrderSnapshot snapshot = workOrderService.transition(
                new TransitionCommand(orderId, 3L, OrderAction.ACCEPT_RESULT, null, "验收通过"), REPORTER);

        assertEquals("COMPLETED", snapshot.status());
        assertEquals(4L, snapshot.version());
        assertEquals(0, activeCount(workerId), "验收通过关闭工单必须释放容量");

        // 重复提交同一版本被拒，容量不得二次释放
        BusinessException conflict = assertThrows(BusinessException.class, () -> workOrderService.transition(
                new TransitionCommand(orderId, 3L, OrderAction.ACCEPT_RESULT, null, "重复验收"), REPORTER));
        assertEquals(409, conflict.getCode());
        assertEquals(0, activeCount(workerId));
    }

    @Test
    void declineShouldReleaseWorkerCapacity() {
        long workerId = insertWorker(502L, 1);
        long orderId = insertOrder("WX-DECLINE-1", "ASSIGNED", 1, workerId, 2L, null, null);
        Actor worker = new Actor(502L, Set.of(RoleCodes.WORKER), false);

        OrderSnapshot snapshot = workOrderService.transition(
                new TransitionCommand(orderId, 2L, OrderAction.DECLINE, null, "无法处理"), worker);

        assertEquals("TO_ASSIGN", snapshot.status());
        assertNull(snapshot.workerId());
        assertEquals(0, activeCount(workerId), "拒单必须归还容量");
    }

    // ---------------------------------------------------------------- M2-C2

    @Test
    void logisticsAdminIsScopedByAuthorizedCampus() {
        long workerA = insertWorker(811L, 1);
        long workerB = insertWorker(812L, 1);
        long orderA = insertOrder("WX-CAMPUS-1", "PROCESSING", 1, workerA, 1L, null, null);
        long orderB = insertOrder("WX-CAMPUS-2", "PROCESSING", 1, workerB, 1L, null, null);
        jdbc.update("UPDATE repair_order SET campus_id = 3 WHERE id = ?", orderA);
        jdbc.update("UPDATE repair_order SET campus_id = 4 WHERE id = ?", orderB);
        jdbc.update("DELETE FROM sys_user_campus WHERE user_id = 9101");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id = 9101");
        jdbc.update("DELETE FROM sys_user WHERE id = 9101");
        jdbc.update("INSERT INTO sys_user (id, status) VALUES (9101, 'ENABLED')");
        jdbc.update("MERGE INTO sys_role (id, role_code) KEY(id) VALUES (9101, 'LOGISTICS_ADMIN')");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (9101, 9101)");
        jdbc.update("INSERT INTO sys_user_campus (user_id, campus_id, created_by, created_at) "
                + "VALUES (9101, 3, 1, CURRENT_TIMESTAMP)");
        Actor logisticsAdmin = new Actor(9101L, Set.of(RoleCodes.LOGISTICS_ADMIN), false);

        var page = workOrderQueryService.listOrders(null, 1, 10, logisticsAdmin);
        assertEquals(1, page.total(), "仅返回授权校区工单");
        assertEquals(orderA, page.records().get(0).getId());

        BusinessException denied = assertThrows(BusinessException.class,
                () -> dispatchService.transfer(orderB, 1L, workerA, logisticsAdmin));
        assertEquals(403, denied.getCode(), "跨校区转派必须拒绝");
        assertEquals(workerB, jdbc.queryForObject(
                "SELECT worker_id FROM repair_order WHERE id = ?", Long.class, orderB));
    }

    // ---------------------------------------------------------------- M2-C3

    @Test
    void transferShouldRejectWhenMaterialNotSettled() {
        long workerId = insertWorker(801L, 1);
        long targetWorkerId = insertWorker(802L, 0);
        long orderId = insertOrder("WX-TRANSFER-1", "PROCESSING", 1, workerId, 1L, null, null);
        jdbc.update("INSERT INTO repair_record (order_id, repair_round, worker_id, progress, started_at) "
                + "VALUES (?, 1, ?, 'IN_PROGRESS', CURRENT_TIMESTAMP)", orderId, workerId);
        Long recordId = jdbc.queryForObject(
                "SELECT id FROM repair_record WHERE order_id = ?", Long.class, orderId);
        jdbc.update("INSERT INTO material_request (repair_record_id, requester_id, status) VALUES (?, 1, 'PENDING')",
                recordId);

        BusinessException rejected = assertThrows(BusinessException.class,
                () -> dispatchService.transfer(orderId, 1L, targetWorkerId, ADMIN));
        assertEquals(409, rejected.getCode());
        assertEquals("PROCESSING", statusOf(orderId), "校验失败不得变更工单状态");
        assertEquals(workerId, jdbc.queryForObject(
                "SELECT worker_id FROM repair_order WHERE id = ?", Long.class, orderId));
        assertEquals(1, activeCount(workerId), "校验失败不得释放原维修人员容量");
        assertEquals(0, activeCount(targetWorkerId), "校验失败不得占用目标维修人员容量");

        // 结算完成后允许转派
        jdbc.update("UPDATE material_request SET status = 'ISSUED' WHERE repair_record_id = ?", recordId);
        DispatchResult result = dispatchService.transfer(orderId, 1L, targetWorkerId, ADMIN);
        assertTrue(result.assigned());
        assertEquals("ASSIGNED", statusOf(orderId));
        assertEquals(targetWorkerId, jdbc.queryForObject(
                "SELECT worker_id FROM repair_order WHERE id = ?", Long.class, orderId));
        assertEquals(2, roundOf(orderId), "转派必须递增维修轮次，新维修人员在新轮次施工");
        assertEquals(workerId, jdbc.queryForObject(
                "SELECT worker_id FROM repair_record WHERE order_id = ? AND repair_round = 1", Long.class, orderId),
                "原维修人员第 1 轮记录原样保留为历史");
        assertEquals(0, activeCount(workerId));
        assertEquals(1, activeCount(targetWorkerId));
        // 原维修人员的施工记录按旧轮次原样保留为历史，归属不变
        assertEquals(1, jdbc.queryForObject(
                "SELECT repair_round FROM repair_record WHERE id = ?", Integer.class, recordId));
        assertEquals(workerId, jdbc.queryForObject(
                "SELECT worker_id FROM repair_record WHERE id = ?", Long.class, recordId));
        // 新维修人员按当前轮次建立归属自己的记录
        jdbc.update("INSERT INTO repair_record (order_id, repair_round, worker_id, progress, started_at) "
                + "VALUES (?, 2, ?, 'IN_PROGRESS', CURRENT_TIMESTAMP)", orderId, targetWorkerId);
        int currentRound = roundOf(orderId);
        Long currentRecordId = jdbc.queryForObject(
                "SELECT id FROM repair_record WHERE order_id = ? AND repair_round = ?", Long.class, orderId, currentRound);
        assertEquals(targetWorkerId, jdbc.queryForObject(
                "SELECT worker_id FROM repair_record WHERE id = ?", Long.class, currentRecordId),
                "当前轮次的维修记录应归属实际施工的新维修人员");
    }

    // ---------------------------------------------------------------- M2-A

    @Test
    void redispatchAfterReworkShouldRequeueAndAssignInOneTransaction() {
        long oldWorkerId = insertWorker(601L, 1);
        insertWorker(602L, 0);
        long orderId = insertOrder("WX-REWORK-1", "REWORK", 2, oldWorkerId, 5L, null, null);

        DispatchResult result = dispatchService.redispatchAfterRework(orderId, 5L, "cmd-rework-1", ADMIN);

        assertTrue(result.assigned());
        assertEquals(7L, result.orderVersion(), "REQUEUE_REWORK + ASSIGN 连续两次状态写入");
        assertEquals("ASSIGNED", statusOf(orderId));
        assertEquals(2, roundOf(orderId), "轮次已在 REQUEST_REWORK 递增，不得重复递增");
        assertEquals(1, totalActiveCount(), "旧人员容量释放，新人员占用一个容量");

        List<String> actions = jdbc.queryForList(
                "SELECT action FROM order_flow WHERE order_id = ? ORDER BY id", String.class, orderId);
        assertEquals(List.of("REQUEUE_REWORK", "ASSIGN"), actions);
        assertEquals(List.of(6L, 7L), jdbc.queryForList(
                "SELECT version FROM order_flow WHERE order_id = ? ORDER BY id", Long.class, orderId));

        // M2-D：进入 DISPATCH 后立即进入 ACCEPT，两个阶段快照都保留
        List<Map<String, Object>> phases = jdbc.queryForList(
                "SELECT phase, deadline, rule_version, phase_ended_at FROM order_phase_sla WHERE order_id = ? ORDER BY id",
                orderId);
        assertEquals(2, phases.size());
        assertEquals("DISPATCH", phases.get(0).get("phase"));
        assertNull(phases.get(0).get("deadline"));
        assertNotNull(phases.get(0).get("phase_ended_at"), "上一阶段必须写入结束时间");
        assertEquals("ACCEPT", phases.get(1).get("phase"));
        assertNotNull(phases.get(1).get("deadline"), "接单阶段应有 SLA 截止时间");
        assertEquals(1L, ((Number) phases.get(1).get("rule_version")).longValue());
        assertNull(phases.get(1).get("phase_ended_at"));
        assertEquals(1L, jdbc.queryForObject(
                "SELECT sla_rule_version FROM repair_order WHERE id = ?", Long.class, orderId));

        // 幂等重放：同一 commandId + 同一参数返回首次结果，不重复派单
        DispatchResult replay = dispatchService.redispatchAfterRework(orderId, 5L, "cmd-rework-1", ADMIN);
        assertEquals(result.workerId(), replay.workerId());
        assertEquals(result.orderVersion(), replay.orderVersion());
        assertEquals(2, jdbc.queryForObject(
                "SELECT COUNT(1) FROM order_flow WHERE order_id = ?", Integer.class, orderId));

        // 同一 commandId 不同参数必须拒绝
        BusinessException mismatch = assertThrows(BusinessException.class,
                () -> dispatchService.redispatchAfterRework(orderId, 6L, "cmd-rework-1", ADMIN));
        assertEquals(409, mismatch.getCode());
    }

    @Test
    void fullDispatchLifecycleShouldKeepCapacityPairedAcrossTransferAndRework() {
        // INT-01/INT-03 回归：新建工单依次完成首次派单 -> 同轮转派 -> 返修重派，
        // 全程断言维修人员 active_count 与工单占用严格配对，不允许重复扣减或遗漏归还。
        long workerA = insertWorker(710L, 0);
        long workerB = insertWorker(711L, 0);
        insertWorker(712L, 0);
        long orderId = insertOrder("WX-LIFECYCLE-1", "TO_ASSIGN", 1, null, 1L, null, null);

        // 首次派单给 A：占用 +1
        DispatchResult first = dispatchService.manualAssign(orderId, 1L, workerA, ADMIN);
        assertTrue(first.assigned());
        assertEquals(workerA, workerOf(orderId));
        assertEquals(1, activeCount(workerA), "首次派单必须占用一个容量");
        assertEquals(1, totalActiveCount());

        // A 接单进入施工
        jdbc.update("UPDATE repair_order SET status = 'PROCESSING', version = version + 1 WHERE id = ?", orderId);

        // 同轮转派给 B：归还 A 的占用，B 占用 +1，维修轮次递增
        long version = jdbc.queryForObject("SELECT version FROM repair_order WHERE id = ?", Long.class, orderId);
        DispatchResult transferred = dispatchService.transfer(orderId, version, workerB, ADMIN);
        assertTrue(transferred.assigned());
        assertEquals(0, activeCount(workerA), "转派必须归还原维修人员的占用");
        assertEquals(1, activeCount(workerB), "转派必须给新维修人员占用一个容量");
        assertEquals(2, roundOf(orderId));

        // B 完工进入待验收，随后验收驳回进入返修：待验收与返修的本单占用仍由 B 持有
        jdbc.update("UPDATE repair_order SET status = 'TO_ACCEPT', version = version + 1 WHERE id = ?", orderId);
        jdbc.update("UPDATE repair_order SET status = 'REWORK', repair_round = 3, version = version + 1 WHERE id = ?",
                orderId);
        assertEquals(1, activeCount(workerB), "待验收与返修期间本单占用仍归施工的维修人员");

        // 返修重派（REWORK 的正式入口）：归还 B 的占用，抢占候选重新分配
        long reworkVersion = jdbc.queryForObject("SELECT version FROM repair_order WHERE id = ?", Long.class, orderId);
        DispatchResult redispatched = dispatchService.redispatchAfterRework(orderId, reworkVersion,
                "cmd-rework-lifecycle", ADMIN);
        assertTrue(redispatched.assigned());
        assertEquals(0, activeCount(workerB), "返修重派必须归还原维修人员的占用");
        assertEquals(1, totalActiveCount(), "返修重派后全局仍只保留一个占用");
        assertEquals(1, activeCount(workerOf(orderId)), "新轮次的施工人员占用一个容量");
    }

    @Test
    void redispatchAfterReworkShouldRejectNonReworkOrder() {
        long workerId = insertWorker(603L, 0);
        long orderId = insertOrder("WX-REWORK-2", "TO_ASSIGN", 1, workerId, 1L, null, null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> dispatchService.redispatchAfterRework(orderId, 1L, "cmd-rework-2", ADMIN));
        assertEquals(409, ex.getCode());
    }

    // ---------------------------------------------------------------- M2-E

    @Test
    void reassignExpiredShouldSkipWhenDeadlineNotReachedAndRejectParamMismatch() {
        long workerId = insertWorker(701L, 1);
        insertWorker(702L, 0);
        Instant future = Instant.now(clock).plusSeconds(600);
        long orderId = insertOrder("WX-EXPIRED-1", "ASSIGNED", 1, workerId, 3L, null, future);

        DispatchResult result = dispatchService.reassignExpired(orderId, 3L, "cmd-exp-1", SYSTEM);

        assertEquals("ALREADY_ACCEPTED", result.outcome(), "锁内复验未超时不得重派");
        assertEquals("ASSIGNED", statusOf(orderId));
        assertEquals(workerId, workerOf(orderId));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(1) FROM order_flow WHERE order_id = ?", Integer.class, orderId));

        // 同一 commandId 携带不同期望版本 -> 409
        BusinessException mismatch = assertThrows(BusinessException.class,
                () -> dispatchService.reassignExpired(orderId, 4L, "cmd-exp-1", SYSTEM));
        assertEquals(409, mismatch.getCode());
    }

    @Test
    void reassignExpiredShouldReassignOnceAndReplayStoredResult() {
        long workerId = insertWorker(703L, 1);
        insertWorker(704L, 0);
        Instant past = Instant.now(clock).minusSeconds(60);
        long orderId = insertOrder("WX-EXPIRED-2", "ASSIGNED", 1, workerId, 3L, null, past);

        DispatchResult first = dispatchService.reassignExpired(orderId, 3L, "cmd-exp-2", SYSTEM);
        assertTrue(first.assigned());
        assertEquals("ASSIGNED", statusOf(orderId));
        assertEquals(1, jdbc.queryForObject(
                "SELECT consecutive_timeout_reassigns FROM repair_order WHERE id = ?", Integer.class, orderId));

        DispatchResult replay = dispatchService.reassignExpired(orderId, 3L, "cmd-exp-2", SYSTEM);
        assertEquals(first.workerId(), replay.workerId());
        assertEquals(first.orderVersion(), replay.orderVersion());
        assertEquals("ASSIGNED", replay.outcome());
    }

    @Test
    void consecutiveTimeoutReassignsShouldAccumulateAndCapAtMaxRetryExceeded() {
        long workerId = insertWorker(710L, 1);
        insertWorker(711L, 0);
        Instant past = Instant.now(clock).minusSeconds(60);

        // 预置连续超时重派次数为 1，验证 mapper 能读回该列并在重派时累计到上限
        long orderId = insertOrderWithCounter("WX-TIMEOUT-CAP", "ASSIGNED", 1, workerId, 3L, past, 1);

        DispatchResult first = dispatchService.reassignExpired(orderId, 3L, "cmd-to-cap-1", SYSTEM);
        assertTrue(first.assigned());
        assertEquals(2, jdbc.queryForObject(
                "SELECT consecutive_timeout_reassigns FROM repair_order WHERE id = ?", Integer.class, orderId),
                "超时重派后计数器必须从 1 累计到 2，证明 OrderColumns 读回了 consecutive_timeout_reassigns");

        // 重派后 deadline 被重置，手动置回过去时间以触发真正超时
        long versionAfter = jdbc.queryForObject("SELECT version FROM repair_order WHERE id = ?", Long.class, orderId);
        jdbc.update("UPDATE repair_order SET deadline = ? WHERE id = ?", Timestamp.from(past), orderId);

        DispatchResult capped = dispatchService.reassignExpired(orderId, versionAfter, "cmd-to-cap-2", SYSTEM);
        assertEquals("MAX_RETRY_EXCEEDED", capped.outcome(),
                "连续超时重派达到上限后必须返回 MAX_RETRY_EXCEEDED");
        assertEquals(2, jdbc.queryForObject(
                "SELECT consecutive_timeout_reassigns FROM repair_order WHERE id = ?", Integer.class, orderId),
                "达到上限后计数器不得继续递增");
        assertEquals("ASSIGNED", statusOf(orderId), "达到上限后工单状态不得变更");
        assertEquals(2, jdbc.queryForObject(
                "SELECT COUNT(1) FROM order_flow WHERE order_id = ?", Integer.class, orderId),
                "达到上限后不得写入新的流转记录（保持首次重派的 2 条）");
    }

    // ---------------------------------------------------------------- M2-C

    @Test
    void slaCandidatesShouldIncludeDeadlineNullOrdersOnlyForPeriodicReminderScan() {
        long workerId = insertWorker(801L, 1);
        Instant startedAt = Instant.now(clock).minusSeconds(25 * 3600L);
        long orderId = insertOrder("WX-REMIND-1", "TO_ACCEPT", 1, workerId, 4L, startedAt, null);

        List<SlaOrderCandidate> periodic = slaOrderQueryAdapter.findSlaCandidates("TO_ACCEPT", null, 1, 20);
        assertTrue(periodic.stream().anyMatch(candidate -> candidate.orderId() == orderId),
                "周期提醒扫描必须包含 deadline 为空的待验收工单");
        SlaOrderCandidate candidate = periodic.stream()
                .filter(item -> item.orderId() == orderId)
                .findFirst()
                .orElseThrow();
        assertNull(candidate.deadline());
        assertNotNull(candidate.phaseStartedAt());

        List<SlaOrderCandidate> deadlineScan = slaOrderQueryAdapter.findSlaCandidates(
                "TO_ACCEPT", Instant.now(clock), 1, 20);
        assertTrue(deadlineScan.stream().noneMatch(item -> item.orderId() == orderId),
                "按 deadline 的扫描不得混入 deadline 为空的工单");
    }

    // ---------------------------------------------------------------- helpers

    private long insertWorker(long userId, int activeCount) {
        // M1 的权威目录按账号、角色、技能与服务区域联合筛选，这里补齐对应关系
        jdbc.update("MERGE INTO sys_user (id, status) KEY (id) VALUES (?, 'ENABLED')", userId);
        jdbc.update("MERGE INTO sys_user_role (user_id, role_id) KEY (user_id, role_id) VALUES (?, 1)", userId);
        jdbc.update("INSERT INTO worker_profile (user_id, on_duty, category_id, location_id, capacity, active_count, proficiency) "
                + "VALUES (?, TRUE, 1, 1, 5, ?, 90)", userId, activeCount);
        long workerId = jdbc.queryForObject("SELECT id FROM worker_profile WHERE user_id = ?", Long.class, userId);
        jdbc.update("INSERT INTO worker_skill (worker_id, category_id, proficiency) VALUES (?, 1, 90)", workerId);
        jdbc.update("INSERT INTO worker_area (worker_id, location_id) VALUES (?, 1)", workerId);
        return workerId;
    }

    private long insertOrder(String orderNo, String status, int round, Long workerId, long version,
                             Instant phaseStartedAt, Instant deadline) {
        jdbc.update("INSERT INTO repair_order (order_no, reporter_id, worker_id, category_id, location_id, title, "
                        + "priority, status, version, repair_round, phase_started_at, deadline, created_at, updated_at) "
                        + "VALUES (?, 1, ?, 1, 1, ?, 'NORMAL', ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                orderNo, workerId, "测试工单-" + orderNo, status, version, round,
                phaseStartedAt == null ? null : Timestamp.from(phaseStartedAt),
                deadline == null ? null : Timestamp.from(deadline));
        return jdbc.queryForObject("SELECT id FROM repair_order WHERE order_no = ?", Long.class, orderNo);
    }

    private long insertOrderWithCounter(String orderNo, String status, int round, Long workerId, long version,
                                        Instant deadline, int consecutiveTimeoutReassigns) {
        long orderId = insertOrder(orderNo, status, round, workerId, version, null, deadline);
        jdbc.update("UPDATE repair_order SET consecutive_timeout_reassigns = ? WHERE id = ?",
                consecutiveTimeoutReassigns, orderId);
        return orderId;
    }

    private int activeCount(long workerId) {
        return jdbc.queryForObject("SELECT active_count FROM worker_profile WHERE id = ?", Integer.class, workerId);
    }

    private int totalActiveCount() {
        return jdbc.queryForObject("SELECT COALESCE(SUM(active_count), 0) FROM worker_profile", Integer.class);
    }

    private String statusOf(long orderId) {
        return jdbc.queryForObject("SELECT status FROM repair_order WHERE id = ?", String.class, orderId);
    }

    private int roundOf(long orderId) {
        return jdbc.queryForObject("SELECT repair_round FROM repair_order WHERE id = ?", Integer.class, orderId);
    }

    private Long workerOf(long orderId) {
        return jdbc.queryForObject("SELECT worker_id FROM repair_order WHERE id = ?", Long.class, orderId);
    }
}
