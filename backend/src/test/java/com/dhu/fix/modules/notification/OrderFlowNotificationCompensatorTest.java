package com.dhu.fix.modules.notification;

import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.service.impl.NotificationServiceImpl;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.notification.spi.OrderFlowQueryGateway;
import com.dhu.fix.modules.notification.spi.OrderFlowView;
import com.dhu.fix.modules.notification.task.OrderFlowNotificationCompensator;
import com.dhu.fix.modules.sla.spi.SlaOrderCandidate;
import com.dhu.fix.modules.sla.spi.SlaOrderQueryGateway;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderFlowNotificationCompensatorTest {

    @Test
    void timeoutRequeueSeparatelyNotifiesTheReleasedWorkerAndCampusAdmin() {
        Instant now = Instant.parse("2026-12-13T10:00:00Z");
        OrderFlowView flow = new OrderFlowView(3L, 34L, 3L, 2,
                "REQUEUE_TIMEOUT", "ASSIGNED", "TO_ASSIGN", null, 2L, 1L, 4L, null,
                now.minusSeconds(60), "接单超时自动重派");
        OrderFlowQueryGateway flows = mock(OrderFlowQueryGateway.class);
        when(flows.listFlowsAfter(0L, 200)).thenReturn(List.of(flow));
        IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
        when(directory.findUserIdByWorkerId(4L)).thenReturn(OptionalLong.of(17L));
        when(directory.listAdminUserIdsByCampus(1L)).thenReturn(List.of(19L));
        NotificationServiceImpl notifications = mock(NotificationServiceImpl.class);
        OrderFlowNotificationCompensator compensator = new OrderFlowNotificationCompensator(
                provider(flows), provider(directory), notifications, Clock.fixed(now, ZoneOffset.UTC));

        compensator.compensateMissedNotifications();

        verify(notifications).persistIdempotently(new NotificationCommand("order:34:v3:REQUEUE_TIMEOUT",
                17L, 34L, "ORDER_PROGRESS", "工单#34因接单超时已改派给其他维修人员，该维修任务已解除。"));
        verify(notifications).persistIdempotently(new NotificationCommand("order:34:v3:REQUEUE_TIMEOUT",
                19L, 34L, "ORDER_PROGRESS", "工单#34因接单超时已退回待派单，请及时处理。"));
    }

    @Test
    void reworkNoticeKeepsTheRoundThatFailedInspection() {
        Instant now = Instant.parse("2026-12-13T10:00:00Z");
        OrderFlowView flow = new OrderFlowView(1L, 31L, 5L, 2,
                "REQUEST_REWORK", "TO_ACCEPT", "REWORK", 2L, 2L, 1L, 5L, 5L,
                now.minusSeconds(60), "仍需修复");

        OrderFlowQueryGateway flows = mock(OrderFlowQueryGateway.class);
        when(flows.listFlowsAfter(0L, 200)).thenReturn(List.of(flow));
        IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
        when(directory.findUserIdByWorkerId(5L)).thenReturn(OptionalLong.of(17L));
        NotificationServiceImpl notifications = mock(NotificationServiceImpl.class);
        OrderFlowNotificationCompensator compensator = new OrderFlowNotificationCompensator(
                provider(flows), provider(directory), notifications, Clock.fixed(now, ZoneOffset.UTC));

        compensator.compensateMissedNotifications();

        ArgumentCaptor<NotificationCommand> command = ArgumentCaptor.forClass(NotificationCommand.class);
        verify(notifications).persistIdempotently(command.capture());
        assertThat(command.getValue().eventKey()).isEqualTo("order:31:v5:REQUEST_REWORK");
        assertThat(command.getValue().content()).isEqualTo("工单#31验收未通过，需要重新维修。");
    }

    @Test
    void transferReleasesPreviousWorkerAndAssignmentNotifiesNewWorker() {
        Instant now = Instant.parse("2026-12-13T10:00:00Z");
        OrderFlowView transfer = new OrderFlowView(1L, 31L, 5L, 2,
                "TRANSFER", "PROCESSING", "TO_ASSIGN", 2L, 2L, 1L, 5L, null,
                now.minusSeconds(60), "调整分工");
        OrderFlowView assignment = new OrderFlowView(2L, 31L, 6L, 2,
                "ASSIGN", "TO_ASSIGN", "ASSIGNED", 2L, 2L, 1L, null, 6L,
                now.minusSeconds(59), null);
        OrderFlowQueryGateway flows = mock(OrderFlowQueryGateway.class);
        when(flows.listFlowsAfter(0L, 200)).thenReturn(List.of(transfer, assignment));
        SlaOrderQueryGateway orders = mock(SlaOrderQueryGateway.class);
        when(orders.findByOrderId(31L)).thenReturn(Optional.of(
                new SlaOrderCandidate(31L, 1L, 2L, 6L, "ASSIGNED", 2, 6L, now, now.plusSeconds(600))));
        IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
        when(directory.findUserIdByWorkerId(5L)).thenReturn(OptionalLong.of(17L));
        when(directory.findUserIdByWorkerId(6L)).thenReturn(OptionalLong.of(18L));
        NotificationServiceImpl notifications = mock(NotificationServiceImpl.class);
        OrderFlowNotificationCompensator compensator = new OrderFlowNotificationCompensator(
                provider(flows), provider(directory), provider(orders), notifications, Clock.fixed(now, ZoneOffset.UTC));

        compensator.compensateMissedNotifications();

        ArgumentCaptor<NotificationCommand> command = ArgumentCaptor.forClass(NotificationCommand.class);
        verify(notifications, times(2)).persistIdempotently(command.capture());
        assertThat(command.getAllValues()).containsExactly(
                new NotificationCommand("order:31:v5:TRANSFER", 17L, 31L, "ORDER_PROGRESS",
                        "工单#31已转派给其他维修人员，该维修任务已解除。"),
                new NotificationCommand("order:31:v6:ASSIGN", 18L, 31L, "ORDER_PROGRESS",
                        "工单#31已分派给您，请前往维修工作台确认是否接单。"));
    }

    @Test
    void skipsObsoleteHistoricalDispatchWhenOrderMovedToProcessingCompletedToAssignOrOtherWorker() {
        Instant now = Instant.parse("2026-12-13T10:00:00Z");
        OrderFlowView processingFlow = new OrderFlowView(1L, 41L, 2L, 1,
                "ASSIGN", "TO_ASSIGN", "ASSIGNED", 1L, 2L, 1L, null, 4L, now.minusSeconds(60), null);
        OrderFlowView completedFlow = new OrderFlowView(2L, 42L, 2L, 1,
                "CLAIM", "TO_ASSIGN", "ASSIGNED", 17L, 2L, 1L, null, 4L, now.minusSeconds(50), null);
        OrderFlowView toAssignFlow = new OrderFlowView(3L, 43L, 2L, 1,
                "ASSIGN", "TO_ASSIGN", "ASSIGNED", 1L, 2L, 1L, null, 4L, now.minusSeconds(40), null);
        OrderFlowView reassignedFlow = new OrderFlowView(4L, 44L, 2L, 1,
                "ASSIGN", "TO_ASSIGN", "ASSIGNED", 1L, 2L, 1L, null, 4L, now.minusSeconds(30), null);

        OrderFlowQueryGateway flows = mock(OrderFlowQueryGateway.class);
        when(flows.listFlowsAfter(0L, 200)).thenReturn(List.of(processingFlow, completedFlow, toAssignFlow, reassignedFlow));
        SlaOrderQueryGateway orders = mock(SlaOrderQueryGateway.class);
        when(orders.findByOrderId(41L)).thenReturn(Optional.of(
                new SlaOrderCandidate(41L, 1L, 2L, 4L, "PROCESSING", 1, 3L, now, now.plusSeconds(600))));
        when(orders.findByOrderId(42L)).thenReturn(Optional.of(
                new SlaOrderCandidate(42L, 1L, 2L, 4L, "COMPLETED", 1, 5L, now, null)));
        when(orders.findByOrderId(43L)).thenReturn(Optional.of(
                new SlaOrderCandidate(43L, 1L, 2L, null, "TO_ASSIGN", 2, 3L, now, null)));
        when(orders.findByOrderId(44L)).thenReturn(Optional.of(
                new SlaOrderCandidate(44L, 1L, 2L, 5L, "ASSIGNED", 2, 4L, now, now.plusSeconds(600))));
        IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
        NotificationServiceImpl notifications = mock(NotificationServiceImpl.class);
        OrderFlowNotificationCompensator compensator = new OrderFlowNotificationCompensator(
                provider(flows), provider(directory), provider(orders), notifications, Clock.fixed(now, ZoneOffset.UTC));

        compensator.compensateMissedNotifications();

        verifyNoInteractions(notifications);
        assertThat(compensator.getStableFlowWatermark()).isEqualTo(4L);
    }

    @Test
    void multiRoundSameWorkerOnlyCompensatesActiveRoundAndKeepsTimeoutReleases() {
        Instant now = Instant.parse("2026-12-13T10:00:00Z");
        OrderFlowView r1Assign = new OrderFlowView(1L, 34L, 2L, 1,
                "ASSIGN", "TO_ASSIGN", "ASSIGNED", 1L, 2L, 1L, null, 4L, now.minusSeconds(120), "人工派单");
        OrderFlowView r1Release = new OrderFlowView(2L, 34L, 3L, 2,
                "REQUEUE_TIMEOUT", "ASSIGNED", "TO_ASSIGN", null, 2L, 1L, 4L, null, now.minusSeconds(100), "接单超时自动重派");
        OrderFlowView r2Reassign = new OrderFlowView(3L, 34L, 4L, 2,
                "ASSIGN", "TO_ASSIGN", "ASSIGNED", null, 2L, 1L, null, 5L, now.minusSeconds(99), "超时重派");
        OrderFlowView r2Release = new OrderFlowView(4L, 34L, 5L, 3,
                "REQUEUE_TIMEOUT", "ASSIGNED", "TO_ASSIGN", null, 2L, 1L, 5L, null, now.minusSeconds(80), "接单超时自动重派");
        OrderFlowView r3Reassign = new OrderFlowView(5L, 34L, 6L, 3,
                "ASSIGN", "TO_ASSIGN", "ASSIGNED", null, 2L, 1L, null, 4L, now.minusSeconds(79), "超时重派");

        OrderFlowQueryGateway flows = mock(OrderFlowQueryGateway.class);
        when(flows.listFlowsAfter(0L, 200)).thenReturn(List.of(r1Assign, r1Release, r2Reassign, r2Release, r3Reassign));
        SlaOrderQueryGateway orders = mock(SlaOrderQueryGateway.class);
        when(orders.findByOrderId(34L)).thenReturn(Optional.of(
                new SlaOrderCandidate(34L, 1L, 2L, 4L, "ASSIGNED", 3, 6L, now, now.plusSeconds(600))));
        IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
        when(directory.findUserIdByWorkerId(4L)).thenReturn(OptionalLong.of(17L));
        when(directory.findUserIdByWorkerId(5L)).thenReturn(OptionalLong.of(18L));
        when(directory.listAdminUserIdsByCampus(1L)).thenReturn(List.of(19L));
        NotificationServiceImpl notifications = mock(NotificationServiceImpl.class);
        OrderFlowNotificationCompensator compensator = new OrderFlowNotificationCompensator(
                provider(flows), provider(directory), provider(orders), notifications, Clock.fixed(now, ZoneOffset.UTC));

        compensator.compensateMissedNotifications();

        ArgumentCaptor<NotificationCommand> commands = ArgumentCaptor.forClass(NotificationCommand.class);
        verify(notifications, times(5)).persistIdempotently(commands.capture());
        assertThat(commands.getAllValues()).containsExactly(
                new NotificationCommand("order:34:v3:REQUEUE_TIMEOUT", 19L, 34L, "ORDER_PROGRESS",
                        "工单#34因接单超时已退回待派单，请及时处理。"),
                new NotificationCommand("order:34:v3:REQUEUE_TIMEOUT", 17L, 34L, "ORDER_PROGRESS",
                        "工单#34因接单超时已改派给其他维修人员，该维修任务已解除。"),
                new NotificationCommand("order:34:v5:REQUEUE_TIMEOUT", 19L, 34L, "ORDER_PROGRESS",
                        "工单#34因接单超时已退回待派单，请及时处理。"),
                new NotificationCommand("order:34:v5:REQUEUE_TIMEOUT", 18L, 34L, "ORDER_PROGRESS",
                        "工单#34因接单超时已改派给其他维修人员，该维修任务已解除。"),
                new NotificationCommand("sla:reassigned:34:2:4:ACCEPT_TIMEOUT", 17L, 34L, "SLA_ALERT",
                        "工单#34因接单超时已自动改派给您，请及时接单。"));
    }

    @Test
    void sameRoundDeclineAndReassignToSameWorkerOnlyCompensatesLatestVersion() {
        Instant now = Instant.parse("2026-12-13T10:00:00Z");
        OrderFlowView firstAssign = new OrderFlowView(1L, 35L, 2L, 1,
                "ASSIGN", "TO_ASSIGN", "ASSIGNED", 1L, 2L, 1L, null, 4L, now.minusSeconds(120), "人工派单");
        OrderFlowView decline = new OrderFlowView(2L, 35L, 3L, 1,
                "DECLINE", "ASSIGNED", "TO_ASSIGN", 17L, 2L, 1L, 4L, null, now.minusSeconds(100), "暂无法接单");
        OrderFlowView secondAssign = new OrderFlowView(3L, 35L, 4L, 1,
                "ASSIGN", "TO_ASSIGN", "ASSIGNED", 1L, 2L, 1L, null, 4L, now.minusSeconds(80), "重新派单");

        OrderFlowQueryGateway flows = mock(OrderFlowQueryGateway.class);
        when(flows.listFlowsAfter(0L, 200)).thenReturn(List.of(firstAssign, decline, secondAssign));
        SlaOrderQueryGateway orders = mock(SlaOrderQueryGateway.class);
        when(orders.findByOrderId(35L)).thenReturn(Optional.of(
                new SlaOrderCandidate(35L, 1L, 2L, 4L, "ASSIGNED", 1, 4L, now, now.plusSeconds(600))));
        IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
        when(directory.listAdminUserIdsByCampus(1L)).thenReturn(List.of(19L));
        when(directory.findUserIdByWorkerId(4L)).thenReturn(OptionalLong.of(17L));
        NotificationServiceImpl notifications = mock(NotificationServiceImpl.class);
        OrderFlowNotificationCompensator compensator = new OrderFlowNotificationCompensator(
                provider(flows), provider(directory), provider(orders), notifications, Clock.fixed(now, ZoneOffset.UTC));

        compensator.compensateMissedNotifications();

        ArgumentCaptor<NotificationCommand> commands = ArgumentCaptor.forClass(NotificationCommand.class);
        verify(notifications, times(2)).persistIdempotently(commands.capture());
        assertThat(commands.getAllValues()).containsExactly(
                new NotificationCommand("order:35:v3:DECLINE", 19L, 35L, "ORDER_PROGRESS",
                        "工单#35已被维修人员退回，请及时重新派单。"),
                new NotificationCommand("order:35:v4:ASSIGN", 17L, 35L, "ORDER_PROGRESS",
                        "工单#35已分派给您，请前往维修工作台确认是否接单。"));
    }

    @Test
    void dispatchValidityQueryFailureBlocksWatermarkWithoutSkippingActiveAssignment() {
        Instant now = Instant.parse("2026-12-13T10:00:00Z");
        OrderFlowView flow = new OrderFlowView(11L, 36L, 2L, 1,
                "ASSIGN", "TO_ASSIGN", "ASSIGNED", 1L, 2L, 1L, null, 4L, now.minusSeconds(60), "人工派单");
        OrderFlowQueryGateway flows = mock(OrderFlowQueryGateway.class);
        when(flows.listFlowsAfter(0L, 200)).thenReturn(List.of(flow));
        SlaOrderQueryGateway orders = mock(SlaOrderQueryGateway.class);
        when(orders.findByOrderId(36L)).thenThrow(new IllegalStateException("transient db error"));
        IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
        NotificationServiceImpl notifications = mock(NotificationServiceImpl.class);
        OrderFlowNotificationCompensator compensator = new OrderFlowNotificationCompensator(
                provider(flows), provider(directory), provider(orders), notifications, Clock.fixed(now, ZoneOffset.UTC));

        compensator.compensateMissedNotifications();

        verifyNoInteractions(notifications);
        assertThat(compensator.getStableFlowWatermark()).isZero();
    }

    @Test
    void compensateCommittedFlowReturnsFalseWhenNoReceiversResolved() {
        Instant now = Instant.parse("2026-12-13T10:00:00Z");
        com.dhu.fix.modules.workorder.vo.OrderFlowView flow = new com.dhu.fix.modules.workorder.vo.OrderFlowView();
        flow.setId(46L);
        flow.setOrderId(34L);
        flow.setVersion(2L);
        flow.setRepairRound(1);
        flow.setAction("ASSIGN");
        flow.setFromStatus("TO_ASSIGN");
        flow.setToStatus("ASSIGNED");
        flow.setCampusId(1L);
        flow.setNewWorkerId(4L);
        flow.setOccurredAt(now.minusSeconds(60));

        OrderFlowQueryGateway flows = mock(OrderFlowQueryGateway.class);
        SlaOrderQueryGateway orders = mock(SlaOrderQueryGateway.class);
        when(orders.findByOrderId(34L)).thenReturn(Optional.of(
                new SlaOrderCandidate(34L, 1L, 2L, 4L, "ASSIGNED", 1, 2L, now, now.plusSeconds(600))));
        IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
        when(directory.findUserIdByWorkerId(4L)).thenReturn(OptionalLong.empty());
        NotificationServiceImpl notifications = mock(NotificationServiceImpl.class);
        OrderFlowNotificationCompensator compensator = new OrderFlowNotificationCompensator(
                provider(flows), provider(directory), provider(orders), notifications, Clock.fixed(now, ZoneOffset.UTC));

        assertThat(compensator.compensateCommittedFlow(flow)).isFalse();
        verifyNoInteractions(notifications);
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T service) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);
        return provider;
    }
}
