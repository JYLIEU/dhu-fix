package com.dhu.fix.modules.workorder;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.workorder.entity.OrderAttachment;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.mapper.OrderAttachmentMapper;
import com.dhu.fix.modules.workorder.mapper.OrderFlowMapper;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import com.dhu.fix.modules.workorder.service.impl.WorkOrderQueryServiceImpl;
import com.dhu.fix.modules.workorder.spi.AdminCampusScopePort;
import com.dhu.fix.modules.workorder.vo.OrderAttachmentView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderAttachmentQueryTest {

    private static final long ORDER_ID = 10L;
    private static final Actor REPORTER = new Actor(1L, Set.of("REPORTER"), false);
    private static final Actor WORKER = new Actor(2L, Set.of("WORKER"), false);
    private static final Actor ADMIN = new Actor(3L, Set.of("LOGISTICS_ADMIN"), false);
    private static final Actor STRANGER = new Actor(4L, Set.of("REPORTER"), false);

    @Mock
    private RepairOrderMapper repairOrderMapper;
    @Mock
    private OrderFlowMapper orderFlowMapper;
    @Mock
    private OrderAttachmentMapper orderAttachmentMapper;
    @Mock
    private WorkerDirectoryPort workerDirectoryPort;
    @Mock
    private AdminCampusScopePort adminCampusScopePort;

    private WorkOrderQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new WorkOrderQueryServiceImpl(
                repairOrderMapper, orderFlowMapper, orderAttachmentMapper, workerDirectoryPort, adminCampusScopePort);
    }

    @Test
    void reporterSeesOwnOrderAttachments() {
        when(repairOrderMapper.selectById(ORDER_ID)).thenReturn(order(1L, 2L));
        when(orderAttachmentMapper.selectByOrderId(ORDER_ID)).thenReturn(List.of(attachment(100L, 7L)));

        List<OrderAttachmentView> result = service.listAttachments(ORDER_ID, REPORTER);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).fileId()).isEqualTo(7L);
        assertThat(result.get(0).type()).isEqualTo("REPORT");
    }

    @Test
    void assignedWorkerSeesAttachments() {
        when(repairOrderMapper.selectById(ORDER_ID)).thenReturn(order(1L, 2L));
        when(workerDirectoryPort.findWorkerIdByUserId(2L)).thenReturn(Optional.of(2L));
        when(orderAttachmentMapper.selectByOrderId(ORDER_ID)).thenReturn(List.of(attachment(100L, 7L)));

        assertThat(service.listAttachments(ORDER_ID, WORKER)).hasSize(1);
    }

    @Test
    void adminSeesAttachmentsWithinAuthorizedCampus() {
        when(repairOrderMapper.selectById(ORDER_ID)).thenReturn(order(1L, 2L));
        when(adminCampusScopePort.hasCampusAccess(3L, null)).thenReturn(true);
        when(orderAttachmentMapper.selectByOrderId(ORDER_ID)).thenReturn(List.of(attachment(100L, 7L)));

        assertThat(service.listAttachments(ORDER_ID, ADMIN)).hasSize(1);
    }

    @Test
    void logisticsAdminOutsideCampusGetsNotFound() {
        when(repairOrderMapper.selectById(ORDER_ID)).thenReturn(order(1L, 2L));

        assertThatThrownBy(() -> service.listAttachments(ORDER_ID, ADMIN))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(404));
    }

    @Test
    void unrelatedUserGetsNotFound() {
        when(repairOrderMapper.selectById(ORDER_ID)).thenReturn(order(1L, 2L));

        assertThatThrownBy(() -> service.listAttachments(ORDER_ID, STRANGER))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(404));
    }

    @Test
    void missingOrderGetsNotFound() {
        when(repairOrderMapper.selectById(ORDER_ID)).thenReturn(null);

        assertThatThrownBy(() -> service.listAttachments(ORDER_ID, REPORTER))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(404));
    }

    @Test
    void logisticsAdminWithoutCampusGrantSeesEmptyList() {
        when(adminCampusScopePort.listAuthorizedCampusIds(3L)).thenReturn(Set.of());

        var page = service.listOrders(new com.dhu.fix.modules.workorder.dto.OrderQuery(), 1, 10, ADMIN);

        assertThat(page.total()).isZero();
        assertThat(page.records()).isEmpty();
        org.mockito.Mockito.verify(repairOrderMapper, org.mockito.Mockito.never())
                .countByQuery(org.mockito.ArgumentMatchers.any());
    }

    private static RepairOrder order(long reporterId, Long workerId) {
        RepairOrder order = new RepairOrder();
        order.setId(ORDER_ID);
        order.setReporterId(reporterId);
        order.setWorkerId(workerId);
        return order;
    }

    private static OrderAttachment attachment(long id, long fileId) {
        OrderAttachment attachment = new OrderAttachment();
        attachment.setId(id);
        attachment.setOrderId(ORDER_ID);
        attachment.setFileId(fileId);
        attachment.setRepairRound(1);
        attachment.setType("REPORT");
        attachment.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        return attachment;
    }
}
