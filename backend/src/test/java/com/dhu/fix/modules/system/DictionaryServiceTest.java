package com.dhu.fix.modules.system;

import com.dhu.fix.modules.system.contracts.DictionaryService;
import com.dhu.fix.modules.system.mapper.DictionaryMapper;
import com.dhu.fix.modules.system.mapper.CatalogMapper;
import com.dhu.fix.modules.system.service.impl.DictionaryServiceImpl;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import javax.sql.DataSource;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class DictionaryServiceTest {

    private static AnnotationConfigApplicationContext context;
    private static DictionaryService service;
    private static JdbcTemplate jdbc;
    private static CatalogMapper catalogMapper;
    private static SqlSessionFactory sessionFactory;

    @Configuration
    @Import(DictionaryServiceImpl.class)
    static class TestConfig {
        @Bean
        DataSource dataSource() {
            return new DriverManagerDataSource(
                    "jdbc:h2:mem:m1_dictionary;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "sa", "");
        }

        @Bean
        SqlSessionFactory sqlSessionFactory(DataSource dataSource) throws Exception {
            // 只加载 M1 字典 XML，不启动身份服务或其他成员模块。
            new ResourceDatabasePopulator(new ClassPathResource("schema-dictionary-h2.sql"))
                    .execute(dataSource);
            SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
            factory.setDataSource(dataSource);
            factory.setMapperLocations(
                    new ClassPathResource("mapper/system/CatalogMapper.xml"),
                    new ClassPathResource("mapper/system/DictionaryMapper.xml"));
            return factory.getObject();
        }

        @Bean
        MapperFactoryBean<CatalogMapper> catalogMapper(SqlSessionFactory factory) {
            MapperFactoryBean<CatalogMapper> mapper = new MapperFactoryBean<>(CatalogMapper.class);
            mapper.setSqlSessionFactory(factory);
            return mapper;
        }

        @Bean
        MapperFactoryBean<DictionaryMapper> dictionaryMapper(SqlSessionFactory factory) {
            MapperFactoryBean<DictionaryMapper> mapper = new MapperFactoryBean<>(DictionaryMapper.class);
            mapper.setSqlSessionFactory(factory);
            return mapper;
        }
    }

    @BeforeAll
    static void openContext() {
        context = new AnnotationConfigApplicationContext(TestConfig.class);
        service = context.getBean(DictionaryService.class);
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        catalogMapper = context.getBean(CatalogMapper.class);
        sessionFactory = context.getBean(SqlSessionFactory.class);
    }

    @AfterAll
    static void closeContext() {
        if (context != null) {
            context.close();
        }
    }

    @BeforeEach
    void seed() {
        jdbc.update("DELETE FROM campus_location");
        jdbc.update("DELETE FROM fault_category");
        jdbc.update("INSERT INTO campus_location(id,parent_id,level,name,status) VALUES "
                + "(1,NULL,1,'校区','ENABLED'),(2,1,2,'楼栋','ENABLED'),"
                + "(3,2,3,'教室','ENABLED'),(4,2,3,'走廊','ENABLED')");
        jdbc.update("INSERT INTO fault_category(id,name,status) VALUES "
                + "(1,'水电','ENABLED'),(2,'门窗','DISABLED')");
        clearSecondLevelCache();
    }

    private void clearSecondLevelCache() {
        var cache = sessionFactory.getConfiguration().getCache(CatalogMapper.class.getName());
        if (cache != null) {
            cache.clear();
        }
    }

    @Test
    void acceptsRoomsAndPublicAreas() {
        assertTrue(service.isValidLocation(3));
        assertTrue(service.isValidLocation(4));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, 999, 1, 2})
    void rejectsMissingOrNonTerminalTargets(long id) {
        assertFalse(service.isValidLocation(id));
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3})
    void rejectsAnyDisabledNode(long id) {
        jdbc.update("UPDATE campus_location SET status='DISABLED' WHERE id=?", id);
        clearSecondLevelCache(); // direct JDBC changes bypass MyBatis cache invalidation.
        assertFalse(service.isValidLocation(3));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE campus_location SET level=2 WHERE id=3",
            "UPDATE campus_location SET level=4 WHERE id=3",
            "UPDATE campus_location SET level=1 WHERE id=2",
            "UPDATE campus_location SET level=3 WHERE id=1",
            "UPDATE campus_location SET parent_id=999 WHERE id=3",
            "UPDATE campus_location SET parent_id=NULL WHERE id=3",
            "UPDATE campus_location SET parent_id=999 WHERE id=2",
            "UPDATE campus_location SET parent_id=NULL WHERE id=2",
            "UPDATE campus_location SET parent_id=999 WHERE id=1",
            "UPDATE campus_location SET parent_id=3 WHERE id=1",
            "UPDATE campus_location SET parent_id=3 WHERE id=3",
            "UPDATE campus_location SET parent_id=3 WHERE id=2",
            "UPDATE campus_location SET parent_id=1 WHERE id=3",
            "DELETE FROM campus_location WHERE id=2",
            "DELETE FROM campus_location WHERE id=1",
            "UPDATE campus_location SET status=NULL WHERE id=3",
            "UPDATE campus_location SET status='UNKNOWN' WHERE id=2"
    })
    void rejectsBrokenHierarchyOrInvalidStatus(String sql) {
        jdbc.update(sql);
        clearSecondLevelCache(); // direct SQL is outside the mapper invalidation protocol.
        assertFalse(service.isValidLocation(3));
    }

    @Test
    void categoryMustExistAndBeEnabled() {
        assertTrue(service.isActiveCategory(1));
        assertFalse(service.isActiveCategory(2));
        assertFalse(service.isActiveCategory(999));
        assertFalse(service.isActiveCategory(0));
        assertFalse(service.isActiveCategory(-1));
        jdbc.update("UPDATE fault_category SET status='UNKNOWN' WHERE id=1");
        clearSecondLevelCache();
        assertFalse(service.isActiveCategory(1));
        jdbc.update("UPDATE fault_category SET status=NULL WHERE id=1");
        clearSecondLevelCache();
        assertFalse(service.isActiveCategory(1));
    }

    @Test
    void hasExactlyOneServiceAndMapperBean() {
        assertEquals(1, context.getBeansOfType(DictionaryService.class).size());
        assertEquals(1, context.getBeansOfType(DictionaryMapper.class).size());
    }

    @Test
    void catalogCachesPagesAndCountsWhileValidationReadsCurrentData() {
        var page = catalogMapper.items("fault-types", null, null, "ENABLED", null, 0, 10);
        assertEquals(1, page.size());
        assertEquals(1, catalogMapper.countItems("fault-types", null, null, "ENABLED", null));
        assertTrue(service.isActiveCategory(1));

        // Bypass MyBatis in H2 to distinguish a cache hit from a fresh query.
        assertEquals(1, jdbc.update("UPDATE fault_category SET status='DISABLED' WHERE id=1"));
        assertFalse(service.isActiveCategory(1));
        assertEquals(page, catalogMapper.items("fault-types", null, null, "ENABLED", null, 0, 10));
        assertEquals(1, catalogMapper.countItems("fault-types", null, null, "ENABLED", null));

        assertEquals(1, catalogMapper.setStatus("fault-types", 1, "DISABLED", Instant.now()));
        assertTrue(catalogMapper.items("fault-types", null, null, "ENABLED", null, 0, 10).isEmpty());
        assertEquals(0, catalogMapper.countItems("fault-types", null, null, "ENABLED", null));
    }

    @Test
    void uncachedValidationReflectsCatalogStatusChanges() {
        assertTrue(service.isValidLocation(3));
        assertTrue(service.isActiveCategory(1));

        assertEquals(1, catalogMapper.setStatus("locations", 1, "DISABLED", Instant.now()));
        assertFalse(service.isValidLocation(3));

        assertEquals(1, catalogMapper.setStatus("fault-types", 1, "DISABLED", Instant.now()));
        assertFalse(service.isActiveCategory(1));
    }
}
