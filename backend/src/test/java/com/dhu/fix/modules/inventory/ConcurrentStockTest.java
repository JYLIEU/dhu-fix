package com.dhu.fix.modules.inventory;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.inventory.service.MaterialRequestService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import com.dhu.fix.modules.stub.M3ActiveProfilesResolver;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 库存并发实验：同一物料库存 5，10 个已审批领用单并发出库，每单 1 件。
 * 不变量：成功 5 单、库存不为负、无重复出库流水。
 */
@SpringBootTest
@ActiveProfiles(resolver = M3ActiveProfilesResolver.class)
class ConcurrentStockTest {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MaterialRequestService requestService;

    private final Actor admin = new Actor(900L, Set.of(RoleCodes.LOGISTICS_ADMIN), false);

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
                + "VALUES (2, 'M-A', 1, '阀门', '个', 5.00, 5.00, 2.00, 1)");
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, title, priority, status, version, repair_round, created_at, updated_at) "
                + "VALUES (10, 'WX-20261201-2', 2001, 101, 1, 1, '并发测试', 'NORMAL', 'PROCESSING', 1, 1, '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO repair_record (id, order_id, repair_round, worker_id, progress, started_at) "
                + "VALUES (5, 10, 1, 101, 'PROCESSING', CURRENT_TIMESTAMP)");
        for (int i = 1; i <= 10; i++) {
            jdbc.update("INSERT INTO material_request (id, repair_record_id, requester_id, status) "
                    + "VALUES (" + i + ", 5, 2001, 'APPROVED')");
            jdbc.update("INSERT INTO material_request_detail (id, request_id, material_id, quantity, returned_qty, consumed_qty) "
                    + "VALUES (" + (100 + i) + ", " + i + ", 2, 1.00, 0.00, 0.00)");
        }
    }

    @Test
    void concurrentOutboundNeverCreatesNegativeStockOrDuplicateFlow() throws Exception {
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 1; i <= threads; i++) {
            final long requestId = i;
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    requestService.confirmOutbound(requestId, admin);
                    return true;
                } catch (BusinessException ex) {
                    return false;
                }
            }));
        }
        start.countDown();
        int success = 0;
        for (Future<Boolean> future : futures) {
            if (future.get(30, TimeUnit.SECONDS)) {
                success++;
            }
        }
        pool.shutdown();

        assertThat(success).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT stock_quantity FROM material WHERE id = 2", BigDecimal.class))
                .isEqualByComparingTo("0.00");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM stock_record WHERE movement_type = 'OUTBOUND'", Long.class))
                .isEqualTo(5);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM material_request WHERE status = 'ISSUED'", Long.class))
                .isEqualTo(5);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM material_request WHERE status = 'APPROVED'", Long.class))
                .isEqualTo(5);
    }
}
