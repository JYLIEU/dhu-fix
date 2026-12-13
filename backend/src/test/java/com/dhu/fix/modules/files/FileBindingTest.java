package com.dhu.fix.modules.files;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.files.config.LocalDiskStorageConfig;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.files.entity.FileMetadata;
import com.dhu.fix.modules.files.mapper.FileMetadataMapper;
import com.dhu.fix.modules.files.service.ExpiredFileCleanup;
import com.dhu.fix.modules.files.service.FileStorageServiceImpl;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.function.Executable;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.Set;
import java.util.concurrent.*;

import static com.dhu.fix.modules.files.FileStorageServiceTest.*;
import static org.junit.jupiter.api.Assertions.*;

class FileBindingTest {
    @TempDir static Path root;
    private static AnnotationConfigApplicationContext context;
    private static FileStorageService files;
    private static FileMetadataMapper mapper;
    private static ExpiredFileCleanup cleanup;
    private static TestManager manager;
    private static JdbcTemplate jdbc;
    private static final Actor ADMIN = new Actor(10L, Set.of("SYS_ADMIN"), false);

    static class TestClock extends Clock {
        volatile Instant now = NOW;
        public Instant instant() { return now; }
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
    }

    static class TestManager extends CommitFailureTransactionManager {
        final ThreadLocal<Runnable> beforeCommit = new ThreadLocal<>();
        TestManager(DataSource source) { super(source); }
        @Override protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {
            if (beforeCommit.get() != null) beforeCommit.get().run();
            super.doCommit(status);
        }
    }

    @Configuration
    @EnableTransactionManagement
    @Import({LocalDiskStorageConfig.class, FileStorageServiceImpl.class, ExpiredFileCleanup.class})
    static class Config {
        private final TestConfig db = new TestConfig();
        @Bean DataSource source() { return db.dataSource(); }
        @Bean SqlSessionFactory factory(DataSource source) throws Exception { return db.sqlSessionFactory(source); }
        @Bean MapperFactoryBean<FileMetadataMapper> metadata(SqlSessionFactory factory) {
            return db.fileMetadataMapper(factory);
        }
        @Bean TestManager manager(DataSource source) { return new TestManager(source); }
        @Bean TestClock clock() { return new TestClock(); }
    }

    @BeforeAll static void start() {
        context = new AnnotationConfigApplicationContext();
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                "dhu-fix.files.enabled=true", "dhu-fix.files.cleanup-enabled=true",
                "dhu-fix.files.root-directory=" + root.toString().replace('\\','/'),
                "dhu-fix.files.max-pixels=4000000", "dhu-fix.files.unbound-ttl=PT2H");
        context.register(Config.class);
        context.refresh();
        files = context.getBean(FileStorageService.class);
        mapper = context.getBean(FileMetadataMapper.class);
        manager = context.getBean(TestManager.class);
        cleanup = context.getBean(ExpiredFileCleanup.class);
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
    }

    @AfterAll static void close() {
        if (jdbc != null) jdbc.execute("SHUTDOWN");
        context.close();
    }

    @BeforeEach void reset() {
        manager.failCommit.set(false);
        context.getBean(TestClock.class).now = NOW;
        jdbc.update("DELETE FROM file_metadata");
    }

    private long upload() throws Exception {
        return files.upload(ImageValidationServiceTest.png(), OWNER).fileId();
    }

    private static void rejects(int status, Executable action) {
        assertEquals(status, assertThrows(BusinessException.class, action).getCode());
    }

    private static void expire() { context.getBean(TestClock.class).now = NOW.plusSeconds(7200); }

    @Test void productionUploadAndBinding() throws Exception {
        long id = upload();
        FileMetadata before = mapper.findById(id);
        assertEquals(OWNER.userId().longValue(), before.getOwnerId());
        assertTrue(Files.isRegularFile(root.resolve(before.getObjectKey())));
        assertNull(before.getBoundOrderId());
        files.bind(id, 100, OWNER);
        expire();
        files.bind(id, 100, OWNER);
        rejects(409, () -> files.bind(id, 101, OWNER));
        rejects(403, () -> files.bind(id, 100, ADMIN));
        var bound = mapper.findById(id);
        assertEquals("BOUND", bound.getBindingState());
        assertEquals(100L, bound.getBoundOrderId());
        assertEquals(before.getObjectKey(), bound.getObjectKey());
        assertEquals(NOW, bound.getUpdatedAt());
    }

    @Test void uploadCannotJoinBusinessTransaction() throws Exception {
        var png = ImageValidationServiceTest.png();
        assertThrows(IllegalTransactionStateException.class, () -> new TransactionTemplate(manager)
                .executeWithoutResult(s -> files.upload(png, OWNER)));
    }

    @Test void rejectsInvalidIdentityAndForeignOwners() throws Exception {
        long id = upload();
        for (Actor actor : new Actor[]{null, new Actor(null, Set.of(), false),
                new Actor(0L, Set.of(), false), new Actor(OWNER.userId(), Set.of(), true)}) {
            rejects(401, () -> files.bind(id, 44, actor));
            rejects(401, () -> files.accessUrl(id, actor));
        }
        rejects(400, () -> files.bind(id, 0, OWNER));
        rejects(403, () -> files.bind(id, 44, ADMIN));
        rejects(403, () -> files.bind(id, 44, new Actor(88L, Set.of("WORKER"), false)));
        assertEquals("UNBOUND", mapper.findById(id).getBindingState());
    }

    @Test void missingMetadataOrObjectCannotBind() throws Exception {
        rejects(404, () -> files.bind(Long.MAX_VALUE, 44, OWNER));
        long id = upload();
        Files.delete(root.resolve(mapper.findById(id).getObjectKey()));
        rejects(404, () -> files.bind(id, 44, OWNER));
        assertNull(mapper.findById(id).getBoundOrderId());
    }

    @Test void exactDeadlineIsExpired() throws Exception {
        long id = upload();
        expire();
        rejects(410, () -> files.bind(id, 44, OWNER));
        assertEquals("UNBOUND", mapper.findById(id).getBindingState());
    }

    @Test void storageConstraintRejectsInconsistentOrderAndState() throws Exception {
        long id = upload();
        for (String assignment : new String[]{"binding_state='BOUND'", "bound_order_id=44",
                "binding_state='BOUND',bound_order_id=0", "binding_state='OTHER'"}) {
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                    () -> jdbc.update("UPDATE file_metadata SET " + assignment + " WHERE id=?", id));
        }
        assertEquals("UNBOUND", mapper.findById(id).getBindingState());
    }

    @Test void subsequentBusinessFailureRollsBackBinding() throws Exception {
        long id = upload();
        assertThrows(IllegalStateException.class, () -> new TransactionTemplate(manager).executeWithoutResult(s -> {
            files.bind(id, 44, OWNER);
            assertEquals(44L, mapper.findById(id).getBoundOrderId());
            throw new IllegalStateException("simulated downstream attachment insert failure");
        }));
        assertEquals("UNBOUND", mapper.findById(id).getBindingState());
        assertNull(mapper.findById(id).getBoundOrderId());
        files.bind(id, 45, OWNER);
    }

    @Test void exactlyOneCompetingOrderWins() throws Exception {
        long id = upload();
        var pool = Executors.newFixedThreadPool(2);
        var barrier = new CyclicBarrier(2);
        try {
            var a = pool.submit(() -> compete(barrier, id, 41));
            var b = pool.submit(() -> compete(barrier, id, 42));
            long first = a.get(10, TimeUnit.SECONDS);
            long second = b.get(10, TimeUnit.SECONDS);
            assertTrue((first == 41 && second == 0) || (first == 0 && second == 42));
            assertEquals(first + second, mapper.findById(id).getBoundOrderId());
        } finally {
            pool.shutdownNow();
        }
    }

    private long compete(CyclicBarrier barrier, long id, long order) throws Exception {
        barrier.await(5, TimeUnit.SECONDS);
        try {
            files.bind(id, order, OWNER);
            return order;
        } catch (BusinessException failure) {
            assertEquals(409, failure.getCode());
            return 0;
        }
    }

    @Test void noPrivateUrlWithoutM2EvenForOwnerOrAdmin() throws Exception {
        long id = upload();
        rejects(404, () -> files.accessUrl(Long.MAX_VALUE, OWNER));
        rejects(404, () -> files.accessUrl(id, OWNER));
        files.bind(id, 44, OWNER);
        for (Actor user : new Actor[]{OWNER, ADMIN, new Actor(77L, Set.of("WORKER"), false)}) {
            rejects(503, () -> files.accessUrl(id, user));
        }
    }

    @Test void removesOnlyExpiredUnboundFiles() throws Exception {
        long expired = upload(), bound = upload();
        var oldPath = root.resolve(mapper.findById(expired).getObjectKey());
        files.bind(bound, 11, OWNER);
        expire();
        long live = upload();
        cleanup.sweep();
        assertFalse(Files.exists(oldPath));
        assertNull(mapper.findById(expired));
        for (long id : new long[]{bound, live}) {
            assertTrue(Files.isRegularFile(root.resolve(mapper.findById(id).getObjectKey())));
        }
    }

    @Test void storageFailureRetainsMetadataAndDoesNotBlockNextFile() throws Exception {
        long bad = upload(), good = upload();
        var path = root.resolve(mapper.findById(bad).getObjectKey());
        Files.delete(path);
        Files.createDirectory(path);
        expire();
        cleanup.sweep();
        assertTrue(Files.isDirectory(path));
        assertNotNull(mapper.findById(bad));
        assertNull(mapper.findById(good));
        Files.delete(path);
        cleanup.sweep();
        assertNull(mapper.findById(bad));
    }

    @Test void retriesAfterDatabaseCommitFailure() throws Exception {
        long id = upload();
        var path = root.resolve(mapper.findById(id).getObjectKey());
        expire();
        manager.failCommit.set(true);
        cleanup.sweep();
        assertFalse(Files.exists(path));
        assertNotNull(mapper.findById(id));
        cleanup.sweep();
        assertNull(mapper.findById(id));
    }

    @Test void cleanupRechecksAfterConcurrentBindCommits() throws Exception {
        long id = upload();
        var pool = Executors.newSingleThreadExecutor();
        try {
            var job = new TransactionTemplate(manager).execute(status -> {
                files.bind(id, 44, OWNER);
                expire();
                var pending = pool.submit(cleanup::sweep);
                // Wait until the H2 cleanup connection is actually waiting for our row lock.
                awaitRowLock();
                return pending;
            });
            job.get(5, TimeUnit.SECONDS);
            var bound = mapper.findById(id);
            assertEquals(44L, bound.getBoundOrderId());
            assertTrue(Files.exists(root.resolve(bound.getObjectKey())));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test void bindCannotReviveADeletedFile() throws Exception {
        long id = upload();
        var path = root.resolve(mapper.findById(id).getObjectKey());
        expire();
        var pool = Executors.newSingleThreadExecutor();
        var blocked = new CompletableFuture<Future<BusinessException>>();
        try {
            // Start bind while the real cleanup DELETE is still uncommitted.
            manager.beforeCommit.set(() -> {
                blocked.complete(pool.submit(() -> assertThrows(BusinessException.class,
                        () -> files.bind(id, 44, OWNER))));
                awaitRowLock();
            });
            cleanup.sweep();
            assertEquals(404, blocked.get(5, TimeUnit.SECONDS).get(5, TimeUnit.SECONDS).getCode());
            assertNull(mapper.findById(id));
            assertFalse(Files.exists(path));
        } finally {
            manager.beforeCommit.remove();
            pool.shutdownNow();
        }
    }

    private static void awaitRowLock() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.SESSIONS "
                + "WHERE BLOCKER_ID IS NOT NULL", Integer.class) == 0) {
            if (System.nanoTime() > deadline) fail("expected a blocked row lock");
            Thread.yield();
        }
    }
}
