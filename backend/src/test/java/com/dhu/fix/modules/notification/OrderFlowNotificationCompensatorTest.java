package com.dhu.fix.modules.notification;

import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.service.impl.NotificationServiceImpl;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.notification.spi.OrderFlowQueryGateway;
import com.dhu.fix.modules.notification.spi.OrderFlowView;
import com.dhu.fix.modules.notification.task.OrderFlowNotificationCompensator;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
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
                17L, 34L, "ORDER_PROGRESS", "工单 #34 因接单超时已解除您的原维修任务，无需继续处理。请以当前维修任务为准。"));
        verify(notifications).persistIdempotently(new NotificationCommand("order:34:v3:REQUEUE_TIMEOUT",
                19L, 34L, "ORDER_PROGRESS", "工单 #34 因超时已重新回到待派单队列，请及时处理。"));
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
        assertThat(command.getValue().content()).isEqualTo("工单 #31 第 1 轮验收未通过，原因：仍需修复");
    }

    @Test
    void transferReleasesPreviousWorkerAndAssignmentNotifiesNewWorker() {
        Instant now = Instant.parse("2026-12-13T10:00:00Z");
        OrderFlowView transfer = new OrderFlowView(1L, 31L, 5L, 2,
                "TRANSFER", "PROCESSING", "TO_ASSIGN", 2L, 2L, 1L, 5L, null,
                now.minusSeconds(60), "调整分工");
        OrderFlowView assignment = new OrderFlowView(2L, 31L, 6L, 2,
                "ASSIGN", "TO_ASSIGN", "TO_ACCEPT", 2L, 2L, 1L, null, 6L,
                now.minusSeconds(59), null);
        OrderFlowQueryGateway flows = mock(OrderFlowQueryGateway.class);
        when(flows.listFlowsAfter(0L, 200)).thenReturn(List.of(transfer, assignment));
        IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
        when(directory.findUserIdByWorkerId(5L)).thenReturn(OptionalLong.of(17L));
        when(directory.findUserIdByWorkerId(6L)).thenReturn(OptionalLong.of(18L));
        NotificationServiceImpl notifications = mock(NotificationServiceImpl.class);
        OrderFlowNotificationCompensator compensator = new OrderFlowNotificationCompensator(
                provider(flows), provider(directory), notifications, Clock.fixed(now, ZoneOffset.UTC));

        compensator.compensateMissedNotifications();

        ArgumentCaptor<NotificationCommand> command = ArgumentCaptor.forClass(NotificationCommand.class);
        verify(notifications, times(2)).persistIdempotently(command.capture());
        assertThat(command.getAllValues()).containsExactly(
                new NotificationCommand("order:31:v5:TRANSFER", 17L, 31L, "ORDER_PROGRESS",
                        "工单 #31 已转派，您无需继续处理。"),
                new NotificationCommand("order:31:v6:ASSIGN", 18L, 31L, "ORDER_PROGRESS",
                        "工单 #31 曾分派给您，是否需要接单请以当前维修任务为准。"));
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
        IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
        when(directory.findUserIdByWorkerId(4L)).thenReturn(OptionalLong.empty());
        NotificationServiceImpl notifications = mock(NotificationServiceImpl.class);
        OrderFlowNotificationCompensator compensator = new OrderFlowNotificationCompensator(
                provider(flows), provider(directory), notifications, Clock.fixed(now, ZoneOffset.UTC));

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
