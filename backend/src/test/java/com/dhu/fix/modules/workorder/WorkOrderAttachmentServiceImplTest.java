package com.dhu.fix.modules.workorder;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.mapper.OrderAttachmentMapper;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import com.dhu.fix.modules.workorder.service.impl.WorkOrderAttachmentServiceImpl;
import com.dhu.fix.modules.workorder.spi.AdminCampusScopePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkOrderAttachmentServiceImplTest {

    private static final long ORDER_ID = 10L;
    private static final long FILE_ID = 7L;
    private static final Actor REPORTER = new Actor(1L, Set.of("REPORTER"), false);
    private static final Actor WORKER = new Actor(2L, Set.of("WORKER"), false);
    private static final Actor ADMIN = new Actor(3L, Set.of("SYS_ADMIN"), false);

    @Mock
    private RepairOrderMapper repairOrderMapper;
    @Mock
    private OrderAttachmentMapper orderAttachmentMapper;
    @Mock
    private AdminCampusScopePort adminCampusScopePort;
    @Mock
    private ObjectProvider<WorkerDirectoryPort> workerDirectoryPortProvider;
    @Mock
    private WorkerDirectoryPort workerDirectoryPort;
    @Mock
    private ObjectProvider<FileStorageService> fileStorageServiceProvider;
    @Mock
    private FileStorageService fileStorageService;

    private WorkOrderAttachmentServiceImpl service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        service = new WorkOrderAttachmentServiceImpl(repairOrderMapper, orderAttachmentMapper,
                adminCampusScopePort, workerDirectoryPortProvider, fileStorageServiceProvider, clock);
    }

    @Test
    void reporterBindsFileInSameTransaction() {
        givenOrder(1L, 2L);
        givenFilesEnabled();

        service.attach(ORDER_ID, FILE_ID, 1, "REPORT", REPORTER);

        verify(fileStorageService).bind(FILE_ID, ORDER_ID, REPORTER);
        verify(orderAttachmentMapper).insert(any());
    }

    @Test
    void unassignedWorkerIsRejected() {
        givenOrder(1L, 3L);
        when(workerDirectoryPortProvider.getIfAvailable()).thenReturn(workerDirectoryPort);
        when(workerDirectoryPort.findWorkerIdByUserId(2L)).thenReturn(Optional.of(2L));

        assertThatThrownBy(() -> service.attach(ORDER_ID, FILE_ID, 1, "REPAIR_BEFORE", WORKER))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(403));
        verify(orderAttachmentMapper, never()).insert(any());
    }

    @Test
    void assignedWorkerCanBind() {
        givenOrder(1L, 2L);
        givenFilesEnabled();
        when(workerDirectoryPortProvider.getIfAvailable()).thenReturn(workerDirectoryPort);
        when(workerDirectoryPort.findWorkerIdByUserId(2L)).thenReturn(Optional.of(2L));

        service.attach(ORDER_ID, FILE_ID, 1, "REPAIR_AFTER", WORKER);

        verify(fileStorageService).bind(FILE_ID, ORDER_ID, WORKER);
        verify(orderAttachmentMapper).insert(any());
    }

    @Test
    void adminCanBind() {
        givenOrder(1L, 2L);
        givenFilesEnabled();

        service.attach(ORDER_ID, FILE_ID, 1, "RESULT", ADMIN);

        verify(fileStorageService).bind(FILE_ID, ORDER_ID, ADMIN);
    }

    @Test
    void logisticsAdminOutsideCampusIsRejected() {
        givenOrder(1L, 2L);
        Actor logisticsAdmin = new Actor(5L, Set.of("LOGISTICS_ADMIN"), false);
        when(adminCampusScopePort.hasCampusAccess(5L, null)).thenReturn(false);

        assertThatThrownBy(() -> service.attach(ORDER_ID, FILE_ID, 1, "RESULT", logisticsAdmin))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(403));
        verify(orderAttachmentMapper, never()).insert(any());
    }

    @Test
    void bindFailurePreventsAttachmentInsert() {
        givenOrder(1L, 2L);
        when(fileStorageServiceProvider.getIfAvailable()).thenReturn(fileStorageService);
        org.mockito.Mockito.doThrow(new BusinessException(410, "未绑定文件已过期"))
                .when(fileStorageService).bind(FILE_ID, ORDER_ID, REPORTER);

        assertThatThrownBy(() -> service.attach(ORDER_ID, FILE_ID, 1, "REPORT", REPORTER))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(410));
        verify(orderAttachmentMapper, never()).insert(any());
    }

    @Test
    void duplicateAttachmentIsRejectedBeforeBind() {
        givenOrder(1L, 2L);
        when(orderAttachmentMapper.countByOrderFileType(ORDER_ID, FILE_ID, "REPORT")).thenReturn(1);

        assertThatThrownBy(() -> service.attach(ORDER_ID, FILE_ID, 1, "REPORT", REPORTER))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(409));
        verify(fileStorageServiceProvider, never()).getIfAvailable();
    }

    private void givenOrder(long reporterId, Long workerId) {
        RepairOrder order = new RepairOrder();
        order.setId(ORDER_ID);
        order.setReporterId(reporterId);
        order.setWorkerId(workerId);
        when(repairOrderMapper.selectById(ORDER_ID)).thenReturn(order);
        org.mockito.Mockito.lenient()
                .when(orderAttachmentMapper.countByOrderFileType(anyLong(), anyLong(), anyString()))
                .thenReturn(0);
    }

    private void givenFilesEnabled() {
        when(fileStorageServiceProvider.getIfAvailable()).thenReturn(fileStorageService);
    }
}
