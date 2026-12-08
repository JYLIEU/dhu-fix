package com.dhu.fix.modules.system;

import com.dhu.fix.DhuFixApplication;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.system.dto.CatalogModels.WorkerChange;
import com.dhu.fix.modules.system.dto.WorkerBaseLocationChange;
import com.dhu.fix.modules.system.service.WorkerManagementService;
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
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes=DhuFixApplication.class,properties={
    "spring.datasource.url=jdbc:h2:mem:m1_base_location;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
    "spring.sql.init.mode=always","spring.sql.init.schema-locations=classpath:schema-m1-auth-h2.sql,classpath:schema-catalog-h2.sql",
    "dhu-fix.security.jwt.secret=m1-base-location-test-only-secret-longer-than-32-characters",
    "dhu-fix.dev-actor.enabled=false","dhu-fix.files.enabled=false","dhu-fix.m4.scheduling.enabled=false"})
@AutoConfigureMockMvc
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners({ServletTestExecutionListener.class,DependencyInjectionTestExecutionListener.class,DirtiesContextTestExecutionListener.class})
class WorkerBaseLocationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService tokens;
    @Autowired WorkerManagementService management;
    @Autowired PlatformTransactionManager transactions;
    private String admin,reporter;
    private final Actor actor=new Actor(1L,Set.of("SYS_ADMIN"),false);
    @BeforeEach void seed() throws Exception {
        try(var c=jdbc.getDataSource().getConnection()){assertTrue(c.getMetaData().getURL().startsWith("jdbc:h2:mem:m1_base_location"));}
        for(String table:new String[]{"worker_skill","worker_area","worker_profile","campus_location","fault_category","sys_user_role","sys_role","sys_user"}) jdbc.update("DELETE FROM "+table);
        jdbc.update("INSERT INTO sys_user(id,username,password_hash,display_name,status,auth_version,created_at,updated_at) VALUES(1,'base-admin','test-only','管理员','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(20,'base-worker','test-only','维修人员','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(30,'base-reporter','test-only','报修人','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO sys_role(id,role_code,role_name) VALUES(1,'SYS_ADMIN','管理员'),(2,'WORKER','维修'),(3,'REPORTER','报修')");
        jdbc.update("INSERT INTO sys_user_role(user_id,role_id) VALUES(1,1),(20,2),(30,3)");
        jdbc.update("INSERT INTO campus_location(id,parent_id,level,name,status) VALUES(1,NULL,1,'A校区','ENABLED'),(2,1,2,'A楼栋','ENABLED'),(3,2,3,'A房间','ENABLED'),(5,NULL,1,'B校区','ENABLED'),(6,5,2,'B楼栋','ENABLED')");
        jdbc.update("INSERT INTO fault_category(id,name,status) VALUES(7,'电气','ENABLED')");
        jdbc.update("INSERT INTO worker_profile(id,user_id,base_location_id,on_duty,capacity,active_count) VALUES(101,20,2,TRUE,3,2)");
        jdbc.update("INSERT INTO worker_skill VALUES(101,7,50)");jdbc.update("INSERT INTO worker_area VALUES(101,1)");
        admin="Bearer "+tokens.issue(1,0);reporter="Bearer "+tokens.issue(30,0);
    }
    private org.springframework.test.web.servlet.ResultActions change(long workerId,String body,String token) throws Exception {
        var request=put("/api/admin/workers/"+workerId+"/base-location").contentType(MediaType.APPLICATION_JSON).content(body);
        if(token!=null)request.header("Authorization",token);
        return mvc.perform(request);
    }
    private Map<String,Object> protectedFields() {
        var values=jdbc.queryForMap("SELECT * FROM worker_profile WHERE id=101");
        values.remove("base_location_id");values.remove("updated_at");return values;
    }
    @Test void administratorChangesOnlyBaseLocationAndDirectoryReflectsIt() throws Exception {
        var before=protectedFields();
        change(101,"{\"baseLocationId\":6,\"workerId\":999,\"userId\":30,\"activeCount\":0,\"capacity\":0,\"onDuty\":false}",admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));
        assertEquals(before,protectedFields());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM worker_skill WHERE worker_id=101",Integer.class));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM worker_area WHERE worker_id=101",Integer.class));
        mvc.perform(get("/api/admin/workers").param("workerId","101").header("Authorization",admin))
                .andExpect(jsonPath("$.data.records[0].baseLocationId").value(6))
                .andExpect(jsonPath("$.data.records[0].baseLocationName").value("B楼栋"))
                .andExpect(jsonPath("$.data.records[0].userId").value(20));
    }
    @Test void clearingPreservesOtherFieldsAndIsRepeatable() throws Exception {
        var before=protectedFields();
        for(int i=0;i<2;i++)change(101,"{\"baseLocationId\":null}",admin).andExpect(status().isOk());
        assertNull(jdbc.queryForObject("SELECT base_location_id FROM worker_profile WHERE id=101",Long.class));
        assertEquals(before,protectedFields());
    }
    @Test void anonymousIs401AndReporterIs403ForReadsAndWrites() throws Exception {
        change(101,"{\"baseLocationId\":6}",null).andExpect(status().isUnauthorized());
        change(101,"{\"baseLocationId\":6}",reporter).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/workers/base-locations")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/workers/base-locations").header("Authorization",reporter)).andExpect(status().isForbidden());
    }
    @Test void missingWorkerIs404AndUserIdIsNotWorkerId() throws Exception {
        change(999,"{\"baseLocationId\":6}",admin).andExpect(status().isNotFound());
        change(20,"{\"baseLocationId\":6}",admin).andExpect(status().isNotFound());
    }
    @ParameterizedTest @ValueSource(longs={999,1,3})
    void absentCampusOrRoomIsNotAcceptedAsBuilding(long location) throws Exception {
        change(101,"{\"baseLocationId\":"+location+"}",admin).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
        assertEquals(2L,jdbc.queryForObject("SELECT base_location_id FROM worker_profile WHERE id=101",Long.class));
    }
    @ParameterizedTest @ValueSource(strings={
        "UPDATE campus_location SET status='DISABLED' WHERE id=6",
        "UPDATE campus_location SET status='DISABLED' WHERE id=5",
        "UPDATE campus_location SET parent_id=999 WHERE id=6",
        "UPDATE campus_location SET parent_id=NULL WHERE id=6",
        "UPDATE campus_location SET parent_id=1 WHERE id=5",
        "UPDATE campus_location SET level=2 WHERE id=5"})
    void invalidLocationChainIsRejectedAndNotOffered(String mutation) throws Exception {
        jdbc.update(mutation);
        change(101,"{\"baseLocationId\":6}",admin).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/workers/base-locations").header("Authorization",admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(2));
    }
    @Test void validOptionsSupportPagingAndFiltering() throws Exception {
        mvc.perform(get("/api/admin/workers/base-locations").header("Authorization",admin).param("page","2").param("size","1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[0].id").value(6)).andExpect(jsonPath("$.data.records[0].campusName").value("B校区"));
        mvc.perform(get("/api/admin/workers/base-locations").header("Authorization",admin).param("keyword","A校区"))
                .andExpect(jsonPath("$.data.total").value(1)).andExpect(jsonPath("$.data.records[0].id").value(2));
    }
    @Test void invalidIdsAndPageAndJsonAre400() throws Exception {
        for(String value:new String[]{"{\"baseLocationId\":0}","{\"baseLocationId\":-1}","{\"baseLocationId\":\"invalid\"}","broken"})
            change(101,value,admin).andExpect(status().isBadRequest());
        change(0,"{\"baseLocationId\":6}",admin).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/workers/base-locations").header("Authorization",admin).param("size","101")).andExpect(status().isBadRequest());
    }
    @Test void outerTransactionFailureRollsBackBaseLocationAndOtherChanges() {
        var before=jdbc.queryForMap("SELECT * FROM worker_profile WHERE id=101");
        assertThrows(IllegalStateException.class,()->new TransactionTemplate(transactions).execute(s->{
            management.changeBaseLocation(101,new WorkerBaseLocationChange(6L),actor);
            assertEquals(6L,jdbc.queryForObject("SELECT base_location_id FROM worker_profile WHERE id=101",Long.class));
            throw new IllegalStateException("test rollback");
        }));
        assertEquals(before,jdbc.queryForMap("SELECT * FROM worker_profile WHERE id=101"));
    }
    @ParameterizedTest @ValueSource(booleans={true,false})
    void capacityAndBaseLocationSerializeOnTheSameProfile(boolean baseFirst) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var locked=new CountDownLatch(1);var release=new CountDownLatch(1);var waiting=new CountDownLatch(1);
        try {
            var first=pool.submit(()->new TransactionTemplate(transactions).execute(s->{
                if(baseFirst)management.changeBaseLocation(101,new WorkerBaseLocationChange(6L),actor);
                else management.update(new WorkerChange(101,false,2),actor);
                locked.countDown();
                try{if(!release.await(5,TimeUnit.SECONDS))throw new IllegalStateException("test timeout");}
                catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}
                return true;
            }));
            assertTrue(locked.await(5,TimeUnit.SECONDS));
            var second=pool.submit(()->{waiting.countDown();
                if(baseFirst)management.update(new WorkerChange(101,false,2),actor);
                else management.changeBaseLocation(101,new WorkerBaseLocationChange(6L),actor);
                return true;
            });
            assertTrue(waiting.await(5,TimeUnit.SECONDS));assertThrows(TimeoutException.class,()->second.get(150,TimeUnit.MILLISECONDS));
            release.countDown();assertTrue(first.get(5,TimeUnit.SECONDS));assertTrue(second.get(5,TimeUnit.SECONDS));
            var result=jdbc.queryForMap("SELECT * FROM worker_profile WHERE id=101");
            assertEquals(6L,((Number)result.get("base_location_id")).longValue());
            assertEquals(2,((Number)result.get("active_count")).intValue());assertEquals(2,((Number)result.get("capacity")).intValue());
            assertEquals(false,result.get("on_duty"));assertEquals(20L,((Number)result.get("user_id")).longValue());
        } finally {release.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
}
