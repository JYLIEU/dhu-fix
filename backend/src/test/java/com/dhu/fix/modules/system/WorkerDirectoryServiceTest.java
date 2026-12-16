package com.dhu.fix.modules.system;

import com.dhu.fix.modules.system.contracts.DictionaryService;
import com.dhu.fix.modules.system.contracts.WorkerDirectoryService;
import com.dhu.fix.modules.system.mapper.DictionaryMapper;
import com.dhu.fix.modules.system.mapper.WorkerProfileMapper;
import com.dhu.fix.modules.system.service.impl.DictionaryServiceImpl;
import com.dhu.fix.modules.system.service.impl.WorkerDirectoryServiceImpl;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WorkerDirectoryServiceTest {
    static final Instant NOW = Instant.parse("2026-12-04T08:00:00Z");
    private static AnnotationConfigApplicationContext context;
    private static WorkerDirectoryService service;
    private static JdbcTemplate jdbc;

    @Configuration
    @EnableTransactionManagement
    @Import({WorkerDirectoryServiceImpl.class, DictionaryServiceImpl.class})
    static class TestConfig {
        @Bean
        DataSource dataSource() {
            DriverManagerDataSource source = new DriverManagerDataSource(
                    "jdbc:h2:mem:worker_" + UUID.randomUUID()
                            + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000", "sa", "");
            new ResourceDatabasePopulator(new ClassPathResource("schema-worker-directory-h2.sql")).execute(source);
            return source;
        }

        @Bean
        SqlSessionFactory sqlSessionFactory(DataSource source) throws Exception {
            SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
            factory.setDataSource(source);
            factory.setMapperLocations(new ClassPathResource("mapper/system/WorkerProfileMapper.xml"),
                    new ClassPathResource("mapper/system/DictionaryMapper.xml"));
            return factory.getObject();
        }

        @Bean
        MapperFactoryBean<WorkerProfileMapper> workerMapper(SqlSessionFactory factory) {
            MapperFactoryBean<WorkerProfileMapper> mapper = new MapperFactoryBean<>(WorkerProfileMapper.class);
            mapper.setSqlSessionFactory(factory);
            return mapper;
        }

        @Bean
        MapperFactoryBean<DictionaryMapper> dictionaryMapper(SqlSessionFactory factory) {
            MapperFactoryBean<DictionaryMapper> mapper = new MapperFactoryBean<>(DictionaryMapper.class);
            mapper.setSqlSessionFactory(factory);
            return mapper;
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource source) {
            return new DataSourceTransactionManager(source);
        }

        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @BeforeAll
    static void open() {
        context = new AnnotationConfigApplicationContext(TestConfig.class);
        service = context.getBean(WorkerDirectoryService.class);
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
    }

    @AfterAll
    static void close() {
        if (context != null) {
            new JdbcTemplate(context.getBean(DataSource.class)).execute("SHUTDOWN");
            context.close();
        }
    }

    static void seed(JdbcTemplate database) {
        for (String table : new String[]{"worker_area", "worker_skill", "worker_profile", "sys_user_role",
                "sys_role", "sys_user", "campus_location", "fault_category"}) {
            database.update("DELETE FROM " + table);
        }
        database.update("INSERT INTO sys_user (id, status) VALUES (2001,'ENABLED')");
        database.update("INSERT INTO sys_role VALUES (1,'WORKER'),(2,'REPORTER')");
        database.update("INSERT INTO sys_user_role VALUES (2001,1)");
        database.update("INSERT INTO campus_location(id,parent_id,level,name,status) VALUES "
                + "(1,NULL,1,'校区','ENABLED'),(2,1,2,'楼栋','ENABLED'),"
                + "(3,2,3,'教室','ENABLED'),(4,2,3,'走廊','ENABLED'),"
                + "(10,NULL,1,'另一校区','ENABLED')");
        database.update("INSERT INTO fault_category VALUES (7,'水电','ENABLED'),(8,'门窗','ENABLED')");
        database.update("INSERT INTO worker_profile(id,user_id,base_location_id,on_duty,capacity) "
                + "VALUES (101,2001,2,TRUE,2)");
        database.update("INSERT INTO worker_skill VALUES (101,7,60)");
        database.update("INSERT INTO worker_area VALUES (101,1)");
    }

    @BeforeEach
    void reset() {
        seed(jdbc);
    }

    @Test
    void returnsRealProfileAndUserIdsAndContractDefaults() {
        var candidates = service.findEligible(7, 3);
        assertEquals(1, candidates.size());
        var candidate = candidates.get(0);
        assertEquals(101, candidate.workerId());
        assertEquals(2001, candidate.userId());
        assertEquals(2, candidate.capacity());
        assertEquals(0, candidate.activeCount());
        assertEquals(60, candidate.proficiency());
        assertEquals(80, candidate.qualityScore());
        assertNull(candidate.distanceMeters());
        assertNull(candidate.lastAssignedAt());
        assertThrows(UnsupportedOperationException.class, candidates::clear);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE sys_user SET status='DISABLED' WHERE id=2001",
            "DELETE FROM sys_user WHERE id=2001",
            "UPDATE sys_user_role SET role_id=2 WHERE user_id=2001",
            "DELETE FROM sys_user_role WHERE user_id=2001",
            "UPDATE worker_profile SET on_duty=FALSE WHERE id=101",
            "UPDATE worker_skill SET category_id=8 WHERE worker_id=101",
            "DELETE FROM worker_skill WHERE worker_id=101",
            "UPDATE worker_area SET location_id=10 WHERE worker_id=101",
            "DELETE FROM worker_area WHERE worker_id=101",
            "UPDATE worker_profile SET capacity=0 WHERE id=101",
            "UPDATE worker_profile SET active_count=2 WHERE id=101",
            "UPDATE fault_category SET status='DISABLED' WHERE id=7",
            "UPDATE campus_location SET status='DISABLED' WHERE id=3",
            "UPDATE campus_location SET status='DISABLED' WHERE id=2",
            "UPDATE campus_location SET status='DISABLED' WHERE id=1",
            "UPDATE campus_location SET parent_id=999 WHERE id=3",
            "UPDATE campus_location SET parent_id=999 WHERE id=1",
            "UPDATE worker_profile SET base_location_id=3 WHERE id=101",
            "UPDATE worker_profile SET base_location_id=999 WHERE id=101"
    })
    void rejectsIneligibleWorker(String sql) {
        jdbc.update(sql);
        assertTrue(service.findEligible(7, 3).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3})
    void matchesCampusBuildingOrExactLocation(long area) {
        jdbc.update("UPDATE worker_area SET location_id=? WHERE worker_id=101", area);
        assertEquals(1, service.findEligible(7, 3).size());
        assertEquals(area == 3 ? 0 : 1, service.findEligible(7, 4).size());
    }

    @Test
    void multipleRegionsAndRolesDoNotDuplicateCandidates() {
        jdbc.update("INSERT INTO worker_area VALUES (101,2),(101,3)");
        jdbc.update("INSERT INTO sys_user_role VALUES (2001,2)");
        assertEquals(1, service.findEligible(7, 3).size());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 100})
    void proficiencyBoundariesAreEligible(int proficiency) {
        jdbc.update("UPDATE worker_skill SET proficiency=?", proficiency);
        assertEquals(proficiency, service.findEligible(7, 3).get(0).proficiency());
    }

    @Test
    void nullableBaseAndInvalidInputs() {
        jdbc.update("UPDATE worker_profile SET base_location_id=NULL");
        assertEquals(1, service.findEligible(7, 3).size());
        assertTrue(service.findEligible(999, 3).isEmpty());
        assertTrue(service.findEligible(7, 999).isEmpty());
        assertTrue(service.findEligible(7, 2).isEmpty());
        assertTrue(service.findEligible(-1, 0).isEmpty());
    }

    @Test
    void hasSingleServiceAndMapperAndReusesDictionaryImplementation() {
        assertEquals(1, context.getBeansOfType(WorkerDirectoryService.class).size());
        assertEquals(1, context.getBeansOfType(WorkerProfileMapper.class).size());
        DictionaryService dictionary = context.getBean(DictionaryService.class);
        assertTrue(dictionary.isValidLocation(3));
        assertTrue(dictionary.isActiveCategory(7));
        jdbc.update("UPDATE campus_location SET status='DISABLED' WHERE id=1");
        assertFalse(dictionary.isValidLocation(3));
        assertTrue(service.findEligible(7, 3).isEmpty());
    }
}
