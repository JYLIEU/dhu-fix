package com.dhu.fix.modules.inventory;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.inventory.contracts.InventoryQueryService;
import com.dhu.fix.modules.inventory.dto.MaterialReturnDTO;
import com.dhu.fix.modules.inventory.service.MaterialRequestService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import com.dhu.fix.modules.stub.M3ActiveProfilesResolver;

import java.math.BigDecimal;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 库存事务集成测试：验证多物料出库在第二项不足时整体回滚、退库与成本口径。
 */
@SpringBootTest
@ActiveProfiles(resolver = M3ActiveProfilesResolver.class)
class InventoryTransactionTest {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MaterialRequestService requestService;
    @Autowired
    private InventoryQueryService inventoryQueryService;

    private final Actor admin = new Actor(900L, Set.of(RoleCodes.LOGISTICS_ADMIN), false);
    private final Actor reporter = new Actor(2001L, Set.of(RoleCodes.REPORTER), false);

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM stock_record");
        jdbc.update("DELETE FROM material_request_detail");
        jdbc.update("DELETE FROM material_request");
        jdbc.update("DELETE FROM repair_record");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM material");
        jdbc.update("DELETE FROM material_category");

        jdbc.update("INSERT INTO material_category (id, name, status) VALUES (1, '水电', 1)");
        jdbc.update("INSERT INTO material (id, sku, category_id, name, unit, unit_price, stock_quantity, safe_stock, status) "
                + "VALUES (2, 'M-A', 1, '阀门', '个', 5.00, 10.00, 2.00, 1)");
        jdbc.update("INSERT INTO material (id, sku, category_id, name, unit, unit_price, stock_quantity, safe_stock, status) "
                + "VALUES (3, 'M-B', 1, '水管', '米', 10.00, 1.00, 2.00, 1)");
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, title, priority, status, version, repair_round, created_at, updated_at) "
                + "VALUES (10, 'WX-20261201-1', 2001, 101, 1, 1, '水管漏水', 'NORMAL', 'PROCESSING', 3, 1, '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO repair_record (id, order_id, repair_round, worker_id, progress, diagnosis, measures, started_at) "
                + "VALUES (5, 10, 1, 101, 'PROCESSING', '阀门老化', '更换阀门与水管', CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO material_request (id, repair_record_id, requester_id, status) "
                + "VALUES (1, 5, 2001, 'APPROVED')");
        jdbc.update("INSERT INTO material_request_detail (id, request_id, material_id, quantity, returned_qty, consumed_qty) "
                + "VALUES (11, 1, 2, 2.00, 0.00, 0.00)");
        jdbc.update("INSERT INTO material_request_detail (id, request_id, material_id, quantity, returned_qty, consumed_qty) "
                + "VALUES (12, 1, 3, 2.00, 0.00, 0.00)");
    }

    @Test
    void secondMaterialInsufficientRollsBackWholeOutbound() {
        assertThatThrownBy(() -> requestService.confirmOutbound(1L, admin))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        assertThat(stockOf(2L)).isEqualByComparingTo("10.00");
        assertThat(stockOf(3L)).isEqualByComparingTo("1.00");
        assertThat(jdbc.queryForObject("SELECT status FROM material_request WHERE id = 1", String.class))
                .isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM stock_record", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT consumed_qty FROM material_request_detail WHERE id = 11", BigDecimal.class))
                .isEqualByComparingTo("0.00");
    }

    @Test
    void outboundAndReturnUpdateStockAndNetCost() {
        jdbc.update("UPDATE material SET stock_quantity = 5.00 WHERE id = 3");
        requestService.confirmOutbound(1L, admin);

        assertThat(stockOf(2L)).isEqualByComparingTo("8.00");
        assertThat(stockOf(3L)).isEqualByComparingTo("3.00");
        assertThat(jdbc.queryForObject("SELECT status FROM material_request WHERE id = 1", String.class))
                .isEqualTo("ISSUED");
        assertThat(inventoryQueryService.cost(10L, reporter)).isEqualByComparingTo("30.00");

        requestService.returnMaterial(1L, new MaterialReturnDTO(2L, new BigDecimal("1"),
                "RET-1", "未使用"), admin);

        assertThat(stockOf(2L)).isEqualByComparingTo("9.00");
        assertThat(inventoryQueryService.cost(10L, reporter)).isEqualByComparingTo("25.00");
        assertThat(jdbc.queryForObject("SELECT movement_type FROM stock_record WHERE operation_key = 'RET-1'", String.class))
                .isEqualTo("RETURN");
    }

    private BigDecimal stockOf(long materialId) {
        return jdbc.queryForObject("SELECT stock_quantity FROM material WHERE id = ?", BigDecimal.class, materialId);
    }
}
