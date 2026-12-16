package com.dhu.fix.modules.workorder;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.workorder.dto.UpdateOrderDTO;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.mapper.OrderAttachmentMapper;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import com.dhu.fix.modules.workorder.service.OrderStateWriter;
import com.dhu.fix.modules.workorder.service.impl.WorkOrderServiceImpl;
import com.dhu.fix.modules.workorder.spi.AdminCampusScopePort;
import com.dhu.fix.modules.workorder.spi.CampusResolverPort;
import com.dhu.fix.modules.workorder.spi.SlaDeadlinePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 报修人补充编辑被退回（NEED_INFO）工单：内容更新与权限/状态/版本校验。
 */
@ExtendWith(MockitoExtension.class)
class WorkOrderUpdateTest {

    private static final long ORDER_ID = 99L;
    private static final long REPORTER_ID = 1L;
    private static final Actor REPORTER = new Actor(REPORTER_ID, Set.of("REPORTER"), false);
    private static final Actor OTHER = new Actor(2L, Set.of("REPORTER"), false);
    private static final long NEW_FILE_ID = 7L;

    @Mock
    private RepairOrderMapper repairOrderMapper;
    @Mock
    private OrderAttachmentMapper orderAttachmentMapper;
    @Mock
    private OrderStateWriter orderStateWriter;
    @Mock
    private WorkerDirectoryPort workerDirectoryPort;
    @Mock
    private SlaDeadlinePort slaDeadlinePort;
    @Mock
    private CampusResolverPort campusResolverPort;
    @Mock
    private AdminCampusScopePort adminCampusScopePort;
    @Mock
    private ObjectProvider<FileStorageService> fileStorageServiceProvider;
    @Mock
    private FileStorageService fileStorageService;

    private WorkOrderServiceImpl service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        service = new WorkOrderServiceImpl(repairOrderMapper, orderAttachmentMapper, orderStateWriter,
                workerDirectoryPort, slaDeadlinePort, campusResolverPort, adminCampusScopePort,
                fileStorageServiceProvider, clock);
        org.mockito.Mockito.lenient()
                .when(orderAttachmentMapper.countByOrderFileType(anyLong(), anyLong(), anyString()))
                .thenReturn(0);
    }

    @Test
    void updateSavesContentKeepsStatusAndBindsNewAttachments() {
        when(repairOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(needInfoOrder(0L));
        when(campusResolverPort.resolveCampusId(22L)).thenReturn(Optional.of(5L));
        when(repairOrderMapper.updateContent(eq(ORDER_ID), eq(0L), anyLong(), anyLong(), any(),
                anyString(), anyString(), anyString(), any())).thenReturn(1);
        when(fileStorageServiceProvider.getIfAvailable()).thenReturn(fileStorageService);

        var snapshot = service.updateOrder(ORDER_ID, updateDto(0L), REPORTER);

        ArgumentCaptor<Long> campusCaptor = ArgumentCaptor.forClass(Long.class);
        verify(repairOrderMapper).updateContent(eq(ORDER_ID), eq(0L), eq(11L), eq(22L),
                campusCaptor.capture(), eq("补充后的标题"), eq("补充后的描述"), eq("HIGH"), any());
        assertThat(campusCaptor.getValue()).isEqualTo(5L);

        verify(fileStorageService).bind(NEW_FILE_ID, ORDER_ID, REPORTER);
        verify(orderAttachmentMapper).insert(any());

        assertThat(snapshot.status()).isEqualTo("NEED_INFO");
        assertThat(snapshot.version()).isOne();
        assertThat(snapshot.priority()).isEqualTo("HIGH");
    }

    @Test
    void updateSkipsAttachmentBindingWhenNoNewFiles() {
        when(repairOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(needInfoOrder(0L));
        when(repairOrderMapper.updateContent(eq(ORDER_ID), eq(0L), anyLong(), anyLong(), any(),
                anyString(), anyString(), anyString(), any())).thenReturn(1);

        UpdateOrderDTO dto = updateDto(0L);
        dto.setFileIds(null);
        service.updateOrder(ORDER_ID, dto, REPORTER);

        verify(fileStorageService, never()).bind(anyLong(), anyLong(), any());
        verify(orderAttachmentMapper, never()).insert(any());
    }

    @Test
    void updateRejectsNonReporter() {
        when(repairOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(needInfoOrder(0L));

        assertThatThrownBy(() -> service.updateOrder(ORDER_ID, updateDto(0L), OTHER))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(403));
        verify(repairOrderMapper, never()).updateContent(anyLong(), anyLong(), anyLong(), anyLong(),
                any(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void updateRejectsOrderNotInNeedInfo() {
        RepairOrder order = needInfoOrder(0L);
        order.setStatus("PENDING_REVIEW");
        when(repairOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);

        assertThatThrownBy(() -> service.updateOrder(ORDER_ID, updateDto(0L), REPORTER))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(409));
        verify(repairOrderMapper, never()).updateContent(anyLong(), anyLong(), anyLong(), anyLong(),
                any(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void updateRejectsStaleVersion() {
        when(repairOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(needInfoOrder(3L));

        assertThatThrownBy(() -> service.updateOrder(ORDER_ID, updateDto(0L), REPORTER))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(409));
        verify(repairOrderMapper, never()).updateContent(anyLong(), anyLong(), anyLong(), anyLong(),
                any(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void updateFailsWhenRowNotAffected() {
        when(repairOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(needInfoOrder(0L));
        when(repairOrderMapper.updateContent(eq(ORDER_ID), eq(0L), anyLong(), anyLong(), any(),
                anyString(), anyString(), anyString(), any())).thenReturn(0);

        assertThatThrownBy(() -> service.updateOrder(ORDER_ID, updateDto(0L), REPORTER))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(409));
        verify(orderAttachmentMapper, never()).insert(any());
    }

    @Test
    void updateReturns404WhenOrderMissing() {
        when(repairOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(null);

        assertThatThrownBy(() -> service.updateOrder(ORDER_ID, updateDto(0L), REPORTER))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(404));
    }

    private static RepairOrder needInfoOrder(long version) {
        RepairOrder order = new RepairOrder();
        order.setId(ORDER_ID);
        order.setReporterId(REPORTER_ID);
        order.setStatus("NEED_INFO");
        order.setVersion(version);
        order.setRepairRound(1);
        return order;
    }

    private static UpdateOrderDTO updateDto(long expectedVersion) {
        UpdateOrderDTO dto = new UpdateOrderDTO();
        dto.setTitle("补充后的标题");
        dto.setDescription("补充后的描述");
        dto.setCategoryId(11L);
        dto.setLocationId(22L);
        dto.setPriority("HIGH");
        dto.setFileIds(List.of(NEW_FILE_ID));
        dto.setExpectedVersion(expectedVersion);
        return dto;
    }
}
