package com.dhu.fix.modules.system;

import com.dhu.fix.DhuFixApplication;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.dto.WorkerProfileCreate;
import com.dhu.fix.modules.system.service.WorkerProfileCreationService;
import com.dhu.fix.security.JwtTokenService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.*;
import org.springframework.test.context.web.ServletTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronization;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.*;

@SpringBootTest(classes=DhuFixApplication.class,properties={
    "spring.datasource.url=jdbc:h2:mem:m1_creation;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
    "spring.sql.init.mode=always","spring.sql.init.schema-locations=classpath:schema-m1-auth-h2.sql,classpath:schema-worker-create-h2.sql",
    "dhu-fix.security.jwt.secret=m1-creation-test-only-secret-longer-than-32-characters",
    "dhu-fix.dev-actor.enabled=false","dhu-fix.files.enabled=false","dhu-fix.m4.scheduling.enabled=false"})
@AutoConfigureMockMvc
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners({ServletTestExecutionListener.class,DependencyInjectionTestExecutionListener.class,DirtiesContextTestExecutionListener.class})
class WorkerProfileCreationTest {
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired JwtTokenService tokens;
    @Autowired WorkerProfileCreationService creation; @Autowired PlatformTransactionManager transactions;
    private final Actor actor=new Actor(1L,Set.of("SYS_ADMIN"),false);
    private String admin,reporter;
    @BeforeEach void seed() throws Exception {
        try(var c=jdbc.getDataSource().getConnection()){assertTrue(c.getMetaData().getURL().startsWith("jdbc:h2:mem:m1_creation"));}
        for(String table:new String[]{"worker_skill","worker_area","worker_profile","campus_location","fault_category","sys_user_role","sys_role","sys_user"}) jdbc.update("DELETE FROM "+table);
        jdbc.update("INSERT INTO sys_user(id,username,password_hash,display_name,status,auth_version,created_at,updated_at) VALUES(1,'create-admin','secret-hash-sentinel','管理员','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(20,'worker-one','secret-hash-sentinel','维修甲','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(21,'worker-two','secret-hash-sentinel','维修乙','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(22,'disabled-worker','secret-hash-sentinel','停用','DISABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(30,'create-reporter','secret-hash-sentinel','报修人','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO sys_role(id,role_code,role_name) VALUES(1,'SYS_ADMIN','管理员'),(2,'WORKER','维修'),(3,'REPORTER','报修')");
        jdbc.update("INSERT INTO sys_user_role VALUES(1,1),(20,2),(21,2),(22,2),(30,3)");
        jdbc.update("INSERT INTO campus_location(id,parent_id,level,name,status) VALUES(1,NULL,1,'校区','ENABLED'),(2,1,2,'楼栋','ENABLED'),(3,2,3,'房间','ENABLED')");
        admin="Bearer "+tokens.issue(1,0);reporter="Bearer "+tokens.issue(30,0);
    }
    private org.springframework.test.web.servlet.ResultActions create(String body,String token) throws Exception {
        var r=post("/api/admin/workers").contentType(MediaType.APPLICATION_JSON).content(body);if(token!=null)r.header("Authorization",token);return mvc.perform(r);
    }
    @Test void authenticationAndRoleAreRequired() throws Exception {
        create("{\"userId\":20,\"capacity\":0}",null).andExpect(status().isUnauthorized());
        create("{\"userId\":20,\"capacity\":0}",reporter).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/workers/accounts")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/workers/accounts").header("Authorization",reporter)).andExpect(status().isForbidden());
    }
    @Test void searchOnlyEligibleUnprofiledAccountsWithoutSensitiveData() throws Exception {
        creation.create(new WorkerProfileCreate(20L,0,null),actor);
        mvc.perform(get("/api/admin/workers/accounts").header("Authorization",admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].userId").value(21)).andExpect(jsonPath("$.data.records[0]",aMapWithSize(4)))
                .andExpect(content().string(not(containsString("secret-hash-sentinel")))).andExpect(content().string(not(containsString("password"))));
        mvc.perform(get("/api/admin/workers/accounts").header("Authorization",admin).param("keyword","维修乙").param("size","1"))
                .andExpect(jsonPath("$.data.total").value(1));
        mvc.perform(get("/api/admin/workers/accounts").header("Authorization",admin).param("size","101")).andExpect(status().isBadRequest());
    }
    @ParameterizedTest @ValueSource(longs={1,22,30,999})
    void rejectsMissingDisabledOrNonWorkerAccount(long userId) throws Exception {
        create("{\"userId\":"+userId+",\"capacity\":0}",admin).andExpect(status().is(userId==999?404:400));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM worker_profile",Integer.class));
    }
    @ParameterizedTest @ValueSource(ints={0,1,2147483647})
    void generatedIdentityAndInitialStateAreTrusted(int capacity) throws Exception {
        var users=jdbc.queryForList("SELECT * FROM sys_user ORDER BY id");var roles=jdbc.queryForList("SELECT * FROM sys_user_role ORDER BY user_id");
        create("{\"userId\":20,\"capacity\":"+capacity+",\"id\":900,\"workerId\":900,\"onDuty\":true,\"activeCount\":42,\"roles\":[\"SYS_ADMIN\"]}",admin).andExpect(status().isOk());
        var row=jdbc.queryForMap("SELECT * FROM worker_profile WHERE user_id=20");
        assertNotEquals(900L,((Number)row.get("id")).longValue());assertEquals(0,((Number)row.get("active_count")).intValue());
        assertEquals(false,row.get("on_duty"));assertEquals(capacity,((Number)row.get("capacity")).intValue());
        assertNull(row.get("base_location_id"));assertNull(row.get("last_assigned_at"));assertNotNull(row.get("created_at"));
        assertEquals(users,jdbc.queryForList("SELECT * FROM sys_user ORDER BY id"));assertEquals(roles,jdbc.queryForList("SELECT * FROM sys_user_role ORDER BY user_id"));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM worker_skill",Integer.class));assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM worker_area",Integer.class));
    }
    @ParameterizedTest @ValueSource(strings={"null","-1","1.5","\"5\"","2147483648"})
    void capacityIsRequiredStrictIntegerAndNonnegative(String value) throws Exception {
        create("{\"userId\":20,\"capacity\":"+value+"}",admin).andExpect(status().isBadRequest());
    }
    @Test void optionalBaseMustBeValidBuildingAndDuplicateIs409() throws Exception {
        for(int id:new int[]{1,3,999})create("{\"userId\":20,\"capacity\":1,\"baseLocationId\":"+id+"}",admin).andExpect(status().isBadRequest());
        create("{\"userId\":20,\"capacity\":1,\"baseLocationId\":2}",admin).andExpect(status().isOk());
        create("{\"userId\":20,\"capacity\":1}",admin).andExpect(status().isConflict());
        assertEquals(2L,jdbc.queryForObject("SELECT base_location_id FROM worker_profile WHERE user_id=20",Long.class));
    }
    @Test void creationDoesNotJoinOuterTransaction() {
        new TransactionTemplate(transactions).execute(s->{
            var e=assertThrows(BusinessException.class,()->creation.create(new WorkerProfileCreate(20L,1,null),actor));assertEquals(409,e.getCode());return null;
        });
    }
    @Test void actualBeforeCommitFailureRollsBackCreation() {
        java.time.Clock failingClock=new java.time.Clock() {
            public java.time.ZoneId getZone(){return java.time.ZoneOffset.UTC;}public java.time.Clock withZone(java.time.ZoneId z){return this;}
            public java.time.Instant instant(){TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){@Override public void beforeCommit(boolean readOnly){throw new IllegalStateException("test commit failure");}});return java.time.Instant.now();}
        };
        var failing=new WorkerProfileCreationService(org.springframework.test.util.ReflectionTestUtils.getField(creation,"mapper") instanceof com.dhu.fix.modules.system.mapper.CatalogMapper m?m:null,failingClock,transactions);
        assertThrows(IllegalStateException.class,()->failing.create(new WorkerProfileCreate(20L,1,null),actor));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM worker_profile",Integer.class));
    }
    @ParameterizedTest @ValueSource(booleans={true,false})
    void concurrentCreationSameAndDifferentAccounts(boolean same) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        java.util.function.LongFunction<Callable<Integer>> task=id->()->{start.await();try{creation.create(new WorkerProfileCreate(id,1,null),actor);return 200;}catch(BusinessException e){return e.getCode();}};
        try{var a=pool.submit(task.apply(20));var b=pool.submit(task.apply(same?20:21));start.countDown();
            var statuses=java.util.List.of(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS));
            assertEquals(same?1:2,statuses.stream().filter(v->v==200).count());if(same)assertTrue(statuses.contains(409));
            assertEquals(same?1:2,jdbc.queryForObject("SELECT COUNT(*) FROM worker_profile",Integer.class));
        }finally{pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
}
