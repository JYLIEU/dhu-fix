package com.dhu.fix.modules.system;

import com.dhu.fix.DhuFixApplication;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.dto.CatalogModels.WorkerChange;
import com.dhu.fix.modules.system.service.WorkerManagementService;
import com.dhu.fix.modules.system.contracts.WorkerDirectoryService;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.Set;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes=DhuFixApplication.class,properties={
    "spring.datasource.url=jdbc:h2:mem:m1_areas;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
    "spring.sql.init.mode=always","spring.sql.init.schema-locations=classpath:schema-m1-auth-h2.sql,classpath:schema-catalog-h2.sql",
    "dhu-fix.security.jwt.secret=m1-areas-test-only-secret-longer-than-32-characters",
    "dhu-fix.dev-actor.enabled=false","dhu-fix.files.enabled=false","dhu-fix.m4.scheduling.enabled=false"})
@AutoConfigureMockMvc
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners({ServletTestExecutionListener.class,DependencyInjectionTestExecutionListener.class,DirtiesContextTestExecutionListener.class})
class WorkerAreaManagementTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService tokens;
    @Autowired WorkerManagementService management;
    @Autowired WorkerDirectoryService candidates;
    @Autowired PlatformTransactionManager transactions;
    private String admin,reporter;
    private final Actor actor=new Actor(1L,Set.of("SYS_ADMIN"),false);
    @BeforeEach void seed() throws Exception {
        try(var c=jdbc.getDataSource().getConnection()){assertTrue(c.getMetaData().getURL().startsWith("jdbc:h2:mem:m1_areas"));}
        for(String table:new String[]{"worker_skill","worker_area","worker_profile","campus_location","fault_category","sys_user_role","sys_role","sys_user"}) jdbc.update("DELETE FROM "+table);
        jdbc.update("INSERT INTO sys_user(id,username,password_hash,display_name,status,auth_version,created_at,updated_at) VALUES(1,'area-admin','test-only','管理员','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(20,'area-worker','test-only','维修人员','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(30,'area-reporter','test-only','报修人','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO sys_role(id,role_code,role_name) VALUES(1,'SYS_ADMIN','管理员'),(2,'WORKER','维修'),(3,'REPORTER','报修')");
        jdbc.update("INSERT INTO sys_user_role(user_id,role_id) VALUES(1,1),(20,2),(30,3)");
        jdbc.update("INSERT INTO campus_location(id,parent_id,level,name,status) VALUES(1,NULL,1,'A校区','ENABLED'),(2,1,2,'A楼栋','ENABLED'),(3,2,3,'A房间','ENABLED'),(5,NULL,1,'B校区','ENABLED'),(6,5,2,'B楼栋','ENABLED'),(7,6,3,'B走廊','ENABLED')");
        jdbc.update("INSERT INTO fault_category(id,name,status) VALUES(7,'电气','ENABLED')");
        jdbc.update("INSERT INTO worker_profile(id,user_id,base_location_id,on_duty,capacity,active_count) VALUES(101,20,2,TRUE,3,2)");
        jdbc.update("INSERT INTO worker_skill VALUES(101,7,50)");jdbc.update("INSERT INTO worker_area VALUES(101,1)");
        admin="Bearer "+tokens.issue(1,0);reporter="Bearer "+tokens.issue(30,0);
    }
    private MockHttpServletRequestBuilder call(String operation,long workerId,long locationId) {
        String path="/api/admin/workers/"+workerId+"/areas";
        return switch(operation) {
            case "GET" -> get(path);
            case "POST" -> post(path).contentType(MediaType.APPLICATION_JSON).content("{\"locationId\":"+locationId+"}");
            case "DELETE" -> delete(path+"/"+locationId);
            default -> throw new IllegalArgumentException(operation);
        };
    }
    @ParameterizedTest @ValueSource(strings={"GET","POST","DELETE"})
    void operationsRequireAuthenticationAndSysAdmin(String op) throws Exception {
        mvc.perform(call(op,101,1)).andExpect(status().isUnauthorized());
        mvc.perform(call(op,101,1).header("Authorization",reporter)).andExpect(status().isForbidden());
    }
    @ParameterizedTest @ValueSource(strings={"GET","POST","DELETE"})
    void requiresWorkerProfileAndDistinguishesUserId(String op) throws Exception {
        mvc.perform(call(op,999,1).header("Authorization",admin)).andExpect(status().isNotFound());
        mvc.perform(call(op,20,1).header("Authorization",admin)).andExpect(status().isNotFound());
    }
    @Test void readsActualAreaWithoutAutomaticallyAddingBaseLocation() throws Exception {
        mvc.perform(call("GET",101,0).header("Authorization",admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].locationId").value(1))
                .andExpect(jsonPath("$.data[0].name").value("A校区")).andExpect(jsonPath("$.data[0].level").value(1))
                .andExpect(jsonPath("$.data[0].valid").value(true));
        assertEquals(2L,jdbc.queryForObject("SELECT base_location_id FROM worker_profile WHERE id=101",Long.class));
    }
    @ParameterizedTest @ValueSource(longs={5,6,7})
    void campusBuildingAndLeafCanEachBeAdded(long locationId) throws Exception {
        mvc.perform(call("POST",101,locationId).header("Authorization",admin)).andExpect(status().isOk());
        mvc.perform(call("GET",101,0).header("Authorization",admin)).andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[1].locationId").value(locationId));
    }
    @ParameterizedTest @ValueSource(strings={
        "UPDATE campus_location SET status='DISABLED' WHERE id=7",
        "UPDATE campus_location SET status='DISABLED' WHERE id=6",
        "UPDATE campus_location SET status='DISABLED' WHERE id=5",
        "UPDATE campus_location SET level=4 WHERE id=7",
        "UPDATE campus_location SET level=0 WHERE id=7",
        "UPDATE campus_location SET parent_id=999 WHERE id=7",
        "UPDATE campus_location SET parent_id=NULL WHERE id=7",
        "UPDATE campus_location SET level=1 WHERE id=6",
        "UPDATE campus_location SET parent_id=1 WHERE id=5"})
    void invalidOrDisabledChainCannotBeAdded(String mutation) throws Exception {
        jdbc.update(mutation);
        mvc.perform(call("POST",101,7).header("Authorization",admin)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM worker_area",Integer.class));
    }
    @Test void invalidLocationAndMalformedRequestsAre400() throws Exception {
        for(long id:new long[]{0,-1,999})mvc.perform(call("POST",101,id).header("Authorization",admin)).andExpect(status().isBadRequest());
        mvc.perform(call("GET",0,0).header("Authorization",admin)).andExpect(status().isBadRequest());
        for(String body:new String[]{"{}","{\"locationId\":null}","broken","{\"locationId\":\"invalid\"}"})
            mvc.perform(post("/api/admin/workers/101/areas").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
    }
    @Test void duplicateIs409AndUniqueConstraintStillExists() throws Exception {
        mvc.perform(call("POST",101,1).header("Authorization",admin)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(409));
        assertThrows(org.springframework.dao.DuplicateKeyException.class,()->jdbc.update("INSERT INTO worker_area VALUES(101,1)"));
    }
    @Test void deletesExistingAndMissingAssociationIs404() throws Exception {
        mvc.perform(call("DELETE",101,1).header("Authorization",admin)).andExpect(status().isOk());
        mvc.perform(call("DELETE",101,1).header("Authorization",admin)).andExpect(status().isNotFound());
        mvc.perform(call("DELETE",101,999).header("Authorization",admin)).andExpect(status().isNotFound());
        mvc.perform(call("GET",101,0).header("Authorization",admin)).andExpect(jsonPath("$.data.length()").value(0));
    }
    @Test void invalidHistoricalAssociationIsVisibleButNotWritten() throws Exception {
        jdbc.update("UPDATE campus_location SET status='DISABLED' WHERE id=1");
        mvc.perform(call("GET",101,0).header("Authorization",admin)).andExpect(jsonPath("$.data[0].valid").value(false));
        mvc.perform(call("DELETE",101,1).header("Authorization",admin)).andExpect(status().isBadRequest());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM worker_area",Integer.class));
    }
    @Test void onlyAssociationChangesAndForgedIdentityFieldsAreIgnored() throws Exception {
        var profile=jdbc.queryForMap("SELECT * FROM worker_profile WHERE id=101");
        var roles=jdbc.queryForList("SELECT * FROM sys_user_role ORDER BY user_id");
        var skills=jdbc.queryForList("SELECT * FROM worker_skill ORDER BY category_id");
        mvc.perform(post("/api/admin/workers/101/areas").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"locationId\":7,\"workerId\":999,\"userId\":30,\"activeCount\":0,\"capacity\":0,\"onDuty\":false,\"baseLocationId\":6,\"roles\":[\"WORKER\"],\"system\":true}"))
                .andExpect(status().isOk());
        mvc.perform(call("DELETE",101,7).header("Authorization",admin)).andExpect(status().isOk());
        assertEquals(profile,jdbc.queryForMap("SELECT * FROM worker_profile WHERE id=101"));
        assertEquals(roles,jdbc.queryForList("SELECT * FROM sys_user_role ORDER BY user_id"));
        assertEquals(skills,jdbc.queryForList("SELECT * FROM worker_skill ORDER BY category_id"));
    }
    @Test void overlappingAreasDoNotDuplicateCandidatesAndCoverageSemanticsRemain() {
        assertEquals(1,candidates.findEligible(7,3).size());
        // 历史重叠只能从旧数据进入，不能再通过新增接口写入。
        jdbc.update("INSERT INTO worker_area VALUES(101,2),(101,3)");
        assertEquals(1,candidates.findEligible(7,3).size());
        management.deleteArea(101,1,actor);management.deleteArea(101,2,actor);
        assertEquals(1,candidates.findEligible(7,3).size());
        management.deleteArea(101,3,actor);assertTrue(candidates.findEligible(7,3).isEmpty());
        for(long id:new long[]{5,6,7}) {
            management.addArea(101,id,actor);assertEquals(1,candidates.findEligible(7,7).size());
            assertTrue(candidates.findEligible(7,3).isEmpty());management.deleteArea(101,id,actor);
        }
        assertEquals(2,jdbc.queryForObject("SELECT active_count FROM worker_profile WHERE id=101",Integer.class));
    }
    @Test void associationWritesRollBackWithOuterTransaction() {
        var before=jdbc.queryForList("SELECT * FROM worker_area ORDER BY location_id");
        assertThrows(IllegalStateException.class,()->new TransactionTemplate(transactions).execute(s->{
            management.addArea(101,7,actor);management.deleteArea(101,1,actor);
            assertEquals(7L,jdbc.queryForObject("SELECT location_id FROM worker_area WHERE worker_id=101",Long.class));
            throw new IllegalStateException("test rollback");
        }));
        assertEquals(before,jdbc.queryForList("SELECT * FROM worker_area ORDER BY location_id"));
    }
    @Test void concurrentIdenticalAddsHaveOneSuccessAndOneConflict() throws Exception {
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        Callable<Integer> add=()->{start.await();try{management.addArea(101,7,actor);return 200;}catch(BusinessException e){return e.getCode();}};
        try{var a=pool.submit(add);var b=pool.submit(add);start.countDown();
            assertEquals(Set.of(200,409),Set.of(a.get(5,TimeUnit.SECONDS),b.get(5,TimeUnit.SECONDS)));
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM worker_area WHERE worker_id=101 AND location_id=7",Integer.class));
        }finally{pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    @ParameterizedTest @ValueSource(booleans={true,false})
    void areaAndCapacityWritesShareProfileLock(boolean areaFirst) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var locked=new CountDownLatch(1);var release=new CountDownLatch(1);var waiting=new CountDownLatch(1);
        try{
            var first=pool.submit(()->new TransactionTemplate(transactions).execute(s->{
                if(areaFirst)management.addArea(101,7,actor);else management.update(new WorkerChange(101,false,2),actor);
                locked.countDown();try{if(!release.await(5,TimeUnit.SECONDS))throw new IllegalStateException("test timeout");}
                catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}return true;
            }));
            assertTrue(locked.await(5,TimeUnit.SECONDS));
            var second=pool.submit(()->{waiting.countDown();if(areaFirst)management.update(new WorkerChange(101,false,2),actor);else management.addArea(101,7,actor);return true;});
            assertTrue(waiting.await(5,TimeUnit.SECONDS));assertThrows(TimeoutException.class,()->second.get(150,TimeUnit.MILLISECONDS));
            release.countDown();assertTrue(first.get(5,TimeUnit.SECONDS));assertTrue(second.get(5,TimeUnit.SECONDS));
            assertEquals(2,jdbc.queryForObject("SELECT active_count FROM worker_profile WHERE id=101",Integer.class));
            assertEquals(2,jdbc.queryForObject("SELECT capacity FROM worker_profile WHERE id=101",Integer.class));
            assertFalse(jdbc.queryForObject("SELECT on_duty FROM worker_profile WHERE id=101",Boolean.class));
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM worker_area WHERE worker_id=101 AND location_id=7",Integer.class));
        }finally{release.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }

    private java.util.List<Long> registered() {
        return jdbc.queryForList("SELECT location_id FROM worker_area WHERE worker_id=101 ORDER BY location_id",Long.class);
    }

    @Test void ancestorsBlockDirectRequestsAndSiblingRoomsAreIndependent() throws Exception {
        for(long id:new long[]{2,3})
            mvc.perform(call("POST",101,id).header("Authorization",admin)).andExpect(status().isConflict());
        management.addArea(101,6,actor);
        mvc.perform(call("POST",101,7).header("Authorization",admin)).andExpect(status().isConflict());
        management.deleteArea(101,6,actor);
        jdbc.update("INSERT INTO campus_location(id,parent_id,level,name,status) VALUES(8,6,3,'A房间','ENABLED')");
        management.addArea(101,7,actor);
        management.addArea(101,8,actor);
        assertEquals(java.util.List.of(1L,7L,8L),registered());
    }

    @Test void previewCancelConfirmAndLegacyCleanup() throws Exception {
        jdbc.update("INSERT INTO worker_area VALUES(101,6),(101,7),(102,7)");
        String path="/api/admin/workers/101/areas";
        mvc.perform(post(path+"/preview").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
            .content("{\"locationId\":5}")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.covered.length()").value(2));
        assertEquals(java.util.List.of(1L,6L,7L),registered());
        for(String ids:new String[]{"[]","[6]","[1,6,7]"}) {
            mvc.perform(post(path).header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"locationId\":5,\"confirmedLocationIds\":"+ids+"}")).andExpect(status().isConflict());
            assertEquals(java.util.List.of(1L,6L,7L),registered());
        }
        mvc.perform(post(path).header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
            .content("{\"locationId\":5,\"confirmedLocationIds\":[6,7]}")).andExpect(status().isOk());
        assertEquals(java.util.List.of(1L,5L),registered());
        assertEquals(7L,jdbc.queryForObject("SELECT location_id FROM worker_area WHERE worker_id=102",Long.class));
        jdbc.update("INSERT INTO worker_area VALUES(101,2),(101,3)");
        management.adjustArea(101,1,Set.of(2L,3L),actor);
        assertEquals(java.util.List.of(1L,5L),registered());
    }

    @Test void staleConfirmationDisabledNodesAndRollback() {
        management.addArea(101,7,actor);
        assertThrows(IllegalStateException.class,()->new TransactionTemplate(transactions).execute(t->{
            management.adjustArea(101,6,Set.of(7L),actor);
            assertEquals(java.util.List.of(1L,6L),registered());
            throw new IllegalStateException("rollback");
        }));
        assertEquals(java.util.List.of(1L,7L),registered());
        jdbc.update("UPDATE campus_location SET status='DISABLED' WHERE id=7");
        assertThrows(BusinessException.class,()->management.adjustArea(101,6,Set.of(7L),actor));
        management.addArea(101,6,actor);
        assertEquals(java.util.List.of(1L,6L,7L),registered());
    }

    @Test void concurrentCampusAndRoomCannotOverlap() throws Exception {
        var pool=Executors.newFixedThreadPool(2);
        var start=new CountDownLatch(1);
        try {
            var results=new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for(long id:new long[]{5,7}) results.add(pool.submit(()->{
                start.await();
                try { management.addArea(101,id,actor); return 200; }
                catch(BusinessException ex) { return ex.getCode(); }
            }));
            start.countDown();
            assertEquals(Set.of(200,409),Set.of(results.get(0).get(8,TimeUnit.SECONDS),results.get(1).get(8,TimeUnit.SECONDS)));
            assertEquals(2,registered().size());
        } finally { pool.shutdownNow(); }
    }
}
