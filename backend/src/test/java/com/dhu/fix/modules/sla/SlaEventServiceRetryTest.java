package com.dhu.fix.modules.sla;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.contracts.NotificationService;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.sla.entity.SlaEvent;
import com.dhu.fix.modules.sla.mapper.SlaEventMapper;
import com.dhu.fix.modules.sla.service.impl.SlaEventServiceImpl;
import com.dhu.fix.modules.sla.service.impl.SlaRuleServiceImpl;
import com.dhu.fix.modules.sla.spi.DispatchResult;
import com.dhu.fix.modules.sla.spi.SlaDispatchGateway;
import com.dhu.fix.modules.sla.spi.SlaOrderCandidate;
import com.dhu.fix.modules.sla.spi.SlaOrderQueryGateway;
import com.dhu.fix.modules.sla.task.SlaScanTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.TransientDataAccessResourceException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SlaEventServiceRetryTest {
    private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");
    private static final String ACCEPT_KEY = "701:1:8:ACCEPT_TIMEOUT";

    @Mock SlaEventMapper mapper;
    @Mock SlaRuleServiceImpl rules;
    @Mock ObjectProvider<SlaOrderQueryGateway> orderProvider;
    @Mock ObjectProvider<SlaDispatchGateway> dispatchProvider;
    @Mock ObjectProvider<IdentityDirectoryGateway> directoryProvider;
    @Mock SlaOrderQueryGateway orders;
    @Mock SlaDispatchGateway dispatch;
    @Mock IdentityDirectoryGateway directory;
    @Mock NotificationService notifications;
    private SlaEventServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SlaEventServiceImpl(mapper, rules, orderProvider, dispatchProvider, directoryProvider, notifications,
                mock(com.dhu.fix.modules.notification.task.OrderFlowNotificationCompensator.class));
    }

    @Test
    void committedReassignmentRetriesNotificationWithOriginalCommandAfterOrderMovesToNewRound() {
        SlaEvent event = event("ACCEPT_TIMEOUT");
        when(mapper.claimForProcessing(eq(41L), any(), any())).thenReturn(1, 1, 0);
        when(orderProvider.getIfAvailable()).thenReturn(orders);
        when(orders.findByOrderId(701L)).thenReturn(
                Optional.of(order("ASSIGNED", 8, 1, 4)),
                Optional.of(order("ASSIGNED", 10, 2, 5)));
        when(dispatchProvider.getIfAvailable()).thenReturn(dispatch);
        when(dispatch.reassignExpired(eq(701L), eq(8L), eq(ACCEPT_KEY), any()))
                .thenReturn(new DispatchResult(true, 5L, 10L, "ASSIGNED"));
        when(directoryProvider.getIfAvailable()).thenReturn(directory);
        when(directory.findUserIdByWorkerId(5L)).thenReturn(OptionalLong.of(105));
        doThrow(new TransientDataAccessResourceException("temporary notification failure"))
                .doNothing().when(notifications).publish(any());

        service.executeClaimedEvent(event, NOW);
        verify(mapper).markRetryWait(eq(41L), eq(1), eq(NOW.plusSeconds(120)), anyString(), eq(NOW), eq(NOW));
        verify(mapper, never()).markTerminal(eq(41L), anyString(), any(), any());

        event.setRetryCount(1);
        service.executeClaimedEvent(event, NOW.plusSeconds(120));
        service.executeClaimedEvent(event, NOW.plusSeconds(121));
        ArgumentCaptor<NotificationCommand> commands = ArgumentCaptor.forClass(NotificationCommand.class);
        InOrder steps = inOrder(dispatch, notifications, mapper);
        steps.verify(dispatch).reassignExpired(eq(701L), eq(8L), eq(ACCEPT_KEY), any(Actor.class));
        steps.verify(notifications).publish(commands.capture());
        steps.verify(mapper).markRetryWait(eq(41L), eq(1), any(), anyString(), eq(NOW), eq(NOW));
        steps.verify(dispatch).reassignExpired(eq(701L), eq(8L), eq(ACCEPT_KEY), any(Actor.class));
        steps.verify(notifications).publish(commands.capture());
        steps.verify(mapper).markTerminal(41L, "REASSIGNED", NOW.plusSeconds(120), NOW.plusSeconds(120));
        verify(dispatch, times(2)).reassignExpired(eq(701L), eq(8L), eq(ACCEPT_KEY), any(Actor.class));
        assertThat(commands.getAllValues()).hasSize(2).allSatisfy(command -> {
            assertThat(command.eventKey()).isEqualTo("sla:reassigned:" + ACCEPT_KEY);
            assertThat(command.receiverId()).isEqualTo(105L);
            assertThat(command.orderId()).isEqualTo(701L);
            assertThat(command.content()).isEqualTo("工单#701因接单超时已自动改派给您，请及时接单。");
        });
    }

    @Test
    void escalationNotifiesOnlyOrderCampusAndRetriesBeforeTerminal() {
        givenClaimedOrder("ASSIGNED", 8);
        when(dispatchProvider.getIfAvailable()).thenReturn(dispatch);
        when(dispatch.reassignExpired(eq(701L), eq(8L), eq(ACCEPT_KEY), any()))
                .thenReturn(new DispatchResult(false, 4L, 8L, "MAX_RETRY_EXCEEDED"));
        when(directoryProvider.getIfAvailable()).thenReturn(directory);
        when(directory.listAdminUserIdsByCampus(7L)).thenReturn(List.of(207L));
        doThrow(new TransientDataAccessResourceException("temporary notification failure"))
                .doNothing().when(notifications).publish(any());
        SlaEvent event = event("ACCEPT_TIMEOUT");

        service.executeClaimedEvent(event, NOW);
        verify(mapper).markRetryWait(eq(41L), eq(1), any(), anyString(), eq(NOW), eq(NOW));
        verify(mapper, never()).markTerminal(eq(41L), anyString(), any(), any());
        service.executeClaimedEvent(event, NOW.plusSeconds(120));
        verify(mapper).markTerminal(41L, "ESCALATED", NOW.plusSeconds(120), NOW.plusSeconds(120));
        verify(directory, times(2)).listAdminUserIdsByCampus(7L);
        ArgumentCaptor<NotificationCommand> sent = ArgumentCaptor.forClass(NotificationCommand.class);
        verify(notifications, times(2)).publish(sent.capture());
        assertThat(sent.getAllValues()).allSatisfy(command -> {
            assertThat(command.eventKey()).isEqualTo("sla:escalate:" + ACCEPT_KEY);
            assertThat(command.receiverId()).isEqualTo(207L);
            assertThat(command.content()).isEqualTo("工单#701已达到自动改派上限，请及时人工处理。");
        });
    }

    @Test
    void escalationWithoutCampusRecipientsRecordsDeliveryFailure() {
        givenClaimedOrder("ASSIGNED", 8);
        when(dispatchProvider.getIfAvailable()).thenReturn(dispatch);
        when(dispatch.reassignExpired(eq(701L), eq(8L), eq(ACCEPT_KEY), any()))
                .thenReturn(new DispatchResult(false, 4L, 8L, "MAX_RETRY_EXCEEDED"));
        when(directoryProvider.getIfAvailable()).thenReturn(directory);
        when(directory.listAdminUserIdsByCampus(7L)).thenReturn(List.of());

        service.executeClaimedEvent(event("ACCEPT_TIMEOUT"), NOW);

        verify(mapper).markEscalated(41L, "通知未投递：该校区无有效后勤管理员", NOW, NOW);
        verifyNoInteractions(notifications);
    }

    @Test
    void concurrentAcceptanceSkipsOldTimeoutWithoutSendingAlert() {
        givenClaimedOrder("PROCESSING", 9);
        when(dispatchProvider.getIfAvailable()).thenReturn(dispatch);
        when(dispatch.reassignExpired(eq(701L), eq(8L), eq(ACCEPT_KEY), any()))
                .thenReturn(new DispatchResult(false, 4L, 9L, "ALREADY_ACCEPTED"));

        service.executeClaimedEvent(event("ACCEPT_TIMEOUT"), NOW);

        verify(mapper).markTerminal(41L, "SKIPPED_CONFLICT", NOW, NOW);
        verifyNoInteractions(notifications, directory);
    }

    @Test
    void replayOfCommittedReassignmentAfterNewWorkerAcceptsDoesNotSendStaleReminder() {
        givenClaimedOrder("PROCESSING", 11);
        when(dispatchProvider.getIfAvailable()).thenReturn(dispatch);
        when(dispatch.reassignExpired(eq(701L), eq(8L), eq(ACCEPT_KEY), any()))
                .thenReturn(new DispatchResult(true, 5L, 10L, "ASSIGNED"));

        service.executeClaimedEvent(event("ACCEPT_TIMEOUT"), NOW);

        verify(mapper).markTerminal(41L, "REASSIGNED", NOW, NOW);
        verifyNoInteractions(notifications, directory);
    }

    @Test
    void noCandidateAlertPersistsBeforeEventBecomesTerminal() {
        givenClaimedOrder("TO_ASSIGN", 9);
        when(dispatchProvider.getIfAvailable()).thenReturn(dispatch);
        when(dispatch.reassignExpired(eq(701L), eq(8L), eq(ACCEPT_KEY), any()))
                .thenReturn(new DispatchResult(false, null, 9L, "NO_CANDIDATE"));
        when(directoryProvider.getIfAvailable()).thenReturn(directory);
        when(directory.listAdminUserIdsByCampus(7L)).thenReturn(List.of(207L));
        doThrow(new TransientDataAccessResourceException("temporary notification failure"))
                .doNothing().when(notifications).publish(any());
        SlaEvent event = event("ACCEPT_TIMEOUT");

        service.executeClaimedEvent(event, NOW);
        verify(mapper).markRetryWait(eq(41L), eq(1), any(), anyString(), eq(NOW), eq(NOW));
        verify(mapper, never()).markTerminal(eq(41L), anyString(), any(), any());
        service.executeClaimedEvent(event, NOW.plusSeconds(120));
        verify(mapper).markTerminal(41L, "NOTIFIED", NOW.plusSeconds(120), NOW.plusSeconds(120));
        ArgumentCaptor<NotificationCommand> sent = ArgumentCaptor.forClass(NotificationCommand.class);
        verify(notifications, times(2)).publish(sent.capture());
        assertThat(sent.getAllValues()).extracting(NotificationCommand::eventKey)
                .containsOnly("sla:no_candidate:" + ACCEPT_KEY);
        assertThat(sent.getAllValues()).extracting(NotificationCommand::content)
                .containsOnly("工单#701接单超时且暂无可派维修人员，请及时人工处理。");
    }

    @Test
    void repairTimeoutAlertsWorkerAndOnlyAuthorizedCampusWithoutDispatch() {
        givenClaimedOrder("PROCESSING", 8);
        when(directoryProvider.getIfAvailable()).thenReturn(directory);
        when(directory.findUserIdByWorkerId(4L)).thenReturn(OptionalLong.of(104));
        when(directory.listAdminUserIdsByCampus(7L)).thenReturn(List.of(207L));

        service.executeClaimedEvent(event("REPAIR_TIMEOUT"), NOW);

        ArgumentCaptor<NotificationCommand> sent = ArgumentCaptor.forClass(NotificationCommand.class);
        verify(notifications, times(2)).publish(sent.capture());
        assertThat(sent.getAllValues()).extracting(NotificationCommand::receiverId).containsExactly(104L, 207L);
        assertThat(sent.getAllValues()).extracting(NotificationCommand::eventKey)
                .containsOnly("sla:remind:701:1:8:REPAIR_TIMEOUT");
        assertThat(sent.getAllValues()).extracting(NotificationCommand::content)
                .containsOnly("工单#701已超过维修时限，请及时处理。");
        verify(mapper).markTerminal(41L, "NOTIFIED", NOW, NOW);
        verifyNoInteractions(dispatchProvider);
    }

    @Test
    void staleLeaseSkipsAdminFailureNotificationWhenMarkFailedUpdatesZeroRows() {
        when(mapper.claimForProcessing(eq(41L), eq(NOW), any())).thenReturn(1);
        when(orderProvider.getIfAvailable()).thenReturn(orders);
        when(orders.findByOrderId(701L)).thenThrow(new IllegalStateException("transient failure"));
        when(mapper.markFailed(eq(41L), eq(3), anyString(), eq(NOW), eq(NOW))).thenReturn(0);
        SlaEvent event = event("ACCEPT_TIMEOUT");
        event.setRetryCount(2);

        service.executeClaimedEvent(event, NOW);

        verify(mapper).markFailed(eq(41L), eq(3), anyString(), eq(NOW), eq(NOW));
        verifyNoInteractions(notifications);
    }

    @Test
    void activeLeaseSendsAdminFailureNotificationWhenMarkFailedUpdatesOneRow() {
        when(mapper.claimForProcessing(eq(41L), eq(NOW), any())).thenReturn(1);
        when(orderProvider.getIfAvailable()).thenReturn(orders);
        when(orders.findByOrderId(701L)).thenReturn(Optional.of(order("ASSIGNED", 8, 1, 4)));
        when(dispatchProvider.getIfAvailable()).thenReturn(dispatch);
        when(dispatch.reassignExpired(eq(701L), eq(8L), eq(ACCEPT_KEY), any()))
                .thenThrow(new IllegalStateException("persistent failure"));
        when(mapper.markFailed(eq(41L), eq(3), anyString(), eq(NOW), eq(NOW))).thenReturn(1);
        when(directoryProvider.getIfAvailable()).thenReturn(directory);
        when(directory.listAdminUserIdsByCampus(7L)).thenReturn(List.of(207L));
        SlaEvent event = event("ACCEPT_TIMEOUT");
        event.setRetryCount(2);

        service.executeClaimedEvent(event, NOW);

        ArgumentCaptor<NotificationCommand> sent = ArgumentCaptor.forClass(NotificationCommand.class);
        verify(notifications).publish(sent.capture());
        assertThat(sent.getValue().eventKey()).isEqualTo("sla:failed:" + ACCEPT_KEY);
        assertThat(sent.getValue().receiverId()).isEqualTo(207L);
        assertThat(sent.getValue().content()).isEqualTo("工单#701超时自动处理连续失败3次，请及时人工处理。");
    }

    @Test
    void periodicRemindersUseConciseMessagesWithDynamicBusinessHours() {
        when(mapper.claimForProcessing(eq(51L), any(), any())).thenReturn(1);
        when(mapper.claimForProcessing(eq(52L), any(), any())).thenReturn(1);
        when(orderProvider.getIfAvailable()).thenReturn(orders);
        when(orders.findByOrderId(701L)).thenReturn(
                Optional.of(order("TO_ASSIGN", 3, 1, 4)),
                Optional.of(order("TO_ACCEPT", 6, 1, 4)));
        when(directoryProvider.getIfAvailable()).thenReturn(directory);
        when(directory.listAdminUserIdsByCampus(7L)).thenReturn(List.of(207L));

        SlaEvent toAssign = event("TO_ASSIGN_REMIND");
        toAssign.setId(51L);
        toAssign.setEventKey("701:1:v3:w2:TO_ASSIGN_REMIND");
        toAssign.setPhaseVersion(2L);
        service.executeClaimedEvent(toAssign, NOW);

        SlaEvent toAccept = event("TO_ACCEPT_REMIND");
        toAccept.setId(52L);
        toAccept.setEventKey("701:1:v6:w1:TO_ACCEPT_REMIND");
        toAccept.setPhaseVersion(1L);
        service.executeClaimedEvent(toAccept, NOW);

        ArgumentCaptor<NotificationCommand> sent = ArgumentCaptor.forClass(NotificationCommand.class);
        verify(notifications, times(2)).publish(sent.capture());
        assertThat(sent.getAllValues()).extracting(NotificationCommand::content).containsExactly(
                "工单#701等待派单已超过8小时，请及时派单。",
                "工单#701维修完成后，等待您验收已超过24小时，请及时验收。");
    }

    @Test
    void fixedTimeScanUsesDueCandidatesAndStableKeyAcrossDuplicateInsert() {
        SlaScanTask task = new SlaScanTask(service, Clock.fixed(NOW, ZoneOffset.UTC));
        when(orderProvider.getIfAvailable()).thenReturn(orders);
        SlaOrderCandidate overdue = order("ASSIGNED", 8, 1, 4);
        SlaOrderCandidate future = new SlaOrderCandidate(702, 7, 1L, 4L, "ASSIGNED", 1, 5, NOW, NOW.plusSeconds(60));
        when(orders.findSlaCandidates("ASSIGNED", NOW, 1, 100)).thenReturn(List.of(overdue, future));
        when(mapper.insert(any())).thenReturn(1).thenThrow(new DuplicateKeyException("existing key"));
        when(mapper.selectDueOrStuckEvents(NOW, NOW.minusSeconds(300), 100)).thenReturn(List.of());

        task.scan();
        task.scan();

        ArgumentCaptor<SlaEvent> stored = ArgumentCaptor.forClass(SlaEvent.class);
        verify(mapper, times(2)).insert(stored.capture());
        assertThat(stored.getAllValues()).extracting(SlaEvent::getEventKey).containsExactly(ACCEPT_KEY, ACCEPT_KEY);
        verifyNoInteractions(notifications, dispatchProvider);
    }

    private void givenClaimedOrder(String status, long version) {
        when(mapper.claimForProcessing(eq(41L), any(), any())).thenReturn(1);
        when(orderProvider.getIfAvailable()).thenReturn(orders);
        when(orders.findByOrderId(701L)).thenReturn(Optional.of(order(status, version, 1, 4)));
    }

    private static SlaOrderCandidate order(String status, long version, int round, long worker) {
        return new SlaOrderCandidate(701, 7, 1L, worker, status, round, version, NOW.minusSeconds(300), NOW);
    }

    private static SlaEvent event(String type) {
        SlaEvent event = new SlaEvent();
        event.setId(41L);
        event.setOrderId(701L);
        event.setEventKey("701:1:8:" + type);
        event.setEventType(type);
        event.setPhaseVersion(8L);
        event.setRepairRound(1);
        event.setDeadline(NOW);
        event.setRetryCount(0);
        return event;
    }
}
