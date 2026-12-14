package com.dhu.fix.modules.workorder;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.workorder.entity.OrderAttachment;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.mapper.OrderAttachmentMapper;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import com.dhu.fix.modules.workorder.service.impl.AttachmentAccessServiceImpl;
import com.dhu.fix.modules.workorder.spi.AdminCampusScopePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttachmentAccessServiceImplTest {

    private static final long FILE_ID = 7L;
    private static final Actor REPORTER = new Actor(1L, Set.of("REPORTER"), false);
    private static final Actor WORKER = new Actor(2L, Set.of("WORKER"), false);
    private static final Actor ADMIN = new Actor(3L, Set.of("LOGISTICS_ADMIN"), false);
    private static final Actor STRANGER = new Actor(4L, Set.of("REPORTER"), false);

    @Mock
    private OrderAttachmentMapper orderAttachmentMapper;
    @Mock
    private RepairOrderMapper repairOrderMapper;
    @Mock
    private AdminCampusScopePort adminCampusScopePort;
    @Mock
    private ObjectProvider<WorkerDirectoryPort> workerDirectoryPortProvider;
    @Mock
    private WorkerDirectoryPort workerDirectoryPort;

    private AttachmentAccessServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AttachmentAccessServiceImpl(
                orderAttachmentMapper, repairOrderMapper, adminCampusScopePort, workerDirectoryPortProvider);
    }

    @Test
    void reporterCanAccessOwnOrderAttachment() {
        givenLinks(link(10L));
        givenOrder(order(1L, 2L));

        assertThat(service.canAccess(FILE_ID, REPORTER)).isTrue();
    }

    @Test
    void assignedWorkerCanAccess() {
        givenLinks(link(10L));
        givenOrder(order(1L, 2L));
        when(workerDirectoryPortProvider.getIfAvailable()).thenReturn(workerDirectoryPort);
        when(workerDirectoryPort.findWorkerIdByUserId(2L)).thenReturn(Optional.of(2L));

        assertThat(service.canAccess(FILE_ID, WORKER)).isTrue();
    }

    @Test
    void workerNotAssignedToOrderIsDenied() {
        givenLinks(link(10L));
        givenOrder(order(1L, 2L));
        when(workerDirectoryPortProvider.getIfAvailable()).thenReturn(workerDirectoryPort);
        when(workerDirectoryPort.findWorkerIdByUserId(2L)).thenReturn(Optional.of(99L));

        assertThat(service.canAccess(FILE_ID, WORKER)).isFalse();
    }

    @Test
    void workerWithoutDirectoryProfileIsDenied() {
        givenLinks(link(10L));
        givenOrder(order(1L, 2L));
        when(workerDirectoryPortProvider.getIfAvailable()).thenReturn(workerDirectoryPort);
        when(workerDirectoryPort.findWorkerIdByUserId(2L)).thenReturn(Optional.empty());

        assertThat(service.canAccess(FILE_ID, WORKER)).isFalse();
    }

    @Test
    void adminCanAccessWithinAuthorizedCampus() {
        givenLinks(link(10L));
        givenOrder(order(1L, 2L));
        when(adminCampusScopePort.hasCampusAccess(3L, null)).thenReturn(true);

        assertThat(service.canAccess(FILE_ID, ADMIN)).isTrue();
    }

    @Test
    void logisticsAdminOutsideCampusIsDenied() {
        givenLinks(link(10L));
        givenOrder(order(1L, 2L));

        assertThat(service.canAccess(FILE_ID, ADMIN)).isFalse();
    }

    @Test
    void unrelatedUserIsDenied() {
        givenLinks(link(10L));
        givenOrder(order(1L, 2L));

        assertThat(service.canAccess(FILE_ID, STRANGER)).isFalse();
    }

    @Test
    void missingAttachmentLinkIsDenied() {
        when(orderAttachmentMapper.selectByFileId(FILE_ID)).thenReturn(List.of());

        assertThat(service.canAccess(FILE_ID, REPORTER)).isFalse();
    }

    @Test
    void anyAccessibleLinkGrantsAccessWhenFileHasMultipleLinks() {
        when(orderAttachmentMapper.selectByFileId(FILE_ID)).thenReturn(List.of(link(10L), link(11L)));
        when(repairOrderMapper.selectById(10L)).thenReturn(order(9L, null));
        when(repairOrderMapper.selectById(11L)).thenReturn(order(1L, null));

        assertThat(service.canAccess(FILE_ID, REPORTER)).isTrue();
    }

    @Test
    void lookupFailureIsDenied() {
        when(orderAttachmentMapper.selectByFileId(FILE_ID)).thenThrow(new IllegalStateException("db down"));

        assertThat(service.canAccess(FILE_ID, REPORTER)).isFalse();
    }

    @Test
    void systemActorIsDenied() {
        assertThat(service.canAccess(FILE_ID, new Actor(9L, Set.of(), true))).isFalse();
    }

    private void givenLinks(OrderAttachment... links) {
        when(orderAttachmentMapper.selectByFileId(FILE_ID)).thenReturn(List.of(links));
    }

    private void givenOrder(RepairOrder order) {
        when(repairOrderMapper.selectById(order.getId())).thenReturn(order);
    }

    private static OrderAttachment link(long orderId) {
        OrderAttachment link = new OrderAttachment();
        link.setOrderId(orderId);
        link.setFileId(FILE_ID);
        return link;
    }

    private static RepairOrder order(long reporterId, Long workerId) {
        RepairOrder order = new RepairOrder();
        order.setId(10L);
        order.setReporterId(reporterId);
        order.setWorkerId(workerId);
        return order;
    }
}
