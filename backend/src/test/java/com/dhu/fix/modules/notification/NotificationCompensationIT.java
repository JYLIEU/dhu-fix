package com.dhu.fix.modules.notification;

import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.evaluation.controller.EvaluationController;
import com.dhu.fix.modules.evaluation.dto.InspectionSubmitRequest;
import com.dhu.fix.modules.notification.controller.NotificationController;
import com.dhu.fix.modules.notification.dto.NotificationQuery;
import com.dhu.fix.modules.notification.spi.OrderFlowView;
import com.dhu.fix.modules.notification.task.OrderFlowNotificationCompensator;
import com.dhu.fix.modules.notification.vo.NotificationVO;
import com.dhu.fix.modules.stub.InMemoryUrgeRateLimitStub;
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

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * EXP-M4-05：统一 event_key 去重、停机 2h 水位线补扫、MVCC 迟提交空洞恢复及催办限流集成测试。
 */
@SpringBootTest(properties = "dhu-fix.m4.scheduling.enabled=false")
@ActiveProfiles(resolver = M4ActiveProfilesResolver.class)
@Import(M4TestSupportConfig.class)
class NotificationCompensationIT {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MutableTestClock clock;
    @Autowired
    private TestIdentityStub identityStub;
    @Autowired
    private InMemoryWorkOrderStub workOrderStub;
    @Autowired
    private InMemoryUrgeRateLimitStub rateLimitStub;
    @Autowired
    private EvaluationController evaluationController;
    @Autowired
    private NotificationController notificationController;
    @Autowired
    private com.dhu.fix.modules.notification.service.impl.NotificationServiceImpl notificationService;
    @Autowired
    private OrderFlowNotificationCompensator compensator;

    private static final Instant T0 = Instant.parse("2026-12-10T08:00:00Z");

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM notification");
        jdbc.update("DELETE FROM repair_acceptance");
        jdbc.update("DELETE FROM operation_log");
        clock.setInstant(T0);
        workOrderStub.clear();
        identityStub.clear();
        rateLimitStub.clear();
        compensator.resetWatermarkForColdStart();

        identityStub.registerWorker(101L, 3001L);
        identityStub.registerCampusAdmins(1L, List.of(9001L, 9002L));
        identityStub.setActor(2001L, RoleCodes.REPORTER);
    }

    @Test
    void sceneAShouldDeduplicateBetweenAfterCommitAndCompensatorAndSkipOnRollback() {
        // 1. 回滚事务不得生成幽灵通知
        workOrderStub.saveOrder(new StubOrder(300L, 2001L, 101L, "TO_ACCEPT", 5L, 1));
        workOrderStub.setFailTransition(true);
        assertThatThrownBy(() -> evaluationController.submitInspection(
                300L, new InspectionSubmitRequest(5L, true, "ok")))
                .isInstanceOf(BusinessException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM notification WHERE order_id = 300", Long.class)).isZero();

        // 2. 正常提交后生成实时 AFTER_COMMIT 通知，随后补偿器扫描同一流转记录 -> 严格仅 1 条
        workOrderStub.setFailTransition(false);
        workOrderStub.saveOrder(new StubOrder(301L, 2001L, 101L, "TO_ACCEPT", 5L, 1));
        evaluationController.submitInspection(301L, new InspectionSubmitRequest(5L, true, "通过"));

        Long afterRealtime = jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE event_key = 'order:301:v6:ACCEPT_RESULT' AND receiver_id = 3001",
                Long.class);
        assertThat(afterRealtime).isEqualTo(1L);

        compensator.compensateMissedNotifications();

        Long afterCompensate = jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE event_key = 'order:301:v6:ACCEPT_RESULT' AND receiver_id = 3001",
                Long.class);
        assertThat(afterCompensate).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "SELECT content FROM notification WHERE event_key = 'order:301:v6:ACCEPT_RESULT' AND receiver_id = 3001",
                String.class)).isEqualTo("工单#301已验收通过。");
    }

    @Test
    void sceneBShouldRecoverAllMissedFlowsAfterTwoHourDowntimeWithZeroDuplicates() {
        for (int i = 1; i <= 10; i++) {
            Instant occurredAt = T0.minus(Duration.ofMinutes(120 - i * 10L));
            workOrderStub.addFlow(new OrderFlowView(
                    100L + i, 400L + i, 2L, 1,
                    "COMPLETE_REPAIR", "PROCESSING", "TO_ACCEPT",
                    3001L, 2001L, 1L, 101L, 101L, occurredAt, null
            ));
        }

        compensator.compensateMissedNotifications();
        Long countFirstRun = jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE receiver_id = 2001 AND order_id BETWEEN 401 AND 410",
                Long.class);
        assertThat(countFirstRun).isEqualTo(10L);

        // 连续再扫 2 次 -> 0 新增重复
        compensator.compensateMissedNotifications();
        compensator.compensateMissedNotifications();
        Long countAfterRescans = jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE receiver_id = 2001 AND order_id BETWEEN 401 AND 410",
                Long.class);
        assertThat(countAfterRescans).isEqualTo(10L);
    }

    @Test
    void sceneCShouldRecoverLateCommittedMvccFlowGap() {
        // T0-40s 的稳定流转先推进水位线到 1000
        workOrderStub.addFlow(new OrderFlowView(
                1000L, 500L, 2L, 1,
                "COMPLETE_REPAIR", "PROCESSING", "TO_ACCEPT",
                3001L, 2001L, 1L, 101L, 101L, T0.minusSeconds(40), null
        ));
        // T0 时刻并发事务：flow_id=1002 先提交可见，flow_id=1001 暂未提交
        workOrderStub.addFlow(new OrderFlowView(
                1002L, 502L, 2L, 1,
                "COMPLETE_REPAIR", "PROCESSING", "TO_ACCEPT",
                3001L, 2001L, 1L, 101L, 101L, T0, null
        ));

        compensator.compensateMissedNotifications();
        assertThat(compensator.getStableFlowWatermark()).isEqualTo(1000L);
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM notification WHERE order_id = 502", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM notification WHERE order_id = 501", Long.class)).isZero();

        // flow_id=1001 迟提交，推进时钟 35 秒超过 30s 安全滞后窗口后再次扫描
        workOrderStub.addFlow(new OrderFlowView(
                1001L, 501L, 2L, 1,
                "COMPLETE_REPAIR", "PROCESSING", "TO_ACCEPT",
                3001L, 2001L, 1L, 101L, 101L, T0.minusSeconds(1), null
        ));
        clock.advance(Duration.ofSeconds(35));

        compensator.compensateMissedNotifications();
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM notification WHERE order_id = 501", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM notification WHERE order_id = 502", Long.class)).isEqualTo(1L);
        assertThat(compensator.getStableFlowWatermark()).isEqualTo(1002L);
    }

    @Test
    void shouldEnforceUrgeRulesRateLimitAndNotificationReadApis() {
        // 1. TO_ACCEPT 状态禁止催办 -> 409
        workOrderStub.saveOrder(new StubOrder(601L, 2001L, 101L, "TO_ACCEPT", 1L, 1));
        assertThatThrownBy(() -> notificationController.urge(601L))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        // 2. PROCESSING 状态催办通知指派维修人员；30 分钟内第 2 次返回 429；限流故障返回 503
        StubOrder processing = new StubOrder(602L, 2001L, 101L, "PROCESSING", 1L, 1);
        workOrderStub.saveOrder(processing);
        notificationController.urge(602L);

        assertThatThrownBy(() -> notificationController.urge(602L))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(429);

        // 推进 31 分钟且模拟限流不可用 -> 503
        clock.advance(Duration.ofMinutes(31));
        rateLimitStub.setUnavailable(true);
        assertThatThrownBy(() -> notificationController.urge(602L))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(503);
        rateLimitStub.setUnavailable(false);

        // 3. 切换为维修人员查询未读角标、分页并幂等标记已读；他人点击返回 404
        identityStub.setActor(3001L, RoleCodes.WORKER);
        assertThat(notificationController.unreadCount().data().get("unreadCount")).isEqualTo(1L);
        var page = notificationController.list(new NotificationQuery(true, "URGE", 1, 20)).data();
        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.records().get(0).content()).isEqualTo("工单#602收到催办请求，请及时处理并更新维修进度。");
        long nid = page.records().get(0).id();

        NotificationVO readVo = notificationController.markRead(nid).data();
        assertThat(readVo.read()).isTrue();
        // 幂等再标一次
        assertThat(notificationController.markRead(nid).data().read()).isTrue();
        assertThat(notificationController.unreadCount().data().get("unreadCount")).isZero();

        identityStub.setActor(2001L, RoleCodes.REPORTER);
        assertThatThrownBy(() -> notificationController.markRead(nid))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(404);

        // 4. 3 级位置 locationId=101 -> campusId=1 在 TO_ASSIGN 状态催办：
        //    当暂无管理员时不消耗限流配额（409），配置校区管理员后可立即成功催办
        StubOrder toAssign = new StubOrder(603L, 2001L, null, "TO_ASSIGN", 1L, 1);
        toAssign.locationId = 101L;
        workOrderStub.saveOrder(toAssign);
        identityStub.registerLocationCampus(101L, 1L);
        identityStub.registerCampusAdmins(1L, List.of());

        assertThatThrownBy(() -> notificationController.urge(603L))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        identityStub.registerCampusAdmins(1L, List.of(9001L, 9002L));
        notificationController.urge(603L);
        Long adminUrgeCount = jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = 603 AND type = 'URGE' AND receiver_id IN (9001, 9002)",
                Long.class);
        assertThat(adminUrgeCount).isEqualTo(2L);
        assertThat(jdbc.queryForObject(
                "SELECT content FROM notification WHERE order_id = 603 AND type = 'URGE' AND receiver_id = 9001",
                String.class)).isEqualTo("工单#603收到催办请求，请及时处理。");
    }

    @Test
    void shouldNotifyReporterEvenWhenDirectoryMissingAndRecoverLateCommitBeyond50Ids() {
        // 1. 无 IdentityDirectoryGateway Bean 时，COMPLETE_REPAIR 仍必须向已知 reporterId 补发通知
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway> emptyDir =
                org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        org.mockito.Mockito.when(emptyDir.getIfAvailable()).thenReturn(null);
        org.springframework.beans.factory.support.StaticListableBeanFactory bf =
                new org.springframework.beans.factory.support.StaticListableBeanFactory();
        bf.addBean("flowGw", workOrderStub);
        OrderFlowNotificationCompensator dirAbsentCompensator = new OrderFlowNotificationCompensator(
                bf.getBeanProvider(com.dhu.fix.modules.notification.spi.OrderFlowQueryGateway.class),
                emptyDir,
                notificationService,
                clock
        );
        workOrderStub.addFlow(new OrderFlowView(
                2001L, 701L, 2L, 1,
                "COMPLETE_REPAIR", "PROCESSING", "TO_ACCEPT",
                3001L, 2001L, 1L, 101L, 101L, T0.minusSeconds(60), null
        ));
        dirAbsentCompensator.compensateMissedNotifications();
        Long reporterCount = jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = 701 AND receiver_id = 2001", Long.class);
        assertThat(reporterCount).isEqualTo(1L);

        // 2. 超过 50 个后续 flow ID 的长事务迟提交，通过全窗口复核仍可找回
        compensator.resetWatermarkForColdStart();
        workOrderStub.clear();
        jdbc.update("DELETE FROM notification");
        for (long fid = 3001L; fid <= 3060L; fid++) {
            if (fid == 3002L) {
                continue; // 模拟 flow 3002 长事务暂未提交
            }
            workOrderStub.addFlow(new OrderFlowView(
                    fid, 8000L + fid, 2L, 1,
                    "COMPLETE_REPAIR", "PROCESSING", "TO_ACCEPT",
                    3001L, 2001L, 1L, 101L, 101L, T0.minusSeconds(40), null
            ));
        }
        compensator.compensateMissedNotifications();
        assertThat(compensator.getStableFlowWatermark()).isEqualTo(3060L);

        // 此时 3002 迟提交，已超出 50 条重叠回看窗口（3060 - 50 = 3010 > 3002）
        workOrderStub.addFlow(new OrderFlowView(
                3002L, 8000L + 3002L, 2L, 1,
                "COMPLETE_REPAIR", "PROCESSING", "TO_ACCEPT",
                3001L, 2001L, 1L, 101L, 101L, T0.minusSeconds(35), null
        ));
        clock.advance(Duration.ofMinutes(11));
        compensator.compensateMissedNotifications();

        Long lateCount = jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = ?", Long.class, 8000L + 3002L);
        assertThat(lateCount).isEqualTo(1L);
    }

    @Test
    void shouldPersistBatchAndAllReadAcrossPagesWithoutTouchingOtherUsersOrEventKeys() {
        identityStub.setActor(2001L, RoleCodes.REPORTER);
        for (int i = 1; i <= 25; i++) {
            notificationService.persistIdempotently(new com.dhu.fix.modules.notification.contracts.NotificationCommand(
                    "sys:page:" + i, 2001L, null, "SYSTEM", "分页消息-" + i));
        }
        notificationService.persistIdempotently(new com.dhu.fix.modules.notification.contracts.NotificationCommand(
                "sys:other:1", 3001L, null, "SYSTEM", "其他账号消息"));

        var page1 = notificationController.list(new NotificationQuery(null, null, 1, 20)).data();
        var page2 = notificationController.list(new NotificationQuery(null, null, 2, 20)).data();
        assertThat(page1.total()).isEqualTo(25L);
        assertThat(page1.records()).hasSize(20);
        assertThat(page2.records()).hasSize(5);

        List<Long> batchIds = List.of(page1.records().get(0).id(), page1.records().get(1).id());
        var batchRes = notificationController.markBatchRead(
                new com.dhu.fix.modules.notification.dto.NotificationBatchReadRequest(batchIds)).data();
        assertThat(batchRes.updatedCount()).isEqualTo(2);
        assertThat(batchRes.unreadCount()).isEqualTo(23L);

        // 跨账号混入他人通知 ID -> 整批拒绝，不修改任何记录
        identityStub.setActor(3001L, RoleCodes.WORKER);
        long otherId = notificationController.list(new NotificationQuery(null, null, 1, 20)).data().records().get(0).id();
        identityStub.setActor(2001L, RoleCodes.REPORTER);
        long thirdId = page1.records().get(2).id();
        assertThatThrownBy(() -> notificationController.markBatchRead(
                new com.dhu.fix.modules.notification.dto.NotificationBatchReadRequest(List.of(thirdId, otherId))))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT read_at FROM notification WHERE id = ?", java.sql.Timestamp.class, thirdId))
                .isNull();

        // 一键已阅清理第 1 页和第 2 页剩余全部 23 条，且不影响 3001 的未读消息和 event_key
        var allRes = notificationController.markAllRead().data();
        assertThat(allRes.updatedCount()).isEqualTo(23);
        assertThat(allRes.unreadCount()).isZero();
        assertThat(notificationController.markAllRead().data().updatedCount()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM notification WHERE receiver_id = 2001", Long.class))
                .isEqualTo(25L);
        // 5. 失效历史派单补偿跳过，当前有效派单正常补发，多轮派单与重复补偿幂等
        workOrderStub.clear();
        jdbc.update("DELETE FROM notification");
        compensator.resetWatermarkForColdStart();

        identityStub.registerWorker(101L, 3001L);
        identityStub.registerWorker(102L, 3002L);
        identityStub.registerCampusAdmins(1L, List.of(9001L));

        // 5.1 已完成工单的历史 ASSIGN/CLAIM 不再补发
        StubOrder completedOrder = new StubOrder(901L, 2001L, 101L, "COMPLETED", 5L, 1);
        workOrderStub.saveOrder(completedOrder);
        workOrderStub.addFlow(new OrderFlowView(
                4001L, 901L, 2L, 1, "ASSIGN", "TO_ASSIGN", "ASSIGNED",
                9001L, 2001L, 1L, null, 101L, T0.minusSeconds(120), "人工派单"
        ));
        workOrderStub.addFlow(new OrderFlowView(
                4002L, 901L, 4L, 1, "COMPLETE_REPAIR", "PROCESSING", "TO_ACCEPT",
                3001L, 2001L, 1L, 101L, 101L, T0.minusSeconds(90), null
        ));

        // 5.2 同一维修人员多轮派单（工单 902：R1 v2 worker101 -> R1->R2 v3 REQUEUE_TIMEOUT -> R2 v4 worker102 超时重派
        //     -> R2->R3 v5 REQUEUE_TIMEOUT -> R3 v6 worker101 超时重派，当前状态 ASSIGNED/R3/v6/worker101）
        StubOrder multiRoundOrder = new StubOrder(902L, 2001L, 101L, "ASSIGNED", 6L, 3);
        workOrderStub.saveOrder(multiRoundOrder);
        workOrderStub.addFlow(new OrderFlowView(
                4011L, 902L, 2L, 1, "ASSIGN", "TO_ASSIGN", "ASSIGNED",
                9001L, 2001L, 1L, null, 101L, T0.minusSeconds(100), "人工派单"
        ));
        workOrderStub.addFlow(new OrderFlowView(
                4012L, 902L, 3L, 2, "REQUEUE_TIMEOUT", "ASSIGNED", "TO_ASSIGN",
                null, 2001L, 1L, 101L, null, T0.minusSeconds(80), "接单超时自动重派"
        ));
        workOrderStub.addFlow(new OrderFlowView(
                4013L, 902L, 4L, 2, "ASSIGN", "TO_ASSIGN", "ASSIGNED",
                null, 2001L, 1L, null, 102L, T0.minusSeconds(79), "超时重派"
        ));
        workOrderStub.addFlow(new OrderFlowView(
                4014L, 902L, 5L, 3, "REQUEUE_TIMEOUT", "ASSIGNED", "TO_ASSIGN",
                null, 2001L, 1L, 102L, null, T0.minusSeconds(60), "接单超时自动重派"
        ));
        workOrderStub.addFlow(new OrderFlowView(
                4015L, 902L, 6L, 3, "ASSIGN", "TO_ASSIGN", "ASSIGNED",
                null, 2001L, 1L, null, 101L, T0.minusSeconds(59), "超时重派"
        ));

        // 5.3 正常有效派单缺失时补发
        StubOrder activeClaimOrder = new StubOrder(903L, 2001L, 102L, "ASSIGNED", 2L, 1);
        workOrderStub.saveOrder(activeClaimOrder);
        workOrderStub.addFlow(new OrderFlowView(
                4021L, 903L, 2L, 1, "CLAIM", "TO_ASSIGN", "ASSIGNED",
                3002L, 2001L, 1L, null, 102L, T0.minusSeconds(50), null
        ));

        // 预先存在一条已发送的历史通知，补偿不得删除或重复投递
        notificationService.persistIdempotently(new com.dhu.fix.modules.notification.contracts.NotificationCommand(
                "order:901:v2:ASSIGN", 3001L, 901L, "ORDER_PROGRESS", "工单#901历史通知"));

        compensator.compensateMissedNotifications();
        compensator.compensateMissedNotifications();

        // 901: 保留已发送的历史通知 1 条，并补发 COMPLETE_REPAIR 给 2001（精简文案）
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = 901 AND event_key = 'order:901:v2:ASSIGN'",
                Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "SELECT content FROM notification WHERE order_id = 901 AND event_key = 'order:901:v4:COMPLETE_REPAIR'",
                String.class)).isEqualTo("工单#901已维修完成，请及时验收。");

        // 902: 失效的 v2 (worker101) 与 v4 (worker102) 不补发；v3/v5 任务解除及当前有效 v6 正常补发且无重复
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = 902 AND event_key = 'order:902:v2:ASSIGN'",
                Long.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = 902 AND event_key = 'sla:reassigned:902:1:2:ACCEPT_TIMEOUT'",
                Long.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = 902 AND event_key = 'sla:reassigned:902:2:4:ACCEPT_TIMEOUT' AND receiver_id = 3001",
                Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "SELECT content FROM notification WHERE order_id = 902 AND event_key = 'sla:reassigned:902:2:4:ACCEPT_TIMEOUT' AND receiver_id = 3001",
                String.class)).isEqualTo("工单#902因接单超时已自动改派给您，请及时接单。");
        assertThat(jdbc.queryForObject(
                "SELECT content FROM notification WHERE order_id = 902 AND event_key = 'order:902:v3:REQUEUE_TIMEOUT' AND receiver_id = 3001",
                String.class)).isEqualTo("工单#902因接单超时已改派给其他维修人员，该维修任务已解除。");

        // 903: 当前有效 CLAIM 正常补发精简文案
        assertThat(jdbc.queryForObject(
                "SELECT content FROM notification WHERE order_id = 903 AND event_key = 'order:903:v2:CLAIM' AND receiver_id = 3002",
                String.class)).isEqualTo("工单#903已分派给您，请前往维修工作台确认是否接单。");
        // 确认水位线未被失效历史派单阻塞，正常推进到最新稳定 ID 4021
        assertThat(compensator.getStableFlowWatermark()).isEqualTo(4021L);
    }
}
