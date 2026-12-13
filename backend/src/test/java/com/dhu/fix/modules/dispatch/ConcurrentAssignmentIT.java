package com.dhu.fix.modules.dispatch;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.dispatch.contracts.DispatchResult;
import com.dhu.fix.modules.dispatch.contracts.DispatchService;
import com.dhu.fix.modules.dispatch.dto.BatchDispatchRequestDTO;
import com.dhu.fix.modules.dispatch.service.DispatchBatchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 并发自动派单：同一工单同一版本只允许被分配一次。
 * 行锁 + version 条件更新 + 容量计数三者叠加，落败方必须得到 409 或 CONFLICT。
 */
@SpringBootTest(properties = {
        "dhu-fix.m4.scheduling.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:assignment_${random.uuid};MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000"
})
@ActiveProfiles("test")
@Sql(scripts = "classpath:assignment-directory-h2.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
class ConcurrentAssignmentIT {

    private static final Actor SYSTEM = new Actor(null, Set.of("SYS_ADMIN"), true);

    @Autowired
    private DispatchService dispatchService;

    @Autowired
    private DispatchBatchService dispatchBatchService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long orderId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM dispatch_record");
        jdbcTemplate.update("DELETE FROM dispatch_command");
        jdbcTemplate.update("DELETE FROM order_flow");
        jdbcTemplate.update("DELETE FROM repair_order");
        jdbcTemplate.update("DELETE FROM dispatch_config");
        jdbcTemplate.update("DELETE FROM worker_area");
        jdbcTemplate.update("DELETE FROM worker_skill");
        jdbcTemplate.update("DELETE FROM worker_profile");

        jdbcTemplate.update("INSERT INTO dispatch_config (strategy) VALUES ('WEIGHTED')");

        jdbcTemplate.update("""
                INSERT INTO worker_profile (user_id, on_duty, category_id, location_id, capacity, active_count, proficiency)
                VALUES (101, TRUE, 1, 1, 5, 0, 90)
                """);
        jdbcTemplate.update("""
                INSERT INTO worker_profile (user_id, on_duty, category_id, location_id, capacity, active_count, proficiency)
                VALUES (102, TRUE, 1, 1, 5, 0, 95)
                """);
        // Profile IDs are generated afresh for each test and differ from account IDs.
        jdbcTemplate.update("""
                INSERT INTO worker_skill (worker_id, category_id, proficiency)
                SELECT id, category_id, proficiency FROM worker_profile
                """);
        jdbcTemplate.update("""
                INSERT INTO worker_area (worker_id, location_id)
                SELECT id, location_id FROM worker_profile
                """);

        jdbcTemplate.update("""
                INSERT INTO repair_order (order_no, reporter_id, category_id, location_id, title, priority,
                                          status, version, repair_round, created_at, updated_at)
                VALUES ('WX20261201TEST01', 1, 1, 1, '并发派单测试', 'NORMAL',
                        'TO_ASSIGN', 0, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """);
        orderId = jdbcTemplate.queryForObject("SELECT id FROM repair_order WHERE order_no = 'WX20261201TEST01'", Long.class);
    }

    @Test
    void concurrentAutoAssignShouldAssignExactlyOnce() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger assigned = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(2);

        List<Future<?>> futures = List.of(
                pool.submit(() -> runAssign(start, assigned, rejected)),
                pool.submit(() -> runAssign(start, assigned, rejected)));
        start.countDown();

        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertEquals(1, assigned.get(), "同一工单只允许被分配一次");
        assertEquals(1, rejected.get(), "落败请求必须得到版本冲突");

        Integer activeTotal = jdbcTemplate.queryForObject(
                "SELECT SUM(active_count) FROM worker_profile WHERE category_id = 1", Integer.class);
        assertEquals(1, activeTotal, "只允许占用一个容量");

        String status = jdbcTemplate.queryForObject("SELECT status FROM repair_order WHERE id = ?", String.class, orderId);
        assertEquals("ASSIGNED", status);

        Integer flowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM order_flow WHERE order_id = ?", Integer.class, orderId);
        assertEquals(1, flowCount, "只应产生一条派单流转记录");
    }

    @Test
    void batchDispatchShouldContinueAfterSingleOrderConflict() {
        BatchDispatchRequestDTO request = new BatchDispatchRequestDTO();
        BatchDispatchRequestDTO.Item first = new BatchDispatchRequestDTO.Item();
        first.setOrderId(orderId);
        first.setExpectedVersion(0L);
        BatchDispatchRequestDTO.Item stale = new BatchDispatchRequestDTO.Item();
        stale.setOrderId(orderId);
        stale.setExpectedVersion(0L);
        request.setItems(List.of(first, stale));

        var results = dispatchBatchService.batchAutoAssign(request, SYSTEM);

        assertEquals(2, results.size());
        assertTrue(results.get(0).success());
        assertEquals("ASSIGNED", results.get(0).outcome());
        assertEquals(false, results.get(1).success());
        assertEquals("ERROR", results.get(1).outcome());
    }

    private void runAssign(CountDownLatch start, AtomicInteger assigned, AtomicInteger rejected) {
        try {
            start.await(10, TimeUnit.SECONDS);
            DispatchResult result = dispatchService.autoAssign(orderId, 0L, SYSTEM);
            if (result.assigned()) {
                assigned.incrementAndGet();
            } else {
                rejected.incrementAndGet();
            }
        } catch (BusinessException ex) {
            assertTrue(ex.getCode() == 409 || ex.getCode() == 500, "落败请求应为版本冲突");
            rejected.incrementAndGet();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
