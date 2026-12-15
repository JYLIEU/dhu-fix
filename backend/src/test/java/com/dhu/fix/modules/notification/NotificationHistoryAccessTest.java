package com.dhu.fix.modules.notification;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.notification.entity.Notification;
import com.dhu.fix.modules.notification.mapper.NotificationMapper;
import com.dhu.fix.modules.notification.service.impl.NotificationPersistenceWriter;
import com.dhu.fix.modules.notification.service.impl.NotificationServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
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
}
