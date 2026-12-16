package com.dhu.fix.modules.sla;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.notification.task.OrderFlowNotificationCompensator;
import com.dhu.fix.modules.sla.enums.SlaEventType;
import com.dhu.fix.modules.sla.service.LocalSlaAcceptanceService;
import com.dhu.fix.modules.sla.service.impl.SlaEventServiceImpl;
import com.dhu.fix.modules.workorder.contracts.WorkOrderQueryService;
import com.dhu.fix.modules.workorder.vo.OrderFlowView;
import com.dhu.fix.modules.workorder.vo.OrderView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.env.MockEnvironment;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LocalSlaAcceptanceServiceTest {
    private static final Actor ADMIN = new Actor(1L, Set.of("SYS_ADMIN"), false);
    private static final String ORDER_NO = "M4-TEST-TIMEOUT";
    private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");
    private static final Instant DEADLINE = NOW.minusSeconds(10);

    @Mock ObjectProvider<WorkOrderQueryService> orders;
    @Mock WorkOrderQueryService query;
    @Mock SlaEventServiceImpl events;
    @Mock OrderFlowNotificationCompensator compensator;

    private MockEnvironment environment;
    private LocalSlaAcceptanceService service;

    @BeforeEach
    void setUp() {
        environment = new MockEnvironment()
                .withProperty("server.address", "127.0.0.1")
                .withProperty("dhu-fix.m4.scheduling.enabled", "false");
        environment.setActiveProfiles("local");
        service = new LocalSlaAcceptanceService(environment, orders, events, compensator,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void defaultsClosedAndRejectsRolesProfilesAndWrongFixturePairs() {
        assertThatThrownBy(() -> service.preview(34, ORDER_NO, ADMIN)).isInstanceOf(BusinessException.class);
        enable();
        assertThat(service.available(ADMIN)).isTrue();
        assertThat(service.available(new Actor(2L, Set.of("LOGISTICS_ADMIN"), false))).isFalse();
        assertThatThrownBy(() -> service.preview(35, ORDER_NO, ADMIN)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.preview(34, "M4-GOLD-1", ADMIN)).isInstanceOf(BusinessException.class);
        environment.setActiveProfiles("prod");
        assertThat(service.available(ADMIN)).isFalse();
        verifyNoInteractions(orders, events, compensator);
    }

    @Test
    void previewsAndExecutesOnlyTheConfirmedDeadlineSnapshot() {
        givenOrder();
        OrderFlowView firstRequeue = new OrderFlowView();
        firstRequeue.setVersion(3L);
        firstRequeue.setAction("REQUEUE_TIMEOUT");
        OrderFlowView secondRequeue = new OrderFlowView();
        secondRequeue.setVersion(5L);
        secondRequeue.setAction("REQUEUE_TIMEOUT");
        when(query.listFlows(34, 1, 100, ADMIN))
                .thenReturn(PageResult.of(List.of(firstRequeue, secondRequeue), 2, 1, 100));
        var preview = service.preview(34, ORDER_NO, ADMIN);
        assertThat(preview.eligible()).isTrue();
        assertThat(preview.eventType()).isEqualTo(SlaEventType.ACCEPT_TIMEOUT);
        assertThat(preview.consecutiveTimeoutReassigns()).isEqualTo(2);
        assertThat(preview.action()).contains("已达连续改派上限");
        assertThatThrownBy(() -> service.execute(34,
                new LocalSlaAcceptanceService.Confirmation(ORDER_NO, 7, 1, "ASSIGNED", DEADLINE), ADMIN))
                .isInstanceOf(BusinessException.class).hasMessageContaining("重新预览");
        service.execute(34, new LocalSlaAcceptanceService.Confirmation(ORDER_NO, 8, 1, "ASSIGNED", DEADLINE), ADMIN);
        verify(events).processDeadlineEvent(any(), eq(SlaEventType.ACCEPT_TIMEOUT), eq(NOW));
    }

    @Test
    void checksStoredBusinessNumberBeforeAnyMutation() {
        OrderView order = givenOrder();
        order.setOrderNo("M4-GOLD-1");
        assertThatThrownBy(() -> service.compensate(34, ORDER_NO, ADMIN)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(events, compensator);
    }

    @Test
    void compensationUsesOnlyScopedFlowsAndReturnsFailures() {
        givenOrder();
        when(orders.getObject()).thenReturn(query);
        OrderFlowView failed = new OrderFlowView();
        failed.setId(40L);
        failed.setVersion(8L);
        OrderFlowView newer = new OrderFlowView();
        newer.setId(41L);
        newer.setVersion(9L);
        when(query.listFlows(34, 1, 100, ADMIN)).thenReturn(PageResult.of(List.of(failed, newer), 2, 1, 100));
        var result = service.compensate(34, ORDER_NO, ADMIN);
        assertThat(result.checkedFlows()).isEqualTo(1);
        assertThat(result.failedFlowIds()).containsExactly(40L);
        verify(compensator).compensateCommittedFlow(failed);
        verifyNoInteractions(events);
    }

    private void enable() {
        environment.setProperty("dhu-fix.m4.local-acceptance.enabled", "true");
    }

    private OrderView givenOrder() {
        enable();
        OrderView order = new OrderView();
        order.setId(34L);
        order.setOrderNo(ORDER_NO);
        order.setStatus("ASSIGNED");
        order.setVersion(8L);
        order.setRepairRound(1);
        order.setCampusId(1L);
        order.setDeadline(DEADLINE);
        when(orders.getIfAvailable()).thenReturn(query);
        when(query.getDetail(34, ADMIN)).thenReturn(order);
        return order;
    }
}
