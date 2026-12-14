package com.dhu.fix.modules.notification;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.evaluation.spi.WorkOrderLifecycleGateway;
import com.dhu.fix.modules.notification.contracts.NotificationService;
import com.dhu.fix.modules.notification.service.impl.UrgeServiceImpl;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.notification.spi.UrgeRateLimitGateway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UrgeAvailabilityTest {

    @Test
    void reportsAvailabilityOnlyWhenTheOwnedOrderHasARecipient() {
        Actor reporter = new Actor(2L, Set.of("REPORTER"), false);
        Actor admin = new Actor(1L, Set.of("SYS_ADMIN"), false);
        OrderSnapshot order = new OrderSnapshot(37L, 2L, null, 1L, 12L, "NORMAL", "TO_ASSIGN", 1L, 1, null);
        WorkOrderLifecycleGateway orders = mock(WorkOrderLifecycleGateway.class);
        when(orders.requireVisible(37L, reporter)).thenReturn(order);
        when(orders.requireVisible(37L, admin)).thenReturn(order);
        IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
        when(directory.resolveCampusIdByLocationId(12L)).thenReturn(2L);
        when(directory.listAdminUserIdsByCampus(2L)).thenReturn(List.of()).thenReturn(List.of(6L));
        UrgeRateLimitGateway limiter = mock(UrgeRateLimitGateway.class);
        NotificationService notifications = mock(NotificationService.class);
        UrgeServiceImpl service = new UrgeServiceImpl(provider(orders), provider(directory), provider(limiter),
                notifications, Clock.systemUTC());

        assertThat(service.canNotify(37L, reporter)).isFalse();
        assertThat(service.canNotify(37L, reporter)).isTrue();
        assertThatThrownBy(() -> service.canNotify(37L, admin)).isInstanceOf(BusinessException.class)
                .hasMessage("仅原报修人可对该工单发起催办");
        verifyNoInteractions(limiter, notifications);
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T service) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);
        return provider;
    }
}
