package com.dhu.fix.modules.sla;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.TransitionCommand;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.sla.contracts.SlaDeadline;
import com.dhu.fix.modules.sla.contracts.SlaRuleService;
import com.dhu.fix.modules.sla.controller.SlaAdminController;
import com.dhu.fix.modules.sla.dto.SlaEventQuery;
import com.dhu.fix.modules.sla.dto.SlaRuleUpdateRequest;
import com.dhu.fix.modules.sla.service.impl.SlaEventServiceImpl;
import com.dhu.fix.modules.sla.spi.DispatchResult;
import com.dhu.fix.modules.sla.task.SlaScanTask;
import com.dhu.fix.modules.sla.vo.SlaRuleVO;
import com.dhu.fix.modules.stub.InMemoryWorkOrderStub;
import com.dhu.fix.modules.stub.InMemoryWorkOrderStub.StubOrder;
import com.dhu.fix.modules.stub.M4ActiveProfilesResolver;
import com.dhu.fix.modules.stub.M4TestSupportConfig;
import com.dhu.fix.modules.stub.MutableTestClock;
import com.dhu.fix.modules.stub.TestIdentityStub;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * EXP-M4-01 & EXP-M4-02：固定 Clock 扫描幂等、RETRY_WAIT 指数退避恢复、跨轮重派上限、并发接单竞态及规则版本隔离测试。
 */
@SpringBootTest(properties = "dhu-fix.m4.scheduling.enabled=false")
@ActiveProfiles(resolver = M4ActiveProfilesResolver.class)
@Import(M4TestSupportConfig.class)
class SlaIdempotencyIT {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MutableTestClock clock;
    @Autowired
    private TestIdentityStub identityStub;
    @Autowired
    private InMemoryWorkOrderStub workOrderStub;
    @Autowired
    private SlaRuleService slaRuleService;
    @Autowired
    private SlaAdminController slaAdminController;
    @Autowired
    private SlaScanTask slaScanTask;
    @Autowired
    private SlaEventServiceImpl slaEventService;
    @Autowired
    private com.dhu.fix.modules.sla.mapper.SlaEventMapper slaEventMapper;
    @Autowired
    private com.dhu.fix.modules.sla.service.impl.SlaRuleServiceImpl slaRuleServiceImpl;
    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.dhu.fix.modules.sla.spi.SlaDispatchGateway> dispatchGatewayProvider;
    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway> directoryGatewayProvider;
    @Autowired
    private com.dhu.fix.modules.notification.contracts.NotificationService notificationService;

    private static final Instant T0 = Instant.parse("2026-12-10T08:00:00Z");

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM sla_event");
        jdbc.update("DELETE FROM notification");
        jdbc.update("DELETE FROM repair_acceptance");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM campus_location");
        jdbc.update("DELETE FROM sla_rule WHERE version > 1");
        jdbc.update("UPDATE sla_rule SET enabled = TRUE WHERE version = 1");

        clock.setInstant(T0);
        workOrderStub.clear();
        identityStub.clear();
        identityStub.registerWorker(101L, 3001L);
        identityStub.registerWorker(102L, 3002L);
        identityStub.registerCampusAdmins(1L, List.of(9001L));
        identityStub.registerAdminCampuses(9001L, List.of(1L));
        identityStub.setActor(1L, RoleCodes.SYS_ADMIN);
    }

    @Test
    void shouldVersionSlaRulesAndRestrictUpdateToSysAdmin() {
        SlaDeadline v1 = slaRuleService.resolve("URGENT", "ACCEPT", T0);
        assertThat(v1.ruleVersion()).isEqualTo(1);
        assertThat(v1.deadline()).isEqualTo(T0.plus(Duration.ofMinutes(15)));

        // LOGISTICS_ADMIN 不可修改全局服务时限规则 -> 403
        identityStub.setActor(9001L, RoleCodes.LOGISTICS_ADMIN);
        assertThatThrownBy(() -> slaAdminController.publishRule(new SlaRuleUpdateRequest("URGENT", 20, 100)))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException biz = (BusinessException) ex;
                    assertThat(biz.getCode()).isEqualTo(403);
                    assertThat(biz.getMessage()).isEqualTo("仅系统管理员可修改全局服务时限规则");
                });

        // SYS_ADMIN 发布 v2，停用 v1
        identityStub.setActor(1L, RoleCodes.SYS_ADMIN);
        SlaRuleVO v2 = slaAdminController.publishRule(new SlaRuleUpdateRequest("URGENT", 20, 100)).data();
        assertThat(v2.version()).isEqualTo(2);
        assertThat(v2.acceptMinutes()).isEqualTo(20);

        SlaDeadline resolvedV2 = slaRuleService.resolve("URGENT", "ACCEPT", T0);
        assertThat(resolvedV2.ruleVersion()).isEqualTo(2);
        assertThat(resolvedV2.deadline()).isEqualTo(T0.plus(Duration.ofMinutes(20)));
    }

    @Test
    void exp01SceneAShouldBeIdempotentAcrossThreeFixedClockScans() {
        workOrderStub.saveOrder(candidate(101L, 1L, "ASSIGNED", 1, 3L, "07:30:00Z", "07:45:00Z"));
        workOrderStub.saveOrder(candidate(102L, 1L, "ASSIGNED", 1, 2L, "07:50:00Z", "08:05:00Z"));
        workOrderStub.saveOrder(candidate(103L, 1L, "PROCESSING", 1, 4L, "05:30:00Z", "07:30:00Z"));
        workOrderStub.saveOrder(candidate(104L, 1L, "COMPLETED", 1, 5L, "04:00:00Z", "06:00:00Z"));
        workOrderStub.saveOrder(candidate(105L, 1L, "ASSIGNED", 1, 3L, "07:00:00Z", "07:15:00Z"));
        workOrderStub.saveOrder(candidate(106L, 1L, "TO_ASSIGN", 1, 2L, "03:50:00Z", null));
        StubOrder o107 = new StubOrder(107L, 2001L, 101L, "TO_ACCEPT", 5L, 1);
        o107.phaseStartedAt = Instant.parse("2026-12-09T07:50:00Z");
        workOrderStub.saveOrder(o107);

        // 预先登记 105:1:3:ACCEPT_TIMEOUT (REASSIGNED)
        jdbc.update("INSERT INTO sla_event (order_id, repair_round, event_key, phase_version, event_type, status, "
                + "retry_count, next_retry_at, deadline, detected_at, created_at, updated_at) "
                + "VALUES (105, 1, '105:1:3:ACCEPT_TIMEOUT', 3, 'ACCEPT_TIMEOUT', 'REASSIGNED', 0, NULL, ?, ?, ?, ?)",
                ts("2026-12-10T07:15:00Z"), ts("2026-12-10T07:16:00Z"), ts("2026-12-10T07:16:00Z"), ts("2026-12-10T07:16:00Z"));

        // 固定时钟连续扫描 3 次
        slaScanTask.scan();
        long eventCountAfter1 = jdbc.queryForObject("SELECT COUNT(1) FROM sla_event", Long.class);
        long notifCountAfter1 = jdbc.queryForObject("SELECT COUNT(1) FROM notification", Long.class);

        slaScanTask.scan();
        slaScanTask.scan();
        long eventCountAfter3 = jdbc.queryForObject("SELECT COUNT(1) FROM sla_event", Long.class);
        long notifCountAfter3 = jdbc.queryForObject("SELECT COUNT(1) FROM notification", Long.class);

        assertThat(eventCountAfter3).isEqualTo(eventCountAfter1);
        assertThat(notifCountAfter3).isEqualTo(notifCountAfter1);

        assertThat(statusOf("101:1:3:ACCEPT_TIMEOUT")).isEqualTo("REASSIGNED");
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM sla_event WHERE order_id IN (102, 104)", Long.class)).isZero();
        assertThat(statusOf("103:1:4:REPAIR_TIMEOUT")).isEqualTo("NOTIFIED");
        assertThat(workOrderStub.getOrder(103L).status).isEqualTo("PROCESSING"); // 绝不中断维修
        assertThat(statusOf("105:1:3:ACCEPT_TIMEOUT")).isEqualTo("REASSIGNED");
        assertThat(statusOf("106:1:v2:w1:TO_ASSIGN_REMIND")).isEqualTo("NOTIFIED");
        assertThat(statusOf("107:1:v5:w1:TO_ACCEPT_REMIND")).isEqualTo("NOTIFIED");
    }

    @Test
    void exp01SceneBShouldBackoffOnTransientErrorsAndFailAfterThreeAttempts() {
        // Order-108：前 2 次抛出 503，第 3 次成功
        workOrderStub.saveOrder(candidate(108L, 1L, "ASSIGNED", 1, 3L, "07:30:00Z", "07:45:00Z"));
        workOrderStub.enqueueDispatchScript(108L, () -> { throw new BusinessException(503, "M2 transient 503 #1"); });
        workOrderStub.enqueueDispatchScript(108L, () -> { throw new BusinessException(503, "M2 transient 503 #2"); });
        workOrderStub.enqueueDispatchScript(108L, () -> new DispatchResult(true, 102L, 4L, "ASSIGNED"));

        // Order-109：连续 3 次失败 -> FAILED + 1 条管理员告警
        workOrderStub.saveOrder(candidate(109L, 1L, "ASSIGNED", 1, 3L, "07:30:00Z", "07:45:00Z"));
        workOrderStub.enqueueDispatchScript(109L, () -> { throw new BusinessException(503, "503 #1"); });
        workOrderStub.enqueueDispatchScript(109L, () -> { throw new BusinessException(503, "503 #2"); });
        workOrderStub.enqueueDispatchScript(109L, () -> { throw new BusinessException(503, "503 #3"); });

        // T0 扫描：第 1 次失败 -> RETRY_WAIT (retry_count=1, next=T0+2m)
        slaScanTask.scan();
        assertThat(statusOf("108:1:3:ACCEPT_TIMEOUT")).isEqualTo("RETRY_WAIT");
        assertThat(retryCountOf("108:1:3:ACCEPT_TIMEOUT")).isEqualTo(1);

        // +1m：未到期，不重试
        clock.advance(Duration.ofMinutes(1));
        slaScanTask.scan();
        assertThat(retryCountOf("108:1:3:ACCEPT_TIMEOUT")).isEqualTo(1);

        // +1m (= T0+2m)：第 2 次失败 -> RETRY_WAIT (retry_count=2, next=T0+6m)
        clock.advance(Duration.ofMinutes(1));
        slaScanTask.scan();
        assertThat(statusOf("108:1:3:ACCEPT_TIMEOUT")).isEqualTo("RETRY_WAIT");
        assertThat(retryCountOf("108:1:3:ACCEPT_TIMEOUT")).isEqualTo(2);

        // +4m (= T0+6m)：108 恢复成功 -> REASSIGNED；109 达 3 次失败 -> FAILED + 告警
        clock.advance(Duration.ofMinutes(4));
        slaScanTask.scan();
        assertThat(statusOf("108:1:3:ACCEPT_TIMEOUT")).isEqualTo("REASSIGNED");
        assertThat(statusOf("109:1:3:ACCEPT_TIMEOUT")).isEqualTo("FAILED");
        assertThat(retryCountOf("109:1:3:ACCEPT_TIMEOUT")).isEqualTo(3);

        Long alertCount = jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE event_key = 'sla:failed:109:1:3:ACCEPT_TIMEOUT' AND receiver_id = 9001",
                Long.class);
        assertThat(alertCount).isEqualTo(1L);
    }

    @Test
    void exp02SceneAShouldPreventOverwritingAcceptedOrderUnderConcurrency() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        int overwrittenCount = 0;
        try {
            for (int i = 0; i < 20; i++) {
                long orderId = 2000L + i;
                jdbc.update("DELETE FROM sla_event WHERE order_id = ?", orderId);
                StubOrder order = candidate(orderId, 1L, "ASSIGNED", 1, 3L, "07:30:00Z", "07:45:00Z");
                workOrderStub.saveOrder(order);

                CountDownLatch startGate = new CountDownLatch(1);
                Future<?> fSla = pool.submit(() -> {
                    startGate.await();
                    slaEventService.scanAcceptTimeouts(T0);
                    slaEventService.processDueEvents(T0);
                    return null;
                });
                Future<?> fAccept = pool.submit(() -> {
                    startGate.await();
                    try {
                        workOrderStub.transition(new TransitionCommand(orderId, 3L, OrderAction.ACCEPT, null, null),
                                new Actor(3001L, Set.of(RoleCodes.WORKER), false));
                    } catch (BusinessException ignored) {
                        // 重派先抢赢时，接单会收到 409 版本冲突，符合乐观锁预期
                    }
                    return null;
                });
                startGate.countDown();
                fSla.get();
                fAccept.get();

                String eventStatus = jdbc.query(
                        "SELECT status FROM sla_event WHERE event_key = ?",
                        rs -> rs.next() ? rs.getString("status") : null,
                        orderId + ":1:3:ACCEPT_TIMEOUT");
                if ("PROCESSING".equals(workOrderStub.getOrder(orderId).status)
                        && eventStatus != null
                        && !"SKIPPED_CONFLICT".equals(eventStatus)) {
                    overwrittenCount++;
                }
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(overwrittenCount).isZero();
    }

    @Test
    void exp02SceneBAndCShouldDelegateReassignCapToM2AuthorityAndResetAfterRework() {
        // 场景 B：由 M2 权威计数 (consecutiveTimeoutReassigns=2) 返回 MAX_RETRY_EXCEEDED -> M4 标记 ESCALATED
        StubOrder o202 = candidate(202L, 1L, "ASSIGNED", 3, 7L, "07:30:00Z", "07:45:00Z");
        o202.consecutiveTimeoutReassigns = 2;
        workOrderStub.saveOrder(o202);
        insertReassignedEvent(202L, 1, 3L);
        insertReassignedEvent(202L, 2, 5L);

        slaScanTask.scan();
        assertThat(statusOf("202:3:7:ACCEPT_TIMEOUT")).isEqualTo("ESCALATED");
        assertThat(workOrderStub.getOrder(202L).repairRound).isEqualTo(3);

        // 场景 C：即使 M4 历史已有 2 条 REASSIGNED，但工单经历返修/权威计数清零 (consecutiveTimeoutReassigns=0) 时，M4 不得二次拦截
        StubOrder o203 = candidate(203L, 1L, "ASSIGNED", 4, 10L, "07:30:00Z", "07:45:00Z");
        o203.consecutiveTimeoutReassigns = 0;
        workOrderStub.saveOrder(o203);
        insertReassignedEvent(203L, 1, 3L);
        insertReassignedEvent(203L, 2, 5L);

        slaScanTask.scan();
        assertThat(statusOf("203:4:10:ACCEPT_TIMEOUT")).isEqualTo("REASSIGNED");
    }

    @Test
    void shouldFilterSlaEventsByCampusForLogisticsAdmin() throws Exception {
        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES (1, NULL, 1, '松江校区')");
        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES (2, NULL, 1, '延安路校区')");
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, priority, status, version, repair_round) "
                + "VALUES (701, 'WX-701', 2001, 101, 1, 1, 1, 'Lighting 100%', 'NORMAL', 'ASSIGNED', 1, 1)");
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, priority, status, version, repair_round) "
                + "VALUES (702, 'WX-702', 2001, 101, 1, 2, 2, 'Lighting 100%', 'NORMAL', 'ASSIGNED', 1, 1)");
        insertReassignedEvent(701L, 1, 1L);
        insertReassignedEvent(702L, 1, 1L);

        identityStub.setActor(9001L, RoleCodes.LOGISTICS_ADMIN);
        var campus1Page = slaAdminController.listEvents(new SlaEventQuery(null, null, null, null, 1, 20, null)).data();
        assertThat(campus1Page.total()).isEqualTo(1L);
        assertThat(campus1Page.records().get(0).orderId()).isEqualTo(701L);
        assertThat(campus1Page.schedulingEnabled()).isFalse();

        insertReassignedEvent(701L, 2, 2L);
        var mvc = MockMvcBuilders.standaloneSetup(slaAdminController).build();
        for (String keyword : List.of("wx-701", "  Lighting 100%  ")) {
            mvc.perform(get("/api/admin/sla-events").param("keyword", keyword)
                            .param("eventType", "ACCEPT_TIMEOUT").param("status", "REASSIGNED")
                            .param("campusId", "1").param("page", "2").param("size", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(2))
                    .andExpect(jsonPath("$.data.page").value(2))
                    .andExpect(jsonPath("$.data.records.length()").value(1))
                    .andExpect(jsonPath("$.data.records[0].repairRound").value(1))
                    .andExpect(jsonPath("$.data.records[0].orderNo").value("WX-701"))
                    .andExpect(jsonPath("$.data.records[0].orderTitle").value("Lighting 100%"))
                    .andExpect(jsonPath("$.data.schedulingEnabled").value(false));
        }
        mvc.perform(get("/api/admin/sla-events").param("keyword", "wx-702"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(get("/api/admin/sla-events").param("keyword", "100_"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(get("/api/admin/sla-events").param("orderId", "701"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(2));

        // 越界请求校区 2 -> 403
        assertThatThrownBy(() -> slaAdminController.listEvents(new SlaEventQuery(null, null, null, 2L, 1, 20, null)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);
    }

    @Test
    void shouldSkipStaleReminderEventWhenOrderAlreadyTransitioned() {
        // 登记一条 PENDING 的 TO_ACCEPT_REMIND，但工单实际已变为 COMPLETED
        workOrderStub.saveOrder(candidate(801L, 1L, "COMPLETED", 1, 6L, "07:00:00Z", null));
        jdbc.update("INSERT INTO sla_event (order_id, repair_round, event_key, phase_version, event_type, status, "
                + "retry_count, next_retry_at, deadline, detected_at, created_at, updated_at) "
                + "VALUES (801, 1, '801:1:v6:w1:TO_ACCEPT_REMIND', 1, 'TO_ACCEPT_REMIND', 'PENDING', 0, ?, ?, ?, ?, ?)",
                ts("2026-12-10T07:59:00Z"), ts("2026-12-10T07:50:00Z"),
                ts("2026-12-10T07:59:00Z"), ts("2026-12-10T07:59:00Z"), ts("2026-12-10T07:59:00Z"));

        slaEventService.processDueEvents(T0);

        assertThat(statusOf("801:1:v6:w1:TO_ACCEPT_REMIND")).isEqualTo("SKIPPED_CONFLICT");
        Long notifCount = jdbc.queryForObject("SELECT COUNT(1) FROM notification WHERE order_id = 801", Long.class);
        assertThat(notifCount).isZero();
    }

    @Test
    void shouldNotMarkNotifiedWithZeroDeliveredAndShouldRetryOnQueryFailureAndDifferentiateReentry() {
        // 1. TO_ASSIGN_REMIND 但校区无管理员 -> 不得标 NOTIFIED，应进入 RETRY_WAIT
        identityStub.registerCampusAdmins(1L, List.of());
        workOrderStub.saveOrder(candidate(802L, 1L, "TO_ASSIGN", 1, 2L, "03:00:00Z", null));
        slaScanTask.scan();
        assertThat(statusOf("802:1:v2:w1:TO_ASSIGN_REMIND")).isEqualTo("RETRY_WAIT");

        // 2. 同轮次退出 TO_ASSIGN 再重新进入 TO_ASSIGN（version 变为 4）-> 新键触发新提醒，不与旧键碰撞
        identityStub.registerCampusAdmins(1L, List.of(9001L));
        StubOrder reentered = candidate(802L, 1L, "TO_ASSIGN", 1, 4L, "03:00:00Z", null);
        workOrderStub.saveOrder(reentered);
        slaScanTask.scan();
        assertThat(statusOf("802:1:v4:w1:TO_ASSIGN_REMIND")).isEqualTo("NOTIFIED");

        // 3. 查询工单抛出异常时绝不吞异常转空，必须进入 RETRY_WAIT
        com.dhu.fix.modules.sla.spi.SlaOrderQueryGateway failingGateway = new com.dhu.fix.modules.sla.spi.SlaOrderQueryGateway() {
            @Override
            public List<com.dhu.fix.modules.sla.spi.SlaOrderCandidate> findSlaCandidates(String status, Instant deadlineBeforeOrNull, int page, int size) {
                return List.of();
            }

            @Override
            public java.util.Optional<com.dhu.fix.modules.sla.spi.SlaOrderCandidate> findByOrderId(long orderId) {
                throw new IllegalStateException("M2 query transient error");
            }
        };
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<com.dhu.fix.modules.sla.spi.SlaOrderQueryGateway> failingProvider =
                org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        org.mockito.Mockito.when(failingProvider.getIfAvailable()).thenReturn(failingGateway);
        SlaEventServiceImpl isolatedSla = new SlaEventServiceImpl(
                slaEventMapper, slaRuleServiceImpl, failingProvider, dispatchGatewayProvider, directoryGatewayProvider, notificationService,
                org.mockito.Mockito.mock(com.dhu.fix.modules.notification.task.OrderFlowNotificationCompensator.class));
        jdbc.update("INSERT INTO sla_event (order_id, repair_round, event_key, phase_version, event_type, status, "
                + "retry_count, next_retry_at, deadline, detected_at, created_at, updated_at) "
                + "VALUES (803, 1, '803:1:v2:w1:TO_ACCEPT_REMIND', 1, 'TO_ACCEPT_REMIND', 'PENDING', 0, ?, ?, ?, ?, ?)",
                ts("2026-12-10T07:59:00Z"), ts("2026-12-10T07:50:00Z"),
                ts("2026-12-10T07:59:00Z"), ts("2026-12-10T07:59:00Z"), ts("2026-12-10T07:59:00Z"));
        isolatedSla.processDueEvents(T0);
        assertThat(statusOf("803:1:v2:w1:TO_ACCEPT_REMIND")).isEqualTo("RETRY_WAIT");
    }

    @Test
    void staleExecutorMustNotOverwriteReclaimedEventOrSendDuplicateFailureAlert() {
        // 1. 事件被执行者 A 在 T0 抢占（updated_at = T0）
        workOrderStub.saveOrder(candidate(804L, 1L, "ASSIGNED", 1, 3L, "07:30:00Z", "07:45:00Z"));
        jdbc.update("INSERT INTO sla_event (order_id, repair_round, event_key, phase_version, event_type, status, "
                + "retry_count, next_retry_at, deadline, detected_at, created_at, updated_at) "
                + "VALUES (804, 1, '804:1:3:ACCEPT_TIMEOUT', 3, 'ACCEPT_TIMEOUT', 'PENDING', 2, ?, ?, ?, ?, ?)",
                ts("2026-12-10T07:59:00Z"), ts("2026-12-10T07:45:00Z"),
                ts("2026-12-10T07:59:00Z"), ts("2026-12-10T07:59:00Z"), ts("2026-12-10T07:59:00Z"));
        Long eventId = jdbc.queryForObject(
                "SELECT id FROM sla_event WHERE event_key = '804:1:3:ACCEPT_TIMEOUT'", Long.class);
        Instant t2 = T0.plus(Duration.ofMinutes(6));

        // 模拟执行者 A 在调用 M2 期间阻塞超过 5 分钟，执行者 B 在 T0+6m 回收了同一 PROCESSING 租约
        workOrderStub.enqueueDispatchScript(804L, () -> {
            int reclaimed = slaEventMapper.claimForProcessing(eventId, t2, t2.minus(Duration.ofMinutes(5)));
            assertThat(reclaimed).isEqualTo(1);
            throw new BusinessException(503, "stale worker A timed out");
        });

        slaEventService.processDueEvents(T0);

        // 租约已归属 B（updated_at = T0+6m, status = PROCESSING），过期的 A 不得写回 FAILED 或发送失败告警
        assertThat(statusOf("804:1:3:ACCEPT_TIMEOUT")).isEqualTo("PROCESSING");
        assertThat(retryCountOf("804:1:3:ACCEPT_TIMEOUT")).isEqualTo(2);
        Long failedAlertCount = jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE event_key = 'sla:failed:804:1:3:ACCEPT_TIMEOUT'",
                Long.class);
        assertThat(failedAlertCount).isZero();

        // 2. 执行者 A 在被回收后即使返回正常分配结果，也不得把 B 持有的 PROCESSING 改写为 REASSIGNED
        workOrderStub.saveOrder(candidate(805L, 1L, "ASSIGNED", 1, 3L, "07:30:00Z", "07:45:00Z"));
        jdbc.update("INSERT INTO sla_event (order_id, repair_round, event_key, phase_version, event_type, status, "
                + "retry_count, next_retry_at, deadline, detected_at, created_at, updated_at) "
                + "VALUES (805, 1, '805:1:3:ACCEPT_TIMEOUT', 3, 'ACCEPT_TIMEOUT', 'PENDING', 0, ?, ?, ?, ?, ?)",
                ts("2026-12-10T07:59:00Z"), ts("2026-12-10T07:45:00Z"),
                ts("2026-12-10T07:59:00Z"), ts("2026-12-10T07:59:00Z"), ts("2026-12-10T07:59:00Z"));
        Long eventId805 = jdbc.queryForObject(
                "SELECT id FROM sla_event WHERE event_key = '805:1:3:ACCEPT_TIMEOUT'", Long.class);
        workOrderStub.enqueueDispatchScript(805L, () -> {
            assertThat(slaEventMapper.claimForProcessing(eventId805, t2, t2.minus(Duration.ofMinutes(5)))).isEqualTo(1);
            return new DispatchResult(true, 102L, 4L, "ASSIGNED");
        });

        slaEventService.processDueEvents(T0);

        assertThat(statusOf("805:1:3:ACCEPT_TIMEOUT")).isEqualTo("PROCESSING");
    }

    private StubOrder candidate(long id, long campusId, String status, int round, long version, String startTime, String deadlineTime) {
        StubOrder o = new StubOrder(id, 2001L, 101L, status, version, round);
        o.campusId = campusId;
        o.phaseStartedAt = Instant.parse("2026-12-10T" + startTime);
        o.deadline = deadlineTime == null ? null : Instant.parse("2026-12-10T" + deadlineTime);
        return o;
    }

    private void insertReassignedEvent(long orderId, int round, long phaseVersion) {
        String key = orderId + ":" + round + ":" + phaseVersion + ":ACCEPT_TIMEOUT";
        jdbc.update("INSERT INTO sla_event (order_id, repair_round, event_key, phase_version, event_type, status, "
                + "retry_count, next_retry_at, deadline, detected_at, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, 'ACCEPT_TIMEOUT', 'REASSIGNED', 0, NULL, ?, ?, ?, ?)",
                orderId, round, key, phaseVersion, ts("2026-12-10T07:00:00Z"),
                ts("2026-12-10T07:01:00Z"), ts("2026-12-10T07:01:00Z"), ts("2026-12-10T07:01:00Z"));
    }

    private String statusOf(String eventKey) {
        return jdbc.queryForObject("SELECT status FROM sla_event WHERE event_key = ?", String.class, eventKey);
    }

    private int retryCountOf(String eventKey) {
        return jdbc.queryForObject("SELECT retry_count FROM sla_event WHERE event_key = ?", Integer.class, eventKey);
    }

    private java.sql.Timestamp ts(String iso) {
        return java.sql.Timestamp.from(Instant.parse(iso));
    }
}
