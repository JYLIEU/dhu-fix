package com.dhu.fix.modules.maintenance.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.TransitionCommand;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.inventory.mapper.MaterialRequestDetailMapper;
import com.dhu.fix.modules.maintenance.dto.AcceptOrderDTO;
import com.dhu.fix.modules.maintenance.dto.CompleteRepairDTO;
import com.dhu.fix.modules.maintenance.entity.RepairRecord;
import com.dhu.fix.modules.maintenance.mapper.MaintenanceTaskMapper;
import com.dhu.fix.modules.maintenance.mapper.RepairRecordMapper;
import com.dhu.fix.modules.maintenance.vo.MaintenanceTaskView;
import com.dhu.fix.modules.workorder.contracts.WorkOrderAttachmentService;
import com.dhu.fix.modules.workorder.contracts.WorkOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MaintenanceServiceImplTest {

    @Mock
    private MaintenanceTaskMapper taskMapper;
    @Mock
    private RepairRecordMapper repairRecordMapper;
    @Mock
    private MaterialRequestDetailMapper detailMapper;
    @Mock
    private ObjectProvider<WorkOrderService> workOrderServiceProvider;
    @Mock
    private ObjectProvider<WorkOrderAttachmentService> attachmentServiceProvider;
    @Mock
    private WorkOrderService workOrderService;

    private MaintenanceServiceImpl service;

    private final Actor worker = new Actor(2001L, Set.of(RoleCodes.WORKER), false);

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        service = new MaintenanceServiceImpl(taskMapper, repairRecordMapper, detailMapper,
                workOrderServiceProvider, attachmentServiceProvider);
    }

    @Test
    void acceptCreatesRepairRecordAndCallsM2Transition() {
        MaintenanceTaskView order = order("ASSIGNED", 3L, 101L, 1);
        when(taskMapper.selectByOrderIdForUpdate(10L)).thenReturn(order);
        when(taskMapper.selectWorkerIdByUserId(2001L)).thenReturn(101L);
        when(repairRecordMapper.selectByOrderAndRound(10L, 1)).thenReturn(null, null);
        when(workOrderServiceProvider.getIfAvailable()).thenReturn(workOrderService);
        OrderSnapshot accepted = new OrderSnapshot(10L, 2001L, 101L, 1L, 1L,
                "NORMAL", "PROCESSING", 4L, 1, null);
        when(workOrderService.transition(any(TransitionCommand.class), any(Actor.class)))
                .thenReturn(accepted);

        OrderSnapshot result = service.accept(10L, new AcceptOrderDTO(3L), worker);

        assertThat(result.status()).isEqualTo("PROCESSING");
        ArgumentCaptor<RepairRecord> recordCaptor = ArgumentCaptor.forClass(RepairRecord.class);
        verify(repairRecordMapper).insert(recordCaptor.capture());
        assertThat(recordCaptor.getValue().getOrderId()).isEqualTo(10L);
        assertThat(recordCaptor.getValue().getRepairRound()).isEqualTo(1);
        assertThat(recordCaptor.getValue().getWorkerId()).isEqualTo(101L);
        assertThat(recordCaptor.getValue().getProgress()).isEqualTo("INSPECTING");

        ArgumentCaptor<TransitionCommand> commandCaptor = ArgumentCaptor.forClass(TransitionCommand.class);
        verify(workOrderService).transition(commandCaptor.capture(), any(Actor.class));
        assertThat(commandCaptor.getValue().action()).isEqualTo(OrderAction.ACCEPT);
        assertThat(commandCaptor.getValue().expectedVersion()).isEqualTo(3L);
    }

    @Test
    void acceptRejectsOrderAssignedToAnotherWorker() {
        MaintenanceTaskView order = order("ASSIGNED", 3L, 101L, 1);
        when(taskMapper.selectByOrderIdForUpdate(10L)).thenReturn(order);
        when(taskMapper.selectWorkerIdByUserId(2001L)).thenReturn(102L);

        assertThatThrownBy(() -> service.accept(10L, new AcceptOrderDTO(3L), worker))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(404);
        verify(workOrderService, never()).transition(any(), any());
    }

    @Test
    void completeRejectsUnsettledMaterialRequests() {
        MaintenanceTaskView order = order("PROCESSING", 3L, 101L, 1);
        when(taskMapper.selectByOrderIdForUpdate(10L)).thenReturn(order);
        when(taskMapper.selectWorkerIdByUserId(2001L)).thenReturn(101L);
        RepairRecord record = new RepairRecord();
        record.setId(20L);
        record.setOrderId(10L);
        record.setRepairRound(1);
        record.setWorkerId(101L);
        record.setProgress("PROCESSING");
        record.setDiagnosis("阀门老化");
        record.setMeasures("更换阀门");
        record.setStartedAt(Instant.now());
        when(repairRecordMapper.selectByOrderAndRoundForUpdate(10L, 1)).thenReturn(record);
        when(detailMapper.countUnsettledByOrderAndRound(10L, 1)).thenReturn(1L);

        assertThatThrownBy(() -> service.complete(10L, new CompleteRepairDTO(3L, null, null, null), worker))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
        verify(repairRecordMapper, never()).markFinished(anyLong(), any());
        verify(workOrderService, never()).transition(any(), any());
    }

    @Test
    void completeMarksFinishedAndCallsM2Transition() {
        MaintenanceTaskView order = order("PROCESSING", 3L, 101L, 1);
        when(taskMapper.selectByOrderIdForUpdate(10L)).thenReturn(order);
        when(taskMapper.selectWorkerIdByUserId(2001L)).thenReturn(101L);
        RepairRecord record = new RepairRecord();
        record.setId(20L);
        record.setOrderId(10L);
        record.setRepairRound(1);
        record.setWorkerId(101L);
        record.setProgress("PROCESSING");
        record.setDiagnosis("阀门老化");
        record.setMeasures("更换阀门");
        record.setStartedAt(Instant.now());
        when(repairRecordMapper.selectByOrderAndRoundForUpdate(10L, 1)).thenReturn(record);
        when(detailMapper.countUnsettledByOrderAndRound(10L, 1)).thenReturn(0L);
        when(repairRecordMapper.markFinished(anyLong(), any())).thenReturn(1);
        when(workOrderServiceProvider.getIfAvailable()).thenReturn(workOrderService);
        when(workOrderService.transition(any(TransitionCommand.class), any(Actor.class)))
                .thenReturn(new OrderSnapshot(10L, 2001L, 101L, 1L, 1L,
                        "NORMAL", "TO_ACCEPT", 4L, 1, null));

        OrderSnapshot result = service.complete(10L, new CompleteRepairDTO(3L, null, null, null), worker);

        assertThat(result.status()).isEqualTo("TO_ACCEPT");
        verify(repairRecordMapper).markFinished(anyLong(), any());
    }

    @Test
    void completePersistsContentSubmittedWithFinish() {
        MaintenanceTaskView order = order("PROCESSING", 3L, 101L, 1);
        when(taskMapper.selectByOrderIdForUpdate(10L)).thenReturn(order);
        when(taskMapper.selectWorkerIdByUserId(2001L)).thenReturn(101L);
        RepairRecord blank = record(20L, null, null);
        RepairRecord filled = record(20L, "门锁损坏", "更换门锁");
        when(repairRecordMapper.selectByOrderAndRoundForUpdate(10L, 1)).thenReturn(blank, filled);
        when(repairRecordMapper.updateProgress(any(RepairRecord.class))).thenReturn(1);
        when(detailMapper.countUnsettledByOrderAndRound(10L, 1)).thenReturn(0L);
        when(repairRecordMapper.markFinished(anyLong(), any())).thenReturn(1);
        when(workOrderServiceProvider.getIfAvailable()).thenReturn(workOrderService);
        when(workOrderService.transition(any(TransitionCommand.class), any(Actor.class)))
                .thenReturn(new OrderSnapshot(10L, 2001L, 101L, 1L, 1L,
                        "NORMAL", "TO_ACCEPT", 4L, 1, null));

        service.complete(10L, new CompleteRepairDTO(3L, null, "门锁损坏", "更换门锁"), worker);

        ArgumentCaptor<RepairRecord> captor = ArgumentCaptor.forClass(RepairRecord.class);
        verify(repairRecordMapper).updateProgress(captor.capture());
        assertThat(captor.getValue().getDiagnosis()).isEqualTo("门锁损坏");
        assertThat(captor.getValue().getMeasures()).isEqualTo("更换门锁");
        verify(repairRecordMapper).markFinished(anyLong(), any());
    }

    private RepairRecord record(long id, String diagnosis, String measures) {
        RepairRecord record = new RepairRecord();
        record.setId(id);
        record.setOrderId(10L);
        record.setRepairRound(1);
        record.setWorkerId(101L);
        record.setProgress("PROCESSING");
        record.setDiagnosis(diagnosis);
        record.setMeasures(measures);
        record.setStartedAt(Instant.now());
        return record;
    }

    private MaintenanceTaskView order(String status, long version, long workerId, int round) {
        MaintenanceTaskView order = new MaintenanceTaskView();
        order.setOrderId(10L);
        order.setStatus(status);
        order.setVersion(version);
        order.setWorkerId(workerId);
        order.setRepairRound(round);
        order.setReporterId(2001L);
        order.setPriority("NORMAL");
        return order;
    }
}
