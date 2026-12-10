package com.dhu.fix.modules.system;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.contracts.WorkerDirectoryService;
import com.dhu.fix.modules.system.mapper.WorkerProfileMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class WorkerCapacityTransactionTest {
    private static AnnotationConfigApplicationContext context;
    private static WorkerDirectoryService service;
    private static WorkerProfileMapper mapper;
    private static JdbcTemplate jdbc;
    private static TransactionTemplate transaction;

    @BeforeAll
    static void open() {
        context = new AnnotationConfigApplicationContext(WorkerDirectoryServiceTest.TestConfig.class);
        service = context.getBean(WorkerDirectoryService.class);
        mapper = context.getBean(WorkerProfileMapper.class);
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
    }

    @AfterAll
    static void close() {
        if (context != null) {
            new JdbcTemplate(context.getBean(DataSource.class)).execute("SHUTDOWN");
            context.close();
        }
    }

    @BeforeEach
    void reset() {
        WorkerDirectoryServiceTest.seed(jdbc);
    }

    private int activeCount() {
        return jdbc.queryForObject("SELECT active_count FROM worker_profile WHERE id=101", Integer.class);
    }

    @Test
    void requiresExistingTransactionForBothMutations() {
        assertThrows(IllegalTransactionStateException.class, () -> service.lockAndReserve(101, 7, 3));
        assertThrows(IllegalTransactionStateException.class, () -> service.release(101));
        assertEquals(0, activeCount());
    }

    @Test
    void reservesAndReleasesInCallerTransactionAndUsesClock() {
        transaction.executeWithoutResult(status -> {
            var profile = mapper.selectForUpdate(101);
            assertEquals(2001, profile.userId());
            assertEquals(2L, profile.baseLocationId());
            assertTrue(profile.onDuty());
            assertTrue(service.lockAndReserve(101, 7, 3));
            assertEquals(1, activeCount());
            assertEquals(WorkerDirectoryServiceTest.NOW,
                    jdbc.queryForObject("SELECT last_assigned_at FROM worker_profile WHERE id=101", Timestamp.class).toInstant());
            service.release(101);
            assertEquals(0, activeCount());
        });
        assertEquals(0, activeCount());
    }

    @Test
    void outerRollbackRestoresCountAndAssignmentTimestamp() {
        assertThrows(IllegalStateException.class, () -> transaction.executeWithoutResult(status -> {
            assertTrue(service.lockAndReserve(101, 7, 3));
            throw new IllegalStateException("模拟调用方业务失败");
        }));
        assertEquals(0, activeCount());
        assertNull(jdbc.queryForObject("SELECT last_assigned_at FROM worker_profile WHERE id=101", Timestamp.class));
        jdbc.update("UPDATE worker_profile SET active_count=1 WHERE id=101");
        transaction.executeWithoutResult(status -> {
            service.release(101);
            status.setRollbackOnly();
        });
        assertEquals(1, activeCount());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE sys_user SET status='DISABLED' WHERE id=2001",
            "DELETE FROM sys_user WHERE id=2001",
            "DELETE FROM sys_user_role WHERE user_id=2001",
            "UPDATE worker_profile SET on_duty=FALSE WHERE id=101",
            "DELETE FROM worker_skill WHERE worker_id=101",
            "UPDATE worker_area SET location_id=10 WHERE worker_id=101",
            "UPDATE fault_category SET status='DISABLED' WHERE id=7",
            "UPDATE campus_location SET status='DISABLED' WHERE id=1",
            "UPDATE campus_location SET status='DISABLED' WHERE id=2",
            "UPDATE campus_location SET status='DISABLED' WHERE id=3",
            "UPDATE worker_profile SET active_count=2 WHERE id=101",
            "UPDATE worker_profile SET capacity=0 WHERE id=101",
            "UPDATE worker_profile SET base_location_id=3 WHERE id=101"
    })
    void rechecksEligibilityAfterCandidateWasReturned(String sql) {
        assertEquals(1, service.findEligible(7, 3).size());
        transaction.executeWithoutResult(status -> {
            mapper.selectForUpdate(101);
            jdbc.update(sql);
        });
        Integer countBefore = activeCount();
        assertFalse(transaction.<Boolean>execute(status -> service.lockAndReserve(101, 7, 3)));
        assertEquals(countBefore, activeCount());
    }

    @Test
    void missingProfileAndZeroCountHaveExplicitOutcomes() {
        assertFalse(transaction.<Boolean>execute(status -> service.lockAndReserve(999, 7, 3)));
        BusinessException missing = assertThrows(BusinessException.class,
                () -> transaction.executeWithoutResult(status -> service.release(999)));
        assertEquals(409, missing.getCode());
        BusinessException zero = assertThrows(BusinessException.class,
                () -> transaction.executeWithoutResult(status -> service.release(101)));
        assertEquals(409, zero.getCode());
        assertEquals(0, activeCount());
    }

    @Test
    void concurrentReservationNeverExceedsCapacity() throws Exception {
        jdbc.update("UPDATE worker_profile SET capacity=1 WHERE id=101");
        List<Boolean> results = race(8, () -> transaction.execute(status -> service.lockAndReserve(101, 7, 3)));
        assertEquals(1, results.stream().filter(Boolean::booleanValue).count());
        assertEquals(1, activeCount());
    }

    @Test
    void concurrentReleaseNeverMakesCountNegative() throws Exception {
        jdbc.update("UPDATE worker_profile SET active_count=1 WHERE id=101");
        List<Boolean> results = race(8, () -> {
            try {
                transaction.executeWithoutResult(status -> service.release(101));
                return true;
            } catch (BusinessException conflict) {
                assertEquals(409, conflict.getCode());
                return false;
            }
        });
        assertEquals(1, results.stream().filter(Boolean::booleanValue).count());
        assertEquals(0, activeCount());
    }

    @Test
    void reservationWaitsForProfileLockedRoleChangeThenRejects() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch profileLocked = new CountDownLatch(1);
        CountDownLatch allowCommit = new CountDownLatch(1);
        CountDownLatch reservationStarted = new CountDownLatch(1);
        try {
            Future<?> roleChange = pool.submit(() -> transaction.executeWithoutResult(status -> {
                mapper.selectForUpdate(101);
                jdbc.update("DELETE FROM sys_user_role WHERE user_id=2001");
                profileLocked.countDown();
                await(allowCommit);
            }));
            assertTrue(profileLocked.await(5, TimeUnit.SECONDS));
            Future<Boolean> reservation = pool.submit(() -> {
                reservationStarted.countDown();
                return transaction.execute(status -> service.lockAndReserve(101, 7, 3));
            });
            assertTrue(reservationStarted.await(5, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, () -> reservation.get(200, TimeUnit.MILLISECONDS));
            allowCommit.countDown();
            roleChange.get(10, TimeUnit.SECONDS);
            assertFalse(reservation.get(10, TimeUnit.SECONDS));
            assertEquals(0, activeCount());
        } finally {
            allowCommit.countDown();
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void schemaEnforcesCapacityProficiencyAndUniqueAssociations() {
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE worker_profile SET capacity=-1 WHERE id=101"));
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE worker_profile SET active_count=-1 WHERE id=101"));
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE worker_profile SET active_count=3 WHERE id=101"));
        jdbc.update("UPDATE worker_profile SET active_count=1 WHERE id=101");
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE worker_profile SET capacity=0 WHERE id=101"));
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE worker_skill SET proficiency=101"));
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE worker_skill SET proficiency=-1"));
        assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO worker_skill VALUES (101,7,20)"));
        assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO worker_area VALUES (101,1)"));
        assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO worker_profile(id,user_id,capacity) VALUES (102,2001,1)"));
        jdbc.update("INSERT INTO worker_profile(id,user_id,capacity) VALUES (102,2002,0)");
        assertFalse(jdbc.queryForObject("SELECT on_duty FROM worker_profile WHERE id=102", Boolean.class));
        assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO worker_profile(id,user_id) VALUES (103,2003)"));
    }

    @Test
    void databaseFailurePropagatesInsteadOfBecomingIneligible() {
        jdbc.execute("ALTER TABLE worker_area RENAME TO unavailable_worker_area");
        try {
            assertThrows(DataAccessException.class, () -> service.findEligible(7, 3));
            assertThrows(DataAccessException.class,
                    () -> transaction.execute(status -> service.lockAndReserve(101, 7, 3)));
            assertEquals(0, activeCount());
        } finally {
            jdbc.execute("ALTER TABLE unavailable_worker_area RENAME TO worker_area");
        }
    }

    private static <T> List<T> race(int threads, Callable<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    await(start);
                    return task.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(15, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            start.countDown();
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("测试同步等待超时");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("测试同步等待中断", interrupted);
        }
    }
}
