package com.dhu.fix.modules.system;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.CurrentActorProvider;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.exception.GlobalExceptionHandler;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.system.contracts.AdminScopeService;
import com.dhu.fix.modules.system.contracts.DictionaryService;
import com.dhu.fix.modules.system.contracts.WorkerDirectoryService;
import com.dhu.fix.modules.system.controller.AdminScopeController;
import com.dhu.fix.modules.system.mapper.AdminScopeMapper;
import com.dhu.fix.modules.system.service.AdminScopeManagementService;
import com.dhu.fix.modules.system.service.impl.*;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CampusDirectoryIntegrationTest {
    private static final Actor SYS = new Actor(1L, Set.of("SYS_ADMIN"), false);
    private static final Actor LOGISTICS = new Actor(11L, Set.of("LOGISTICS_ADMIN"), false);
    private static final String API = "/api/admin/campus-grants";
    private static final ThreadLocal<Actor> caller = new ThreadLocal<>();
    private static AnnotationConfigApplicationContext context;
    private static JdbcTemplate jdbc;
    private static AdminScopeManagementService admin;
    private static AdminScopeService scopes;
    private static IdentityDirectoryGateway gateway;
    private static DictionaryService dictionary;
    private static MockMvc mvc;

    @Configuration
    @EnableTransactionManagement
    @Import({WorkerDirectoryServiceImpl.class, DictionaryServiceImpl.class, AdminScopeServiceImpl.class,
            AdminScopeManagementService.class, M4IdentityDirectoryAdapter.class,
            AdminScopeController.class, ActorAccessor.class})
    static class Config extends WorkerDirectoryServiceTest.TestConfig {
        @Override @Bean
        SqlSessionFactory sqlSessionFactory(DataSource source) throws Exception {
            var factory = new SqlSessionFactoryBean();
            factory.setDataSource(source);
            factory.setMapperLocations(new ClassPathResource("mapper/system/WorkerProfileMapper.xml"),
                    new ClassPathResource("mapper/system/DictionaryMapper.xml"),
                    new ClassPathResource("mapper/system/AdminScopeMapper.xml"));
            return factory.getObject();
        }

        @Bean MapperFactoryBean<AdminScopeMapper> scopeMapper(SqlSessionFactory factory) {
            var bean = new MapperFactoryBean<>(AdminScopeMapper.class);
            bean.setSqlSessionFactory(factory);
            return bean;
        }

        @Bean CurrentActorProvider currentActorProvider() {
            return () -> {
                if (caller.get() == null) throw new BusinessException(401, "未登录");
                return caller.get();
            };
        }
    }

    @BeforeAll static void open() {
        context = new AnnotationConfigApplicationContext(Config.class);
        var source = context.getBean(DataSource.class);
        jdbc = new JdbcTemplate(source);
        new ResourceDatabasePopulator(new ClassPathResource("m1-campus-scope-h2.sql")).execute(source);
        admin = context.getBean(AdminScopeManagementService.class);
        scopes = context.getBean(AdminScopeService.class);
        gateway = context.getBean(IdentityDirectoryGateway.class);
        dictionary = context.getBean(DictionaryService.class);
        mvc = MockMvcBuilders.standaloneSetup(context.getBean(AdminScopeController.class))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @BeforeEach void reset() {
        jdbc.update("DELETE FROM sys_user_campus");
        jdbc.update("UPDATE sys_user SET status='ENABLED' WHERE id=11");
        jdbc.update("UPDATE sys_user SET status='DISABLED' WHERE id=2001");
        jdbc.update("UPDATE campus_location SET status='ENABLED' WHERE id=10");
        jdbc.update("UPDATE sys_user_role SET role_id=2 WHERE user_id=12");
        caller.remove();
    }

    @AfterEach void clear() { caller.remove(); }

    @AfterAll static void close() {
        if (jdbc != null) jdbc.execute("SHUTDOWN");
        if (context != null) context.close();
    }

    @Test void historicalWorkerUsesAccountId() {
        var directory = context.getBean(WorkerDirectoryService.class);
        assertInstanceOf(M4IdentityDirectoryAdapter.class, gateway);
        assertEquals(OptionalLong.of(2001), directory.findUserIdByWorkerId(101));
        assertEquals(OptionalLong.of(2001), gateway.findUserIdByWorkerId(101));
        for (long id : new long[]{2001, 0, -1, 999}) assertTrue(gateway.findUserIdByWorkerId(id).isEmpty());
    }

    @Test void enabledWorkerAlsoMapsByProfileId() {
        jdbc.update("UPDATE sys_user SET status='ENABLED' WHERE id=2001");
        assertEquals(OptionalLong.of(2001), gateway.findUserIdByWorkerId(101));
        assertTrue(gateway.findUserIdByWorkerId(2001).isEmpty());
    }

    @Test void resolvesRootsBuildingsRoomsAndDeeperHistory() {
        for (long id : new long[]{20, 21, 22, 23, 24}) {
            assertEquals(OptionalLong.of(20), dictionary.resolveCampusId(id));
            assertEquals(20, gateway.resolveCampusIdByLocationId(id));
        }
        assertTrue(dictionary.isValidLocation(22));
        assertFalse(dictionary.isValidLocation(21));
    }

    @Test void disabledHistoryIsNotSelectable() {
        assertEquals(OptionalLong.of(20), dictionary.resolveCampusId(25));
        assertEquals(OptionalLong.of(40), dictionary.resolveCampusId(26));
        assertFalse(dictionary.isValidLocation(25));
        assertFalse(dictionary.isValidLocation(26));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, 999, 31, 32, 33, 34, 35, 36, 37, 38})
    void brokenChainFailsClosed(long id) {
        assertTrue(dictionary.resolveCampusId(id).isEmpty());
        assertEquals(409, assertThrows(BusinessException.class,
                () -> gateway.resolveCampusIdByLocationId(id)).getCode());
    }

    @Test void explicitGrantsOnlyInBothDirections() {
        admin.grant(11, 10, SYS);
        admin.grant(11, 10, SYS);
        admin.grant(12, 20, SYS);
        assertEquals(List.of(11L), gateway.listAdminUserIdsByCampus(10));
        assertEquals(List.of(12L), gateway.listAdminUserIdsByCampus(20));
        assertEquals(List.of(10L), gateway.listCampusIds(11));
        assertTrue(scopes.listCampusIds(1).isEmpty());
        assertTrue(scopes.listCampusIds(15).isEmpty());
        assertTrue(scopes.listAdminUserIdsByCampus(30).isEmpty());
        assertTrue(scopes.listAdminUserIdsByCampus(0).isEmpty());
        assertTrue(scopes.listCampusIds(-1).isEmpty());
        admin.grant(11, 20, SYS);
        assertEquals(List.of(10L, 20L), scopes.listCampusIds(11));
        assertEquals(List.of(11L, 12L), scopes.listAdminUserIdsByCampus(20));
        admin.revoke(11, 20, SYS);
        admin.revoke(11, 20, SYS);
        assertEquals(List.of(12L), scopes.listAdminUserIdsByCampus(20));
        assertEquals(List.of(10L), scopes.listCampusIds(11));
    }

    @Test void inactiveRolesAccountsAndCampusesAreExcluded() {
        admin.grant(11, 10, SYS);
        admin.grant(12, 20, SYS);
        admin.grant(15, 10, SYS);
        jdbc.update("UPDATE sys_user SET status='DISABLED' WHERE id=11");
        jdbc.update("UPDATE sys_user_role SET role_id=3 WHERE user_id=12");
        assertEquals(List.of(15L), scopes.listAdminUserIdsByCampus(10));
        assertTrue(scopes.listAdminUserIdsByCampus(20).isEmpty());
        assertTrue(scopes.listCampusIds(11).isEmpty());
        assertTrue(scopes.listCampusIds(12).isEmpty());
        jdbc.update("UPDATE campus_location SET status='DISABLED' WHERE id=10");
        assertTrue(scopes.listAdminUserIdsByCampus(10).isEmpty());
        assertTrue(scopes.listCampusIds(15).isEmpty());
        assertEquals(3, admin.list(null, null, SYS).size());
        admin.revoke(11, 10, SYS);
        assertTrue(admin.list(11L, null, SYS).isEmpty());
    }

    @Test void invalidGrantsAreRejected() {
        for (long id : new long[]{1, 13, 14, 999, -1}) {
            assertThrows(BusinessException.class, () -> admin.grant(id, 10, SYS));
        }
        for (long id : new long[]{21, 22, 36, 40, 999, 0}) {
            assertThrows(BusinessException.class, () -> admin.grant(11, id, SYS));
        }
        assertTrue(admin.list(null, null, SYS).isEmpty());
    }

    @Test void controllerRejectsInvalidTargetsWithoutLeavingGrants() throws Exception {
        caller.set(SYS);
        mvc.perform(put(API + "/999/10")).andExpect(status().isNotFound());
        mvc.perform(put(API + "/13/10")).andExpect(status().isBadRequest());
        mvc.perform(put(API + "/14/10")).andExpect(status().isBadRequest());
        mvc.perform(put(API + "/11/21")).andExpect(status().isBadRequest());
        mvc.perform(put(API + "/11/40")).andExpect(status().isBadRequest());
        mvc.perform(get(API)).andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test void concurrentGrantKeepsSingleRelationship() throws Exception {
        var ready = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Void> grant = () -> {
                ready.await(3, TimeUnit.SECONDS);
                admin.grant(11, 10, SYS);
                return null;
            };
            var first = pool.submit(grant);
            var second = pool.submit(grant);
            first.get(6, TimeUnit.SECONDS);
            second.get(6, TimeUnit.SECONDS);
            assertEquals(1, admin.list(null, null, SYS).size());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test void serviceChecksActorEvenWithoutController() {
        assertThrows(BusinessException.class, () -> admin.grant(11, 10, LOGISTICS));
        assertThrows(BusinessException.class, () -> admin.list(null, null, LOGISTICS));
        assertThrows(BusinessException.class, () -> admin.revoke(12, 10, LOGISTICS));
        assertThrows(BusinessException.class, () -> admin.grant(11, 10, new Actor(1L, SYS.roles(), true)));
    }

    @Test void controllerUsesTrustedCreatorAndSupportsFilters() throws Exception {
        caller.set(SYS);
        mvc.perform(put(API + "/11/10").param("createdBy", "999")).andExpect(status().isOk());
        mvc.perform(put(API + "/12/20")).andExpect(status().isOk());
        mvc.perform(get(API).param("userId", "11").param("campusId", "10"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].createdBy").value(1))
                .andExpect(jsonPath("$.data[0].campusId").value(10));
        mvc.perform(delete(API + "/11/10")).andExpect(status().isOk());
        mvc.perform(delete(API + "/11/10")).andExpect(status().isOk());
        assertTrue(scopes.listCampusIds(11).isEmpty());
    }

    @Test void controllerRejectsAnonymousAndNonSystemAdmins() throws Exception {
        mvc.perform(get(API)).andExpect(status().isUnauthorized());
        admin.grant(11, 10, SYS);
        for (Actor actor : List.of(LOGISTICS, new Actor(14L, Set.of("REPORTER"), false),
                new Actor(2001L, Set.of("WORKER"), false))) {
            caller.set(actor);
            mvc.perform(get(API)).andExpect(status().isForbidden());
            mvc.perform(put(API + "/11/20")).andExpect(status().isForbidden());
            mvc.perform(put(API + "/12/20")).andExpect(status().isForbidden());
            mvc.perform(delete(API + "/11/10")).andExpect(status().isForbidden());
        }
        assertEquals(List.of(10L), scopes.listCampusIds(11));
    }
}
