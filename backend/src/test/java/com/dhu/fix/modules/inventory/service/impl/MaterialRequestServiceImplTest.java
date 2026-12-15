package com.dhu.fix.modules.inventory.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.inventory.dto.MaterialRequestCreateDTO;
import com.dhu.fix.modules.inventory.dto.MaterialRequestReviewDTO;
import com.dhu.fix.modules.inventory.dto.MaterialReturnDTO;
import com.dhu.fix.modules.inventory.entity.Material;
import com.dhu.fix.modules.inventory.entity.MaterialRequest;
import com.dhu.fix.modules.inventory.entity.MaterialRequestDetail;
import com.dhu.fix.modules.inventory.mapper.MaterialMapper;
import com.dhu.fix.modules.inventory.mapper.MaterialRequestDetailMapper;
import com.dhu.fix.modules.inventory.mapper.MaterialRequestMapper;
import com.dhu.fix.modules.inventory.mapper.StockRecordMapper;
import com.dhu.fix.modules.inventory.vo.MaterialRequestView;
import com.dhu.fix.modules.maintenance.entity.RepairRecord;
import com.dhu.fix.modules.maintenance.mapper.MaintenanceTaskMapper;
import com.dhu.fix.modules.maintenance.mapper.RepairRecordMapper;
import com.dhu.fix.modules.maintenance.vo.MaintenanceTaskView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MaterialRequestServiceImplTest {

    @Mock
    private MaterialRequestMapper requestMapper;
    @Mock
    private MaterialRequestDetailMapper detailMapper;
    @Mock
    private MaterialMapper materialMapper;
    @Mock
    private StockRecordMapper stockRecordMapper;
    @Mock
    private RepairRecordMapper repairRecordMapper;
    @Mock
    private MaintenanceTaskMapper taskMapper;

    private MaterialRequestServiceImpl service;

    private final Actor admin = new Actor(900L, Set.of(RoleCodes.LOGISTICS_ADMIN), false);
    private final Actor worker = new Actor(2001L, Set.of(RoleCodes.WORKER), false);

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        service = new MaterialRequestServiceImpl(requestMapper, detailMapper, materialMapper,
                stockRecordMapper, repairRecordMapper, taskMapper);
    }

    @Test
    void outboundStopsWhenSecondMaterialIsInsufficient() {
        MaterialRequest request = request(1L, "APPROVED", 2001L);
        when(requestMapper.selectByIdForUpdate(1L)).thenReturn(request);
        MaterialRequestDetail first = detail(11L, 2L, "2");
        MaterialRequestDetail second = detail(12L, 3L, "2");
        when(detailMapper.selectByRequestForUpdate(1L)).thenReturn(List.of(first, second));

        Material a = material(2L, "A", "5.00");
        Material b = material(3L, "B", "5.00");
        when(materialMapper.selectByIdForUpdate(2L)).thenReturn(a);
        when(materialMapper.selectByIdForUpdate(3L)).thenReturn(b);
        when(materialMapper.deductStock(2L, new BigDecimal("2"))).thenReturn(1);
        when(materialMapper.deductStock(3L, new BigDecimal("2"))).thenReturn(0);
        when(materialMapper.selectStockQuantity(2L)).thenReturn(new BigDecimal("8"));

        assertThatThrownBy(() -> service.confirmOutbound(1L, admin))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        // 第二项失败后不再写流水、不标记出库；真实数据库事务会回滚第一项
        verify(requestMapper, never()).markIssued(anyLong(), any());
        verify(stockRecordMapper, never()).insertRecord(any());
    }

    @Test
    void outboundIsIdempotentWhenAlreadyIssued() {
        MaterialRequest request = request(1L, "ISSUED", 2001L);
        when(requestMapper.selectByIdForUpdate(1L)).thenReturn(request);
        when(requestMapper.selectViewById(1L)).thenReturn(new MaterialRequestView());

        service.confirmOutbound(1L, admin);

        verify(materialMapper, never()).deductStock(anyLong(), any());
        verify(requestMapper, never()).markIssued(anyLong(), any());
    }

    @Test
    void returnRejectsQuantityAboveIssued() {
        MaterialRequest request = request(1L, "ISSUED", 2001L);
        when(requestMapper.selectByIdForUpdate(1L)).thenReturn(request);
        MaterialRequestDetail detail = detail(11L, 2L, "2");
        detail.setIssueUnitPrice(new BigDecimal("5.00"));
        when(detailMapper.selectByRequestForUpdate(1L)).thenReturn(List.of(detail));
        when(stockRecordMapper.selectByOperationKey("RET-1")).thenReturn(null);

        assertThatThrownBy(() -> service.returnMaterial(1L,
                new MaterialReturnDTO(2L, new BigDecimal("3"), "RET-1", null), admin))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        verify(materialMapper, never()).addStock(anyLong(), any());
    }

    @Test
    void returnUpdatesNetConsumptionAndWritesHistoricalPrice() {
        MaterialRequest request = request(1L, "ISSUED", 2001L);
        when(requestMapper.selectByIdForUpdate(1L)).thenReturn(request);
        MaterialRequestDetail detail = detail(11L, 2L, "5");
        detail.setIssueUnitPrice(new BigDecimal("6.00"));
        when(detailMapper.selectByRequestForUpdate(1L)).thenReturn(List.of(detail));
        when(stockRecordMapper.selectByOperationKey("RET-1")).thenReturn(null);
        when(detailMapper.updateReturned(11L, new BigDecimal("2"), new BigDecimal("3"), BigDecimal.ZERO))
                .thenReturn(1);
        when(materialMapper.addStock(2L, new BigDecimal("2"))).thenReturn(1);
        when(materialMapper.selectStockQuantity(2L)).thenReturn(new BigDecimal("7"));
        when(requestMapper.selectViewById(1L)).thenReturn(new MaterialRequestView());

        service.returnMaterial(1L, new MaterialReturnDTO(2L, new BigDecimal("2"), "RET-1", null), admin);

        verify(detailMapper).updateReturned(11L, new BigDecimal("2"), new BigDecimal("3"), BigDecimal.ZERO);
        ArgumentCaptor<com.dhu.fix.modules.inventory.entity.StockRecord> captor =
                ArgumentCaptor.forClass(com.dhu.fix.modules.inventory.entity.StockRecord.class);
        verify(stockRecordMapper).insertRecord(captor.capture());
        assertThat(captor.getValue().getUnitPrice()).isEqualByComparingTo("6.00");
        assertThat(captor.getValue().getQuantityDelta()).isEqualByComparingTo("2");
    }

    @Test
    void createRejectsRecordOwnedByAnotherWorker() {
        RepairRecord record = new RepairRecord();
        record.setId(5L);
        record.setOrderId(10L);
        record.setWorkerId(101L);
        when(repairRecordMapper.selectById(5L)).thenReturn(record);
        MaintenanceTaskView order = new MaintenanceTaskView();
        order.setOrderId(10L);
        order.setStatus("PROCESSING");
        order.setWorkerId(101L);
        when(taskMapper.selectByOrderId(10L)).thenReturn(order);
        when(taskMapper.selectWorkerIdByUserId(worker.userId())).thenReturn(102L);

        assertThatThrownBy(() -> service.create(new MaterialRequestCreateDTO(5L,
                List.of(new MaterialRequestCreateDTO.Detail(2L, BigDecimal.ONE))), worker))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);
    }

    @Test
    void createMovesProgressToWaitingMaterial() {
        RepairRecord record = record(5L, 10L, 101L);
        when(repairRecordMapper.selectById(5L)).thenReturn(record);
        MaintenanceTaskView order = new MaintenanceTaskView();
        order.setOrderId(10L);
        order.setStatus("PROCESSING");
        order.setWorkerId(101L);
        when(taskMapper.selectByOrderId(10L)).thenReturn(order);
        when(taskMapper.selectWorkerIdByUserId(worker.userId())).thenReturn(101L);
        Material material = material(2L, "A", "5.00");
        material.setStatus(1);
        when(materialMapper.selectBatchIds(any())).thenReturn(List.of(material));
        doAnswer(invocation -> {
            ((MaterialRequest) invocation.getArgument(0)).setId(1L);
            return 1;
        }).when(requestMapper).insert(any(MaterialRequest.class));
        when(requestMapper.selectViewById(1L)).thenReturn(new MaterialRequestView());

        service.create(new MaterialRequestCreateDTO(5L,
                List.of(new MaterialRequestCreateDTO.Detail(2L, BigDecimal.ONE))), worker);

        ArgumentCaptor<RepairRecord> captor = ArgumentCaptor.forClass(RepairRecord.class);
        verify(repairRecordMapper).updateProgress(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo(5L);
        assertThat(captor.getValue().getProgress()).isEqualTo("WAITING_MATERIAL");
    }

    @Test
    void reviewApprovedMovesProgressToProcessing() {
        MaterialRequest request = request(1L, "PENDING", 2001L);
        when(requestMapper.selectByIdForUpdate(1L)).thenReturn(request);
        when(requestMapper.updateReview(eq(1L), eq("APPROVED"), eq(admin.userId()), any())).thenReturn(1);
        when(repairRecordMapper.selectById(5L)).thenReturn(record(5L, 10L, 101L));
        when(requestMapper.selectViewById(1L)).thenReturn(new MaterialRequestView());

        service.review(1L, new MaterialRequestReviewDTO(true, null), admin);

        ArgumentCaptor<RepairRecord> captor = ArgumentCaptor.forClass(RepairRecord.class);
        verify(repairRecordMapper).updateProgress(captor.capture());
        assertThat(captor.getValue().getProgress()).isEqualTo("PROCESSING");
    }

    @Test
    void reviewKeepsFinishedRecordProgress() {
        MaterialRequest request = request(1L, "PENDING", 2001L);
        when(requestMapper.selectByIdForUpdate(1L)).thenReturn(request);
        when(requestMapper.updateReview(eq(1L), eq("APPROVED"), eq(admin.userId()), any())).thenReturn(1);
        RepairRecord finished = record(5L, 10L, 101L);
        finished.setFinishedAt(java.time.Instant.now());
        when(repairRecordMapper.selectById(5L)).thenReturn(finished);
        when(requestMapper.selectViewById(1L)).thenReturn(new MaterialRequestView());

        service.review(1L, new MaterialRequestReviewDTO(true, null), admin);

        verify(repairRecordMapper, never()).updateProgress(any());
    }

    private RepairRecord record(long id, long orderId, long workerId) {
        RepairRecord record = new RepairRecord();
        record.setId(id);
        record.setOrderId(orderId);
        record.setWorkerId(workerId);
        return record;
    }

    private MaterialRequest request(long id, String status, long requesterId) {
        MaterialRequest request = new MaterialRequest();
        request.setId(id);
        request.setStatus(status);
        request.setRequesterId(requesterId);
        request.setRepairRecordId(5L);
        return request;
    }

    private MaterialRequestDetail detail(long id, long materialId, String quantity) {
        MaterialRequestDetail detail = new MaterialRequestDetail();
        detail.setId(id);
        detail.setRequestId(1L);
        detail.setMaterialId(materialId);
        detail.setQuantity(new BigDecimal(quantity));
        detail.setReturnedQty(BigDecimal.ZERO);
        return detail;
    }

    private Material material(long id, String name, String price) {
        Material material = new Material();
        material.setId(id);
        material.setName(name);
        material.setUnitPrice(new BigDecimal(price));
        return material;
    }
}
