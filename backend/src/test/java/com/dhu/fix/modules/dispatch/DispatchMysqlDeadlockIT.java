package com.dhu.fix.modules.dispatch;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MySQL 并发派单死锁专项验证（真实 MySQL，不依赖 H2）。
 *
 * <p>沿用 M1 隔离库验收模式：仅可通过环境变量激活，连接串必须指向隔离库
 * dhu_fix_m2_concurrency_test，并核对 server_uuid，禁止连正式库。</p>
 *
 * <p>验证目标：WorkerDirectoryServiceImpl.lockAndReserve 在并发派单时的
 * 「失败候选人 FOR UPDATE 行锁持有至事务提交」叠加「跨工单策略排序差异」形成的死锁窗口。
 * InnoDB 死锁检测会回滚受害者事务（客户端收到 error code 1213 ER_LOCK_DEADLOCK），
 * 该异常在 Spring 下翻译为 DeadlockLoserDataAccessException，派单链路未捕获时即表现为间歇性 500。</p>
 */
@EnabledIfEnvironmentVariable(named = "M2_MYSQL_CONCURRENCY_TEST", matches = "true")
class DispatchMysqlDeadlockIT {

    private static final String DB_NAME = "dhu_fix_m2_concurrency_test";
    private static final long WORKER_A = 101L;
    private static final long WORKER_B = 102L;

    private static Connection connect() throws SQLException {
        String url = System.getenv("M2_MYSQL_TEST_URL");
        if (url == null || !url.startsWith("jdbc:mysql://127.0.0.1:3306/" + DB_NAME + "?")) {
            throw new IllegalStateException("Unapproved test URL: " + url);
        }
        Connection c = DriverManager.getConnection(url,
                System.getenv("M2_MYSQL_TEST_USER"), System.getenv("M2_MYSQL_TEST_PASSWORD"));
        try (Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT DATABASE(), @@server_uuid")) {
            r.next();
            if (!DB_NAME.equals(r.getString(1))
                    || !Objects.equals(System.getenv("M2_MYSQL_EXPECTED_UUID"), r.getString(2))) {
                c.close();
                throw new IllegalStateException("Isolated database identity mismatch");
            }
        }
        return c;
    }

    private static void seedIsolatedTable() throws SQLException {
        try (Connection c = connect(); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS worker_profile ("
                    + "id BIGINT PRIMARY KEY, user_id BIGINT NOT NULL,"
                    + "on_duty BOOLEAN NOT NULL DEFAULT TRUE,"
                    + "capacity INT NOT NULL, active_count INT NOT NULL DEFAULT 0,"
                    + "last_assigned_at DATETIME(3) NULL,"
                    + "created_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL"
                    + ") ENGINE=InnoDB");
            st.execute("DELETE FROM worker_profile");
            // capacity=1 且 active_count=1（已占满）：任何抢占都会失败，迫使事务继续遍历下一个候选人
            st.execute(String.format(
                    "INSERT INTO worker_profile VALUES (%d, %d, TRUE, 1, 1, NULL, NOW(3), NOW(3))",
                    WORKER_A, WORKER_A + 1000));
            st.execute(String.format(
                    "INSERT INTO worker_profile VALUES (%d, %d, TRUE, 1, 1, NULL, NOW(3), NOW(3))",
                    WORKER_B, WORKER_B + 1000));
        }
    }

    private static void forUpdate(Connection c, long workerId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id FROM worker_profile WHERE id = ? FOR UPDATE")) {
            ps.setLong(1, workerId);
            ps.executeQuery();
        }
    }

    private static int activeCountOf(Connection c, long workerId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT active_count FROM worker_profile WHERE id = ?")) {
            ps.setLong(1, workerId);
            try (ResultSet r = ps.executeQuery()) {
                r.next();
                return r.getInt(1);
            }
        }
    }

    /**
     * 最小确定性复现：两个事务以相反顺序对同一批 worker_profile 行加 FOR UPDATE 锁，
     * InnoDB 死锁检测必然回滚其中一方（error code 1213）。
     */
    @Test
    void crossLockOrderShouldDeadlockOnRealMysql() throws Exception {
        seedIsolatedTable();

        Connection t1 = connect();
        Connection t2 = connect();
        t1.setAutoCommit(false);
        t2.setAutoCommit(false);
        try {
            forUpdate(t1, WORKER_A);
            forUpdate(t2, WORKER_B);

            ExecutorService pool = Executors.newFixedThreadPool(1);
            Future<Void> t1Next = pool.submit(() -> {
                forUpdate(t1, WORKER_B);
                return null;
            });
            Thread.sleep(300);
            SQLException victim = assertThrows(SQLException.class, () -> forUpdate(t2, WORKER_A));
            assertEquals(1213, victim.getErrorCode(), "应触发 InnoDB 死锁（ER_LOCK_DEADLOCK）");

            assertTimeoutPreemptively(Duration.ofSeconds(5),
                    () -> t1Next.get(5, TimeUnit.SECONDS));
            pool.shutdown();
            t1.rollback();
        } finally {
            t1.close();
            t2.close();
        }
    }

    /**
     * 业务形态复现：两个「工单」按策略给出的不同首选顺序遍历候选人
     * （模拟 doAutoAssign 全量遍历 + lockAndReserve 三段语义：行锁持有至事务提交、
     * 锁内条件 UPDATE、失败继续下一个候选人）。容量占满时双方都遍历两个候选人，
     * 交叉等待形成死锁；受害者事务整体回滚，容量字段不得出现脏变更。
     */
    @Test
    void concurrentCandidateIterationShouldExposeDeadlockWindow() throws Exception {
        seedIsolatedTable();

        AtomicInteger deadlockVictims = new AtomicInteger();
        AtomicInteger completed = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(2);

        int rounds = 0;
        for (int round = 0; round < 5 && deadlockVictims.get() == 0; round++) {
            rounds++;
            CountDownLatch aligned = new CountDownLatch(1);
            Future<?> orderX = pool.submit(() -> simulateOrderDispatch(
                    new long[]{WORKER_A, WORKER_B}, aligned, deadlockVictims, completed));
            Future<?> orderY = pool.submit(() -> simulateOrderDispatch(
                    new long[]{WORKER_B, WORKER_A}, aligned, deadlockVictims, completed));
            aligned.countDown();
            orderX.get(30, TimeUnit.SECONDS);
            orderY.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertTrue(deadlockVictims.get() >= 1, "交叉锁顺序下至少出现一个死锁受害者");
        assertEquals(rounds * 2, completed.get(), "所有派单事务都应正常结束（成功或被死锁回滚），不得挂起");

        try (Connection c = connect()) {
            assertEquals(1, activeCountOf(c, WORKER_A), "死锁回滚不得造成容量脏变更");
            assertEquals(1, activeCountOf(c, WORKER_B), "死锁回滚不得造成容量脏变更");
        }
    }

    /**
     * 模拟单个工单的候选遍历：容满时遍历全部候选人，全程持有已访问候选人的行锁。
     */
    private void simulateOrderDispatch(long[] preference, CountDownLatch aligned,
                                       AtomicInteger deadlockVictims, AtomicInteger completed) {
        try (Connection c = connect()) {
            aligned.await(10, TimeUnit.SECONDS);
            c.setAutoCommit(false);
            try {
                for (long workerId : preference) {
                    forUpdate(c, workerId);
                    try (PreparedStatement ps = c.prepareStatement(
                            "UPDATE worker_profile SET active_count = active_count + 1, "
                                    + "last_assigned_at = NOW(3) "
                                    + "WHERE id = ? AND on_duty = TRUE AND capacity > 0 "
                                    + "AND active_count < capacity")) {
                        ps.setLong(1, workerId);
                        if (ps.executeUpdate() == 1) {
                            break;
                        }
                    }
                }
                c.rollback();
            } catch (SQLException ex) {
                c.rollback();
                if (ex.getErrorCode() != 1213) {
                    throw ex;
                }
                deadlockVictims.incrementAndGet();
            }
            completed.incrementAndGet();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
