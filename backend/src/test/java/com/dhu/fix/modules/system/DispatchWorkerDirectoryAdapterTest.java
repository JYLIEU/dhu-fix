package com.dhu.fix.modules.system;

import com.dhu.fix.modules.dispatch.mapper.DispatchWorkerProfileMapper;
import com.dhu.fix.modules.dispatch.spi.EvaluationQualityScoreAdapter;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.dispatch.spi.WorkerProfileDirectoryAdapter;
import com.dhu.fix.modules.system.service.impl.DispatchWorkerDirectoryAdapter;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class DispatchWorkerDirectoryAdapterTest {
    private static AnnotationConfigApplicationContext context;
    private static JdbcTemplate jdbc;
    private static WorkerDirectoryPort port;

    @BeforeAll
    static void open() {
        context = new AnnotationConfigApplicationContext();
        context.register(WorkerDirectoryServiceTest.TestConfig.class, DispatchWorkerDirectoryAdapter.class,
                WorkerProfileDirectoryAdapter.class, EvaluationQualityScoreAdapter.class);
        context.registerBean("dispatchProfiles", MapperFactoryBean.class, () -> {
            var factory = new MapperFactoryBean<>(DispatchWorkerProfileMapper.class);
            factory.setSqlSessionFactory(context.getBean(SqlSessionFactory.class));
            return factory;
        });
        context.refresh();
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        port = context.getBean(WorkerDirectoryPort.class);
    }

    @AfterAll
    static void close() {
        if (jdbc != null) jdbc.execute("SHUTDOWN");
        context.close();
    }

    @BeforeEach
    void seed() {
        WorkerDirectoryServiceTest.seed(jdbc);
    }

    @Test
    void prefersNormalizedDirectoryOverTemporaryAdapter() {
        assertEquals(2, context.getBeansOfType(WorkerDirectoryPort.class).size());
        assertInstanceOf(DispatchWorkerDirectoryAdapter.class, port);
        assertEquals(Optional.of(101L), port.findWorkerIdByUserId(2001));
        assertTrue(port.findWorkerIdByUserId(101).isEmpty());
        var candidates = port.findEligible(7, 3);
        assertEquals(1, candidates.size());
        var w = candidates.get(0);
        assertEquals(101, w.workerId());
        assertEquals(2001, w.userId());
        assertEquals(60, w.proficiency());
        assertEquals(80, w.qualityScore());
        assertNull(w.distanceMeters());
        assertTrue(port.findEligible(8, 3).isEmpty());
        jdbc.update("UPDATE worker_area SET location_id=10");
        assertTrue(port.findEligible(7, 3).isEmpty());
    }

    @Test
    void excludesDisabledAccountsAndRemovedRoles() {
        jdbc.update("UPDATE sys_user SET status='DISABLED'");
        assertTrue(port.findWorkerIdByUserId(2001).isEmpty());
        assertTrue(port.findEligible(7, 3).isEmpty());
        jdbc.update("UPDATE sys_user SET status='ENABLED'");
        jdbc.update("DELETE FROM sys_user_role");
        assertTrue(port.findWorkerIdByUserId(2001).isEmpty());
    }

    @Test
    void rechecksSkillAndSharesCallerTransaction() {
        var tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        tx.executeWithoutResult(status -> {
            assertFalse(port.lockAndReserve(101, 8, 3));
            assertTrue(port.lockAndReserve(101, 7, 3));
            assertEquals(1, port.findEligible(7, 3).get(0).activeCount());
            port.release(101);
            assertEquals(0, port.findEligible(7, 3).get(0).activeCount());
            assertTrue(port.lockAndReserve(101, 7, 3));
            status.setRollbackOnly();
        });
        assertEquals(0, port.findEligible(7, 3).get(0).activeCount());
    }
}
