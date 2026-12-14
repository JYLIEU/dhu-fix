package com.dhu.fix.modules.workorder;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.workorder.dto.CreateOrderDTO;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.mapper.OrderAttachmentMapper;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import com.dhu.fix.modules.workorder.service.OrderStateWriter;
import com.dhu.fix.modules.workorder.service.impl.WorkOrderServiceImpl;
import com.dhu.fix.modules.workorder.spi.CampusResolverPort;
import com.dhu.fix.modules.workorder.spi.AdminCampusScopePort;
import com.dhu.fix.modules.workorder.spi.SlaDeadlinePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkOrderFileBindingTest {

    private static final Actor REPORTER = new Actor(1L, Set.of("REPORTER"), false);
    private static final long FILE_ID = 7L;
    private static final long ORDER_ID = 99L;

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
        when(campusResolverPort.resolveCampusId(anyLong())).thenReturn(Optional.empty());
        org.mockito.Mockito.lenient()
                .when(orderAttachmentMapper.countByOrderFileType(anyLong(), anyLong(), anyString()))
                .thenReturn(0);
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            RepairOrder order = invocation.getArgument(0);
            order.setId(ORDER_ID);
            return 1;
        }).when(repairOrderMapper).insert(any());
    }

    @Test
    void createBindsFileBeforeInsertingAttachment() {
        when(fileStorageServiceProvider.getIfAvailable()).thenReturn(fileStorageService);

        service.create(dto(), REPORTER);

        InOrder order = inOrder(fileStorageService, orderAttachmentMapper);
        order.verify(fileStorageService).bind(FILE_ID, ORDER_ID, REPORTER);
        order.verify(orderAttachmentMapper).insert(any());
    }

    @Test
    void bindFailureAbortsAttachmentInsert() {
        when(fileStorageServiceProvider.getIfAvailable()).thenReturn(fileStorageService);
        doThrow(new BusinessException(409, "文件已绑定其他工单"))
                .when(fileStorageService).bind(FILE_ID, ORDER_ID, REPORTER);

        assertThatThrownBy(() -> service.create(dto(), REPORTER))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(409));
        verify(orderAttachmentMapper, never()).insert(any());
    }

    @Test
    void attachmentRequestIsRejectedWhenFilesModuleDisabled() {
        assertThatThrownBy(() -> service.create(dto(), REPORTER))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(503));
        verify(orderAttachmentMapper, never()).insert(any());
    }

    private static CreateOrderDTO dto() {
        CreateOrderDTO dto = new CreateOrderDTO();
        dto.setTitle("附件绑定测试");
        dto.setDescription("验证 bind 与附件关联同事务");
        dto.setCategoryId(1L);
        dto.setLocationId(1L);
        dto.setPriority("NORMAL");
        dto.setFileIds(List.of(FILE_ID));
        return dto;
    }
}
