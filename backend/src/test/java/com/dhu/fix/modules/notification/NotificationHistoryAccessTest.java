package com.dhu.fix.modules.notification;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.notification.entity.Notification;
import com.dhu.fix.modules.notification.mapper.NotificationMapper;
import com.dhu.fix.modules.notification.service.impl.NotificationPersistenceWriter;
import com.dhu.fix.modules.notification.service.impl.NotificationServiceImpl;
import com.dhu.fix.modules.notification.vo.NotificationBatchReadVO;
import com.dhu.fix.modules.workorder.contracts.WorkOrderQueryService;
import com.dhu.fix.modules.workorder.vo.OrderView;
import com.dhu.fix.modules.workorder.vo.OrderWorkerBrief;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotificationHistoryAccessTest {
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-15T00:00:00Z");

    @Test
    void reworkSnapshotIsListedOnlyForOriginalRecipientAndCannotBeReadByAnotherWorker() {
        NotificationMapper mapper = mock(NotificationMapper.class);
        NotificationServiceImpl service = new NotificationServiceImpl(mock(ApplicationEventPublisher.class),
                mock(NotificationPersistenceWriter.class), mapper, Clock.fixed(RECEIVED_AT, ZoneOffset.UTC));
        Actor priorWorker = new Actor(5L, Set.of("WORKER"), false);
        Actor replacement = new Actor(4L, Set.of("WORKER"), false);
        Notification notification = new Notification();
        notification.setId(21L);
        notification.setReceiverId(5L);
        notification.setOrderId(31L);
        notification.setType("ORDER_PROGRESS");
        notification.setEventKey("order:31:v5:REQUEST_REWORK");
        notification.setContent("工单 #31 第 1 轮验收未通过。");
        notification.setCreatedAt(RECEIVED_AT);
        when(mapper.countByReceiver(eq(5L), any())).thenReturn(1L);
        when(mapper.selectByReceiver(eq(5L), any(), eq(0), eq(20))).thenReturn(List.of(notification));
        when(mapper.selectById(21L)).thenReturn(notification);

        assertThat(service.listMyNotifications(null, priorWorker).records()).singleElement().satisfies(owned -> {
            assertThat(owned.receiverId()).isEqualTo(5L);
            assertThat(owned.content()).isEqualTo(notification.getContent());
            assertThat(owned.createdAt()).isEqualTo(RECEIVED_AT);
        });
        assertThat(service.listMyNotifications(null, replacement).records()).isEmpty();
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.markRead(21L, replacement))
                .satisfies(error -> assertThat(error.getCode()).isEqualTo(404));
        verify(mapper, never()).markReadIfUnread(eq(21L), eq(4L), any());
    }

    @Test
    void batchReadAndMarkAllReadEnforceOwnershipAndValidation() {
        NotificationMapper mapper = mock(NotificationMapper.class);
        NotificationServiceImpl service = new NotificationServiceImpl(mock(ApplicationEventPublisher.class),
                mock(NotificationPersistenceWriter.class), mapper, Clock.fixed(RECEIVED_AT, ZoneOffset.UTC));
        Actor worker = new Actor(4L, Set.of("WORKER"), false);

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.markBatchRead(List.of(), worker))
                .satisfies(error -> assertThat(error.getCode()).isEqualTo(400));
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.markBatchRead(List.of(0L), worker))
                .satisfies(error -> assertThat(error.getCode()).isEqualTo(400));

        // 混入他人通知 ID 时整批拒绝且不执行更新
        when(mapper.countOwnedByIds(4L, List.of(10L, 99L))).thenReturn(1L);
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.markBatchRead(List.of(10L, 99L), worker))
                .satisfies(error -> assertThat(error.getCode()).isEqualTo(404));
        verify(mapper, never()).markBatchRead(eq(4L), anyList(), any());

        // 本人通知幂等批量已读（含重复 ID 去重）
        when(mapper.countOwnedByIds(4L, List.of(10L, 11L))).thenReturn(2L);
        when(mapper.markBatchRead(4L, List.of(10L, 11L), RECEIVED_AT)).thenReturn(2);
        when(mapper.countUnread(4L)).thenReturn(3L);
        NotificationBatchReadVO batchResult = service.markBatchRead(List.of(10L, 11L, 10L), worker);
        assertThat(batchResult.updatedCount()).isEqualTo(2);
        assertThat(batchResult.unreadCount()).isEqualTo(3L);

        // 一键已阅仅作用于当前登录人
        when(mapper.markAllRead(4L, RECEIVED_AT)).thenReturn(3);
        when(mapper.countUnread(4L)).thenReturn(0L);
        NotificationBatchReadVO allResult = service.markAllRead(worker);
        assertThat(allResult.updatedCount()).isEqualTo(3);
        assertThat(allResult.unreadCount()).isZero();
    }

    @Test
    @SuppressWarnings("unchecked")
    void listNotificationsHidesOrderStatusWhenInaccessibleAndMarksWorkerTaskWhenAssigned() {
        NotificationMapper mapper = mock(NotificationMapper.class);
        WorkOrderQueryService orderQuery = mock(WorkOrderQueryService.class);
        ObjectProvider<WorkOrderQueryService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(orderQuery);
        NotificationServiceImpl service = new NotificationServiceImpl(mock(ApplicationEventPublisher.class),
                mock(NotificationPersistenceWriter.class), mapper, Clock.fixed(RECEIVED_AT, ZoneOffset.UTC), provider);

        Actor worker = new Actor(4L, Set.of("WORKER"), false);
        Notification lostOrder = new Notification();
        lostOrder.setId(1L);
        lostOrder.setReceiverId(4L);
        lostOrder.setOrderId(34L);
        lostOrder.setEventKey("order:34:v3:REQUEUE_TIMEOUT");
        lostOrder.setType("ORDER_PROGRESS");
        lostOrder.setContent("原维修任务已解除");
        lostOrder.setCreatedAt(RECEIVED_AT);

        Notification activeOrder = new Notification();
        activeOrder.setId(2L);
        activeOrder.setReceiverId(4L);
        activeOrder.setOrderId(35L);
        activeOrder.setEventKey("sla:reassigned:35:1:2:ACCEPT_TIMEOUT");
        activeOrder.setType("SLA_ALERT");
        activeOrder.setContent("自动改派给您");
        activeOrder.setCreatedAt(RECEIVED_AT);

        OrderView activeView = new OrderView();
        activeView.setId(35L);
        activeView.setStatus("ASSIGNED");
        OrderWorkerBrief brief = new OrderWorkerBrief();
        brief.setUserId(4L);
        activeView.setWorker(brief);

        when(mapper.countByReceiver(eq(4L), any())).thenReturn(2L);
        when(mapper.selectByReceiver(eq(4L), any(), eq(0), eq(20))).thenReturn(List.of(lostOrder, activeOrder));
        when(orderQuery.getDetail(34L, worker)).thenThrow(new BusinessException(404, "工单不存在或无权访问"));
        when(orderQuery.getDetail(35L, worker)).thenReturn(activeView);

        var page = service.listMyNotifications(null, worker);
        assertThat(page.records()).hasSize(2);
        assertThat(page.records().get(0).orderAccessible()).isFalse();
        assertThat(page.records().get(0).orderStatus()).isNull();
        assertThat(page.records().get(0).workerTaskAccessible()).isFalse();
        assertThat(page.records().get(1).orderAccessible()).isTrue();
        assertThat(page.records().get(1).orderStatus()).isEqualTo("ASSIGNED");
        assertThat(page.records().get(1).workerTaskAccessible()).isTrue();
    }
}
