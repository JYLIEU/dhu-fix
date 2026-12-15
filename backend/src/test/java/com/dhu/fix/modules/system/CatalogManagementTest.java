package com.dhu.fix.modules.system;

import com.dhu.fix.DhuFixApplication;
import com.dhu.fix.security.JwtTokenService;
import org.junit.jupiter.api.*;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes=DhuFixApplication.class,properties={
    "spring.datasource.url=jdbc:h2:mem:m1_catalog;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
    "spring.sql.init.mode=always","spring.sql.init.schema-locations=classpath:schema-m1-auth-h2.sql,classpath:schema-catalog-h2.sql",
    "dhu-fix.security.jwt.secret=m1-catalog-test-only-key-longer-than-32-characters",
    "dhu-fix.dev-actor.enabled=false","dhu-fix.files.enabled=false","dhu-fix.m4.scheduling.enabled=false"})
@AutoConfigureMockMvc
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners({ServletTestExecutionListener.class,DependencyInjectionTestExecutionListener.class,DirtiesContextTestExecutionListener.class})
class CatalogManagementTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService tokens;
    @Autowired com.dhu.fix.modules.system.service.WorkerManagementService management;
    @Autowired com.dhu.fix.modules.system.service.DictionaryCatalogService dictionaries;
    @Autowired com.dhu.fix.modules.system.contracts.WorkerDirectoryService capacity;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
    @Autowired com.dhu.fix.modules.system.service.DictionaryWriteService writes;
    private String admin;
    private String reporter;
    @Autowired org.apache.ibatis.session.SqlSessionFactory sessions;
    @BeforeEach void seed() throws Exception {
        try(var c=jdbc.getDataSource().getConnection()) {assertTrue(c.getMetaData().getURL().startsWith("jdbc:h2:mem:m1_catalog"));}
        jdbc.update("CREATE TABLE IF NOT EXISTS sys_user_campus(user_id BIGINT,campus_id BIGINT,created_by BIGINT,created_at TIMESTAMP,PRIMARY KEY(user_id,campus_id))");
        jdbc.update("DELETE FROM sys_user_campus");
        for(String table:new String[]{"worker_skill","worker_area","worker_profile","campus_location","fault_category","sys_user_role","sys_role","sys_user"}) jdbc.update("DELETE FROM "+table);
        jdbc.update("INSERT INTO sys_user(id,username,password_hash,display_name,status,auth_version,created_at,updated_at) VALUES(1,'catalog-admin','not-a-login-password','管理员','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(20,'tech-20','not-a-login-password','维修人员甲','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(30,'reader','not-a-login-password','读者','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(40,'disabled-tech','not-a-login-password','停用人员','DISABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO sys_role(id,role_code,role_name) VALUES(1,'SYS_ADMIN','管理员'),(2,'WORKER','维修人员'),(3,'REPORTER','报修用户')");
        jdbc.update("INSERT INTO sys_user_role VALUES(1,1),(20,2),(30,3),(40,2)");
        jdbc.update("INSERT INTO campus_location(id,parent_id,level,name,status) VALUES(1,NULL,1,'校区','ENABLED'),(2,1,2,'楼栋','ENABLED'),(3,2,3,'教室','ENABLED'),(4,2,3,'走廊','DISABLED')");
        jdbc.update("INSERT INTO fault_category(id,name,status) VALUES(7,'A水电','ENABLED'),(8,'B门窗','DISABLED'),(9,'C网络','ENABLED')");
        jdbc.update("INSERT INTO worker_profile(id,user_id,base_location_id,on_duty,capacity,active_count) VALUES(101,20,2,TRUE,3,2),(102,40,2,FALSE,0,0)");
        jdbc.update("INSERT INTO worker_skill VALUES(101,7,50)");
        jdbc.update("INSERT INTO worker_area VALUES(101,1)");
        // Direct JDBC fixtures bypass MyBatis cache invalidation.
        sessions.getConfiguration().getCache(com.dhu.fix.modules.system.mapper.CatalogMapper.class.getName()).clear();
        admin="Bearer "+tokens.issue(1,0);reporter="Bearer "+tokens.issue(30,0);
    }
    @Test void accountLifecycle() throws Exception {
        jdbc.update("INSERT INTO sys_role VALUES(4,'LOGISTICS_ADMIN','logistics')");
        jdbc.update("INSERT INTO campus_location(id,level,name,status) VALUES(8,1,'B','ENABLED'),(9,1,'C','ENABLED')");
        String api="/api/admin/users";
        String body="""
            {"account":{"username":"scopeuser","password":"example-pass","displayName":"Manager"},
             "role":"LOGISTICS_ADMIN","campusIds":[1,8]}
            """;
        String change="""
            {"logistics":true,"campusIds":[8]}
            """;
        for(String token:java.util.List.of(reporter,"Bearer "+tokens.issue(20,0))) {
            mvc.perform(post(api).header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
            mvc.perform(put(api+"/30/logistics").header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content(change)).andExpect(status().isForbidden());
        }
        mvc.perform(post(api).header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("[1,8]","[1,2]"))).andExpect(status().isBadRequest());
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM sys_user WHERE username='scopeuser'",Integer.class));
        var json=new com.fasterxml.jackson.databind.ObjectMapper();
        long id=json.readTree(mvc.perform(post(api).header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data").asLong();
        String access="Bearer "+json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.readTree(body).path("account").toString())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).path("data").path("accessToken").asText();
        mvc.perform(get("/api/auth/me").header("Authorization",access)).andExpect(jsonPath("$.data.roles[0]").value("LOGISTICS_ADMIN"))
                .andExpect(jsonPath("$.data.roles.length()").value(1));
        mvc.perform(get(api).header("Authorization",admin)).andExpect(jsonPath("$.data[4].campusIds.length()").value(2));
        mvc.perform(post(api).header("Authorization",access).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(put(api+"/"+id+"/logistics").header("Authorization",access).contentType(MediaType.APPLICATION_JSON).content(change)).andExpect(status().isForbidden());
        String locations="/api/dictionaries/locations/";
        for(int campus:new int[]{1,8}) mvc.perform(get(locations+campus).header("Authorization",access)).andExpect(status().isOk());
        mvc.perform(get(locations+9).header("Authorization",access)).andExpect(status().isNotFound());
        for(long target:new long[]{id,30}) mvc.perform(put(api+"/"+target+"/logistics").header("Authorization",admin)
                .contentType(MediaType.APPLICATION_JSON).content(change)).andExpect(status().isOk());
        mvc.perform(get(locations+1).header("Authorization",access)).andExpect(status().isNotFound());
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_campus WHERE campus_id=8",Integer.class));
        mvc.perform(put(api+"/30/logistics").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content(change.replace("true","false").replace("[8]","[]"))).andExpect(status().isOk());
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_campus WHERE user_id=30",Integer.class));
        mvc.perform(get("/api/auth/me").header("Authorization",reporter)).andExpect(status().isUnauthorized());
        mvc.perform(put(api+"/"+id+"/disable").header("Authorization",admin)).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").header("Authorization",access)).andExpect(status().isUnauthorized());
    }

    @Test void logisticsLocationsRespectScopeBeforePagination() throws Exception {

        jdbc.update("DELETE FROM sys_user_campus");
        jdbc.update("INSERT INTO sys_role(id,role_code,role_name) VALUES(4,'LOGISTICS_ADMIN','logistics')");
        jdbc.update("UPDATE sys_user_role SET role_id=4 WHERE user_id=30");
        jdbc.update("INSERT INTO campus_location(id,level,name,status) VALUES(9,1,'Other','ENABLED')");
        String url = "/api/dictionaries/locations";
        mvc.perform(get(url).header("Authorization",admin)).andExpect(jsonPath("$.data.total").value(4));
        mvc.perform(get(url).header("Authorization",reporter)).andExpect(jsonPath("$.data.total").value(0));
        jdbc.update("INSERT INTO sys_user_campus(user_id,campus_id) VALUES(30,1)");
        mvc.perform(get(url).param("size","1").header("Authorization",reporter))
            .andExpect(jsonPath("$.data.total").value(3)).andExpect(jsonPath("$.data.records[0].id").value(1));
        mvc.perform(get(url+"/3").header("Authorization",reporter)).andExpect(status().isOk());
        mvc.perform(get(url+"/9").header("Authorization",reporter)).andExpect(status().isNotFound());
        jdbc.update("DELETE FROM sys_user_campus");
        mvc.perform(get("/api/dictionaries").param("types","locations").header("Authorization",reporter))
            .andExpect(jsonPath("$.data.locations.total").value(0));
    }
    @Test void activeCategoriesArePagedSortedAndUnwrappedAsPageResult() throws Exception {
        mvc.perform(get("/api/dictionaries/fault-types").header("Authorization",reporter).param("size","1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(2))
            .andExpect(jsonPath("$.data.records[0].id").value(7)).andExpect(jsonPath("$.data.records[0].level").isEmpty());
        mvc.perform(get("/api/dictionaries/fault-types").header("Authorization",reporter).param("size","1").param("page","2"))
            .andExpect(jsonPath("$.data.records[0].id").value(9));
    }
    @Test void locationParentsAndItemStatusAreRespected() throws Exception {
        mvc.perform(get("/api/dictionaries/locations").header("Authorization",reporter).param("parentId","2"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1)).andExpect(jsonPath("$.data.records[0].id").value(3));
        mvc.perform(get("/api/dictionaries/locations/4").header("Authorization",reporter)).andExpect(status().isNotFound());
        jdbc.update("UPDATE campus_location SET status='DISABLED' WHERE id=1");
        mvc.perform(get("/api/dictionaries/locations").header("Authorization",reporter)).andExpect(jsonPath("$.data.total").value(0));
    }
    @Test void validItemAndMissingItemHaveDistinctOutcomes() throws Exception {
        mvc.perform(get("/api/dictionaries/locations/3").header("Authorization",reporter)).andExpect(status().isOk()).andExpect(jsonPath("$.data.level").value(3));
        mvc.perform(get("/api/dictionaries/fault-types/999").header("Authorization",reporter)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(404));
    }
    @Test void batchTypesWorkAndInvalidTypesFailUniformly() throws Exception {
        mvc.perform(get("/api/dictionaries").header("Authorization",reporter).param("types","locations,fault-types"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.locations.total").value(3)).andExpect(jsonPath("$.data['fault-types'].total").value(2));
        mvc.perform(get("/api/dictionaries").header("Authorization",reporter).param("types","locations,users"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
    }
    @Test void badPageSizeTypeParentAndStatusAreRejected() throws Exception {
        for(String url:new String[]{"/api/dictionaries/unknown","/api/dictionaries/locations?page=0","/api/dictionaries/locations?size=101","/api/dictionaries/locations?page=2147483647&size=100","/api/dictionaries/fault-types?parentId=1","/api/admin/dictionaries/locations?status=INVALID"})
            mvc.perform(get(url).header("Authorization",admin)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
        var error=assertThrows(com.dhu.fix.common.exception.BusinessException.class,
                ()->dictionaries.list(null,null,null,null,1,20));
        assertEquals(400,error.getCode());
    }
    @Test void adminListsDisabledItemsAndCanToggleStatus() throws Exception {
        mvc.perform(get("/api/admin/dictionaries/fault-types").header("Authorization",admin).param("status","DISABLED"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.records[0].id").value(8));
        mvc.perform(put("/api/admin/dictionaries/fault-types/8/status").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ENABLED\"}"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/dictionaries/fault-types/8").header("Authorization",reporter)).andExpect(status().isOk());
    }
    @Test void statusWriteRejectsInvalidAndMissingItems() throws Exception {
        for(String value:new String[]{"{}","{\"status\":\"INVALID\"}"})
            mvc.perform(put("/api/admin/dictionaries/locations/1/status").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON).content(value)).andExpect(status().isBadRequest());
        mvc.perform(put("/api/admin/dictionaries/locations/999/status").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DISABLED\"}")).andExpect(status().isNotFound());
    }
    @Test void protectedRoutesReturn401AndManagementRequiresSysAdmin() throws Exception {
        mvc.perform(get("/api/dictionaries/locations")).andExpect(status().isUnauthorized());
        for(String url:new String[]{"/api/admin/workers","/api/admin/dictionaries/locations"})
            mvc.perform(get(url).header("Authorization",reporter)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        mvc.perform(put("/api/admin/workers").header("Authorization",reporter).contentType(MediaType.APPLICATION_JSON).content("{\"workerId\":101,\"onDuty\":false,\"capacity\":3}")).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/dictionaries/locations/1/status").header("Authorization",reporter).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DISABLED\"}")).andExpect(status().isForbidden());
    }
    @Test void workersReturnSafeDatabaseFieldsWithDifferentWorkerAndUserIds() throws Exception {
        mvc.perform(get("/api/admin/workers").header("Authorization",admin).param("workerId","101"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1)).andExpect(jsonPath("$.data.records[0].workerId").value(101))
            .andExpect(jsonPath("$.data.records[0].userId").value(20)).andExpect(jsonPath("$.data.records[0].workerRole").value(true))
            .andExpect(jsonPath("$.data.records[0].activeCount").value(2)).andExpect(jsonPath("$.data.records[0].campusId").value(1))
            .andExpect(jsonPath("$.data.records[0].passwordHash").doesNotExist()).andExpect(jsonPath("$.data.records[0].authVersion").doesNotExist());
    }
    @Test void workersFilterByStatusNameDutyLocationAndPage() throws Exception {
        mvc.perform(get("/api/admin/workers").header("Authorization",admin).param("status","DISABLED").param("onDuty","false"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.records[0].workerId").value(102));
        mvc.perform(get("/api/admin/workers").header("Authorization",admin).param("keyword","tech-20").param("baseLocationId","2"))
            .andExpect(jsonPath("$.data.total").value(1));
        mvc.perform(get("/api/admin/workers").header("Authorization",admin).param("size","1").param("page","2"))
            .andExpect(jsonPath("$.data.records[0].workerId").value(102));
    }
    @Test void workerKeywordCannotInjectSqlAndUnknownIdReturnsEmptyPage() throws Exception {
        mvc.perform(get("/api/admin/workers").header("Authorization",admin).param("keyword","' OR 1=1 --"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(get("/api/admin/workers").header("Authorization",admin).param("workerId","20"))
            .andExpect(jsonPath("$.data.total").value(0));
    }
    @Test void capacityAndDutyUpdateCannotWriteActiveCountOrAccountStatus() throws Exception {
        mvc.perform(put("/api/admin/workers").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"workerId\":101,\"capacity\":2,\"onDuty\":false,\"activeCount\":0,\"status\":\"DISABLED\"}"))
            .andExpect(status().isOk());
        assertEquals(2,jdbc.queryForObject("SELECT active_count FROM worker_profile WHERE id=101",Integer.class));
        assertEquals("ENABLED",jdbc.queryForObject("SELECT status FROM sys_user WHERE id=20",String.class));
        assertFalse(jdbc.queryForObject("SELECT on_duty FROM worker_profile WHERE id=101",Boolean.class));
    }
    @Test void capacityBelowLoadIs409AndNoWriteOccurs() throws Exception {
        mvc.perform(put("/api/admin/workers").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON).content("{\"workerId\":101,\"capacity\":1,\"onDuty\":false}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(409));
        assertEquals(3,jdbc.queryForObject("SELECT capacity FROM worker_profile WHERE id=101",Integer.class));
        assertTrue(jdbc.queryForObject("SELECT on_duty FROM worker_profile WHERE id=101",Boolean.class));
    }
    @Test void workerWriteValidatesAndMissingProfileIs404() throws Exception {
        for(String value:new String[]{"{}","{\"workerId\":101,\"capacity\":-1,\"onDuty\":false}"})
            mvc.perform(put("/api/admin/workers").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON).content(value)).andExpect(status().isBadRequest());
        mvc.perform(put("/api/admin/workers").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON).content("{\"workerId\":999,\"capacity\":0,\"onDuty\":false}"))
            .andExpect(status().isNotFound());
    }
    @Test void managementCapacityReductionAndReservationShareTheProfileLock() throws Exception {
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        var start=new java.util.concurrent.CountDownLatch(1);
        try {
            var reserve=pool.submit(()->{
                start.await();
                return new org.springframework.transaction.support.TransactionTemplate(transactions)
                        .execute(s->capacity.lockAndReserve(101,7,3));
            });
            var reduce=pool.submit(()->{
                start.await();
                try {
                    management.update(new com.dhu.fix.modules.system.dto.CatalogModels.WorkerChange(101,false,2),
                            new com.dhu.fix.common.contract.Actor(1L,java.util.Set.of("SYS_ADMIN"),false));
                    return true;
                } catch(com.dhu.fix.common.exception.BusinessException conflict) {
                    assertEquals(409,conflict.getCode()); return false;
                }
            });
            start.countDown();
            boolean reserved=Boolean.TRUE.equals(reserve.get(10,java.util.concurrent.TimeUnit.SECONDS));
            boolean reduced=reduce.get(10,java.util.concurrent.TimeUnit.SECONDS);
            assertFalse(reserved && reduced);
            assertTrue(jdbc.queryForObject("SELECT active_count<=capacity FROM worker_profile WHERE id=101",Boolean.class));
            assertEquals(reserved?3:2,jdbc.queryForObject("SELECT active_count FROM worker_profile WHERE id=101",Integer.class));
        } finally { pool.shutdownNow(); }
    }
    private org.springframework.test.web.servlet.ResultActions create(String type,String body,String actor) throws Exception {
        return mvc.perform(post("/api/admin/dictionaries/"+type).header("Authorization",actor).contentType(MediaType.APPLICATION_JSON).content(body));
    }
    private org.springframework.test.web.servlet.ResultActions rename(String type,long id,String body,String actor) throws Exception {
        return mvc.perform(put("/api/admin/dictionaries/"+type+"/"+id+"/name").header("Authorization",actor).contentType(MediaType.APPLICATION_JSON).content(body));
    }
    @Test void createCategoryTrimsAndDefaultsToEnabledWithoutAcceptingClientStatus() throws Exception {
        create("fault-types","{\"name\":\"  新类别  \",\"status\":\"DISABLED\"}",admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("新类别"))
                .andExpect(jsonPath("$.data.status").value("ENABLED"));
        create("fault-types","{\"name\":\"新类别\"}",admin).andExpect(status().isConflict());
    }
    @Test void disabledCategoryNamesRemainReservedForCreationAndRename() throws Exception {
        create("fault-types","{\"name\":\"B门窗\"}",admin).andExpect(status().isConflict());
        rename("fault-types",7,"{\"name\":\" B门窗 \"}",admin).andExpect(status().isConflict());
        assertEquals("A水电",jdbc.queryForObject("SELECT name FROM fault_category WHERE id=7",String.class));
    }
    @Test void createsAllThreeLocationLevelsAndDifferentParentsMayReuseNames() throws Exception {
        create("locations","{\"name\":\"新校区\",\"level\":1}",admin).andExpect(status().isOk());
        create("locations","{\"name\":\"同名楼栋\",\"level\":2,\"parentId\":1}",admin).andExpect(status().isOk());
        create("locations","{\"name\":\"同名楼栋\",\"level\":3,\"parentId\":2}",admin).andExpect(status().isOk());
        create("locations","{\"name\":\"同名楼栋\",\"level\":2,\"parentId\":1}",admin).andExpect(status().isConflict());
        create("locations","{\"name\":\"校区\",\"level\":1}",admin).andExpect(status().isConflict());
        create("locations","{\"name\":\"走廊\",\"level\":3,\"parentId\":2}",admin).andExpect(status().isConflict());
    }
    @Test void creationRejectsMissingParentsWrongLevelsAndFourthLevel() throws Exception {
        create("locations","{\"name\":\"x\",\"level\":2,\"parentId\":999}",admin).andExpect(status().isNotFound());
        for(String value:new String[]{"{\"name\":\"x\"}","{\"name\":\"x\",\"level\":1,\"parentId\":1}",
                "{\"name\":\"x\",\"level\":3,\"parentId\":1}","{\"name\":\"x\",\"level\":4,\"parentId\":3}",
                "{\"name\":\"x\",\"level\":3,\"parentId\":3}","{\"name\":\"x\",\"level\":2}"})
            create("locations",value,admin).andExpect(status().isBadRequest());
        create("fault-types","{\"name\":\"x\",\"level\":1}",admin).andExpect(status().isBadRequest());
        assertEquals(4,jdbc.queryForObject("SELECT COUNT(*) FROM campus_location",Integer.class));
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"1,2,1", "2,3,2", "1,3,2"})
    void creationRejectsDisabledParentOrAncestor(long disabledId,int level,long parentId) throws Exception {
        int before=jdbc.queryForObject("SELECT COUNT(*) FROM campus_location",Integer.class);
        jdbc.update("UPDATE campus_location SET status='DISABLED' WHERE id=?",disabledId);
        create("locations","{\"name\":\"停用上级不能创建\",\"level\":"+level+",\"parentId\":"+parentId+"}",admin)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
        assertEquals(before,jdbc.queryForObject("SELECT COUNT(*) FROM campus_location",Integer.class));
    }
    @Test void renamePreservesIdentityHierarchyAndDisabledStatus() throws Exception {
        jdbc.update("UPDATE campus_location SET status='DISABLED' WHERE id=3");
        rename("locations",3,"{\"name\":\" 新教室 \",\"id\":99,\"parentId\":99,\"level\":1,\"status\":\"ENABLED\"}",admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(3)).andExpect(jsonPath("$.data.parentId").value(2))
                .andExpect(jsonPath("$.data.level").value(3)).andExpect(jsonPath("$.data.status").value("DISABLED"))
                .andExpect(jsonPath("$.data.name").value("新教室"));
        rename("fault-types",7,"{\"name\":\" 新水电 \"}",admin).andExpect(status().isOk());
        rename("fault-types",7,"{\"name\":\"新水电\"}",admin).andExpect(status().isOk());
    }
    @Test void invalidNamesAndNonAdminWritesReturnUnifiedErrors() throws Exception {
        for(String value:new String[]{"{}","{\"name\":null}","{\"name\":\"   \"}","{\"name\":\""+"长".repeat(65)+"\"}"}) {
            create("fault-types",value,admin).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
            rename("fault-types",7,value,admin).andExpect(status().isBadRequest());
        }
        create("fault-types","{\"name\":\""+"长".repeat(64)+"\"}",admin).andExpect(status().isOk());
        create("fault-types","{\"name\":\"普通用户创建\"}",reporter).andExpect(status().isForbidden());
        rename("fault-types",7,"{\"name\":\"普通用户改名\"}",reporter).andExpect(status().isForbidden());
        rename("fault-types",999,"{\"name\":\"缺失项\"}",admin).andExpect(status().isNotFound());
    }
    @Test void dictionaryWriteRejectsJoiningAnExistingTransactionBeforeAnyCommit() {
        var tx=new org.springframework.transaction.support.TransactionTemplate(transactions);
        var e=assertThrows(com.dhu.fix.common.exception.BusinessException.class,()->tx.execute(s->writes.create("fault-types",
                new com.dhu.fix.modules.system.dto.CatalogModels.DictionaryCreate("外层事务",null,null),new com.dhu.fix.common.contract.Actor(1L,java.util.Set.of("SYS_ADMIN"),false))));
        assertEquals(409,e.getCode());assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM fault_category WHERE name='外层事务'",Integer.class));
    }
    @Test void deadlockRetriesAreBoundedAndEachAttemptHasItsOwnRollback() {
        var began=new java.util.concurrent.atomic.AtomicInteger();var rolledBack=new java.util.concurrent.atomic.AtomicInteger();
        var manager=new org.springframework.jdbc.support.JdbcTransactionManager(jdbc.getDataSource()) {
            @Override protected void doBegin(Object tx,org.springframework.transaction.TransactionDefinition definition) {began.incrementAndGet();super.doBegin(tx,definition);}
            @Override protected void doRollback(org.springframework.transaction.support.DefaultTransactionStatus s) {rolledBack.incrementAndGet();super.doRollback(s);}
        };
        var mapper=(com.dhu.fix.modules.system.mapper.CatalogMapper)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{com.dhu.fix.modules.system.mapper.CatalogMapper.class},(p,m,a)->{
            throw new org.springframework.dao.CannotAcquireLockException("test-only simulated deadlock",new java.sql.SQLException("test-only","40001",1213));
        });
        var service=new com.dhu.fix.modules.system.service.DictionaryWriteService(mapper,java.time.Clock.systemUTC(),manager);
        var failure=assertThrows(com.dhu.fix.common.exception.BusinessException.class,()->service.create("fault-types",
                new com.dhu.fix.modules.system.dto.CatalogModels.DictionaryCreate("deadlock",null,null),new com.dhu.fix.common.contract.Actor(1L,java.util.Set.of("SYS_ADMIN"),false)));
        assertEquals(409,failure.getCode());assertEquals(5,began.get());assertEquals(5,rolledBack.get());
    }
    @Test void createdAndRenamedValuesAreVisibleToFreshPageQueries() throws Exception {
        create("fault-types","{\"name\":\"刷新前类别\"}",admin).andExpect(status().isOk());
        long id=jdbc.queryForObject("SELECT id FROM fault_category WHERE name='刷新前类别'",Long.class);
        mvc.perform(get("/api/admin/dictionaries/fault-types").header("Authorization",admin).param("keyword","刷新前类别"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.records[0].id").value(id));
        rename("fault-types",id,"{\"name\":\"刷新后类别\"}",admin).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dictionaries/fault-types").header("Authorization",admin).param("keyword","刷新后类别"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.records[0].id").value(id))
                .andExpect(jsonPath("$.data.records[0].name").value("刷新后类别"));
    }
}
