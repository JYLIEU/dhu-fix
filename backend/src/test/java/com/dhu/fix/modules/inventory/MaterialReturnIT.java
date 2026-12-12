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
 * 退库集成测试（对应设计文档 M3-05 / 测试目标 MaterialReturnIT）。
 * <p>
 * 聚焦 InventoryTransactionTest 未覆盖的退库边界：仅已出库可退、退库不超领、
 * operationKey 幂等与跨命令唯一、退库不改领用单状态、历史出库单价不变、
 * 全部退完后净成本归零。
 */
@SpringBootTest
@ActiveProfiles(resolver = M3ActiveProfilesResolver.class)
class MaterialReturnIT {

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
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, title, priority, status, version, repair_round, created_at, updated_at) "
                + "VALUES (10, 'WX-20261201-1', 2001, 101, 1, 1, '水管漏水', 'NORMAL', 'PROCESSING', 3, 1, '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO repair_record (id, order_id, repair_round, worker_id, progress, diagnosis, measures, started_at) "
                + "VALUES (5, 10, 1, 101, 'PROCESSING', '阀门老化', '更换阀门', CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO material_request (id, repair_record_id, requester_id, status) "
                + "VALUES (1, 5, 2001, 'APPROVED')");
        jdbc.update("INSERT INTO material_request_detail (id, request_id, material_id, quantity, returned_qty, consumed_qty) "
                + "VALUES (11, 1, 2, 2.00, 0.00, 0.00)");
    }

    @Test
    void returnRejectsNonIssuedRequest() {
        // 领用单仍为 APPROVED（未出库），不允许退库
        assertThatThrownBy(() -> requestService.returnMaterial(1L,
                new MaterialReturnDTO(2L, new BigDecimal("1"), "RET-X", "未使用"), admin))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        assertThat(stockOf(2L)).isEqualByComparingTo("10.00");
        assertThat(countReturnRecords()).isZero();
    }

    @Test
    void returnExceedsIssuedQuantityIsRejected() {
        requestService.confirmOutbound(1L, admin); // 出库 2 个，库存剩 8

        assertThatThrownBy(() -> requestService.returnMaterial(1L,
                new MaterialReturnDTO(2L, new BigDecimal("3"), "RET-OVER", "多退"), admin))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        assertThat(stockOf(2L)).isEqualByComparingTo("8.00");
        assertThat(countReturnRecords()).isZero();
    }

    @Test
    void returnWithSameOperationKeyIsIdempotent() {
        requestService.confirmOutbound(1L, admin);

        requestService.returnMaterial(1L,
                new MaterialReturnDTO(2L, new BigDecimal("1"), "RET-IDEM", "未使用"), admin);
        BigDecimal stockAfterFirst = stockOf(2L);
        long recordsAfterFirst = countReturnRecords();

        // 相同 operationKey + 相同明细 + 相同数量：幂等返回，不重复入账
        requestService.returnMaterial(1L,
                new MaterialReturnDTO(2L, new BigDecimal("1"), "RET-IDEM", "未使用"), admin);

        assertThat(stockOf(2L)).isEqualByComparingTo(stockAfterFirst);
        assertThat(countReturnRecords()).isEqualTo(recordsAfterFirst);
        assertThat(stockOf(2L)).isEqualByComparingTo("9.00"); // 只退了一次
    }

    @Test
    void returnWithOperationKeyUsedByOutboundIsRejected() {
        requestService.confirmOutbound(1L, admin); // 产生 operation_key = 'REQ-1-OUT' 的出库流水

        // 复用已被出库命令占用的 operationKey 退库：跨命令唯一，应拒绝
        assertThatThrownBy(() -> requestService.returnMaterial(1L,
                new MaterialReturnDTO(2L, new BigDecimal("1"), "REQ-1-OUT", "冲突键"), admin))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        assertThat(countReturnRecords()).isZero();
        assertThat(stockOf(2L)).isEqualByComparingTo("8.00");
    }

    @Test
    void returnKeepsRequestIssuedAndUsesHistoricalIssuePrice() {
        requestService.confirmOutbound(1L, admin);
        // 出库后人为调高物料当前单价，验证退库仍按出库时的历史单价记账
        jdbc.update("UPDATE material SET unit_price = 99.00 WHERE id = 2");

        requestService.returnMaterial(1L,
                new MaterialReturnDTO(2L, new BigDecimal("1"), "RET-PRICE", "未使用"), admin);

        assertThat(jdbc.queryForObject("SELECT status FROM material_request WHERE id = 1", String.class))
                .isEqualTo("ISSUED"); // 退库不改变领用单状态（M4 §4 契约）
        assertThat(jdbc.queryForObject(
                "SELECT unit_price FROM stock_record WHERE operation_key = 'RET-PRICE'", BigDecimal.class))
                .isEqualByComparingTo("5.00"); // 历史出库单价，不是当前 99.00
        assertThat(inventoryQueryService.cost(10L, reporter)).isEqualByComparingTo("5.00"); // (2-1)*5
    }

    @Test
    void fullReturnBringsNetCostToZeroAndRestoresStock() {
        requestService.confirmOutbound(1L, admin);
        assertThat(inventoryQueryService.cost(10L, reporter)).isEqualByComparingTo("10.00"); // 2*5

        requestService.returnMaterial(1L,
                new MaterialReturnDTO(2L, new BigDecimal("1"), "RET-A", "未使用"), admin);
        requestService.returnMaterial(1L,
                new MaterialReturnDTO(2L, new BigDecimal("1"), "RET-B", "未使用"), admin);

        assertThat(stockOf(2L)).isEqualByComparingTo("10.00"); // 全部退回，库存恢复
        assertThat(inventoryQueryService.cost(10L, reporter)).isEqualByComparingTo("0.00");
        assertThat(jdbc.queryForObject(
                "SELECT returned_qty FROM material_request_detail WHERE id = 11", BigDecimal.class))
                .isEqualByComparingTo("2.00");
    }

    private BigDecimal stockOf(long materialId) {
        return jdbc.queryForObject("SELECT stock_quantity FROM material WHERE id = ?", BigDecimal.class, materialId);
    }

    private long countReturnRecords() {
        return jdbc.queryForObject("SELECT COUNT(1) FROM stock_record WHERE movement_type = 'RETURN'", Long.class);
    }
}
