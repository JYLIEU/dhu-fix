package com.dhu.fix.modules.inventory.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.inventory.dto.InboundDTO;
import com.dhu.fix.modules.inventory.dto.MaterialCreateDTO;
import com.dhu.fix.modules.inventory.entity.Material;
import com.dhu.fix.modules.inventory.entity.MaterialCategory;
import com.dhu.fix.modules.inventory.entity.StockRecord;
import com.dhu.fix.modules.inventory.mapper.MaterialCategoryMapper;
import com.dhu.fix.modules.inventory.mapper.MaterialMapper;
import com.dhu.fix.modules.inventory.mapper.StockRecordMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.math.BigDecimal;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InventoryServiceImplTest {

    @Mock
    private MaterialMapper materialMapper;
    @Mock
    private MaterialCategoryMapper categoryMapper;
    @Mock
    private StockRecordMapper stockRecordMapper;

    private InventoryServiceImpl service;

    private final Actor admin = new Actor(900L, Set.of(RoleCodes.LOGISTICS_ADMIN), false);

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        service = new InventoryServiceImpl(materialMapper, categoryMapper, stockRecordMapper);
    }

    @Test
    void createMaterialInitializesStockToZero() {
        MaterialCategory category = new MaterialCategory();
        category.setId(1L);
        category.setStatus(1);
        when(categoryMapper.selectById(1L)).thenReturn(category);
        when(materialMapper.selectCount(any())).thenReturn(0L);
        when(materialMapper.selectById(any())).thenAnswer(inv -> {
            Material m = new Material();
            m.setId(10L);
            m.setStockQuantity(BigDecimal.ZERO);
            return m;
        });

        Material created = service.createMaterial(new MaterialCreateDTO(
                "M-001", 1L, "水龙头", "DN15", "个",
                new BigDecimal("12.50"), new BigDecimal("5")), admin);

        ArgumentCaptor<Material> captor = ArgumentCaptor.forClass(Material.class);
        verify(materialMapper).insert(captor.capture());
        assertThat(captor.getValue().getStockQuantity()).isEqualByComparingTo("0");
        assertThat(created.getStockQuantity()).isEqualByComparingTo("0");
    }

    @Test
    void inboundAddsStockAndWritesSignedRecord() {
        Material material = new Material();
        material.setId(2L);
        material.setName("灯泡");
        material.setUnitPrice(new BigDecimal("5.00"));
        when(stockRecordMapper.selectByOperationKey("IN-1")).thenReturn(null);
        when(materialMapper.selectById(2L)).thenReturn(material);
        when(materialMapper.addStock(2L, new BigDecimal("10"))).thenReturn(1);
        when(materialMapper.selectStockQuantity(2L)).thenReturn(new BigDecimal("15"));

        StockRecord record = service.inbound(new InboundDTO(2L, new BigDecimal("10"),
                new BigDecimal("5.00"), "IN-1"), admin);

        assertThat(record.getQuantityDelta()).isEqualByComparingTo("10");
        assertThat(record.getBalanceAfter()).isEqualByComparingTo("15");
        assertThat(record.getMovementType()).isEqualTo("INBOUND");
        verify(stockRecordMapper).insertRecord(any(StockRecord.class));
    }

    @Test
    void inboundSameOperationKeyIsIdempotent() {
        StockRecord existing = new StockRecord();
        existing.setId(7L);
        existing.setMaterialId(2L);
        existing.setMovementType("INBOUND");
        existing.setQuantityDelta(new BigDecimal("10"));
        when(stockRecordMapper.selectByOperationKey("IN-1")).thenReturn(existing);

        StockRecord result = service.inbound(new InboundDTO(2L, new BigDecimal("10"),
                new BigDecimal("5.00"), "IN-1"), admin);

        assertThat(result.getId()).isEqualTo(7L);
        verify(materialMapper, never()).addStock(anyLong(), any());
        verify(stockRecordMapper, never()).insertRecord(any(StockRecord.class));
    }

    @Test
    void inboundConflictingOperationKeyIsRejected() {
        StockRecord existing = new StockRecord();
        existing.setId(7L);
        existing.setMaterialId(3L);
        existing.setMovementType("INBOUND");
        existing.setQuantityDelta(new BigDecimal("1"));
        when(stockRecordMapper.selectByOperationKey("IN-1")).thenReturn(existing);

        assertThatThrownBy(() -> service.inbound(new InboundDTO(2L, new BigDecimal("10"),
                new BigDecimal("5.00"), "IN-1"), admin))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
    }
}
