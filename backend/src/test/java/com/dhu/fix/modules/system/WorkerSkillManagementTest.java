package com.dhu.fix.modules.system;

import com.dhu.fix.DhuFixApplication;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.dto.CatalogModels.WorkerChange;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.Set;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes=DhuFixApplication.class,properties={
    "spring.datasource.url=jdbc:h2:mem:m1_skills;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
    "spring.sql.init.mode=always","spring.sql.init.schema-locations=classpath:schema-m1-auth-h2.sql,classpath:schema-catalog-h2.sql",
    "dhu-fix.security.jwt.secret=m1-skills-test-only-secret-longer-than-32-characters",
    "dhu-fix.dev-actor.enabled=false","dhu-fix.files.enabled=false","dhu-fix.m4.scheduling.enabled=false"})
@AutoConfigureMockMvc
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners({ServletTestExecutionListener.class,DependencyInjectionTestExecutionListener.class,DirtiesContextTestExecutionListener.class})
class WorkerSkillManagementTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService tokens;
    @Autowired WorkerManagementService management;
    @Autowired PlatformTransactionManager transactions;
    private String admin,reporter;
    private final Actor actor=new Actor(1L,Set.of("SYS_ADMIN"),false);
    @BeforeEach void seed() throws Exception {
        try(var c=jdbc.getDataSource().getConnection()){assertTrue(c.getMetaData().getURL().startsWith("jdbc:h2:mem:m1_skills"));}
        for(String table:new String[]{"worker_skill","worker_area","worker_profile","campus_location","fault_category","sys_user_role","sys_role","sys_user"}) jdbc.update("DELETE FROM "+table);
        jdbc.update("INSERT INTO sys_user(id,username,password_hash,display_name,status,auth_version,created_at,updated_at) VALUES(1,'skill-admin','test-only','管理员','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(20,'skill-worker','test-only','维修人员','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),(30,'skill-reporter','test-only','报修人','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO sys_role(id,role_code,role_name) VALUES(1,'SYS_ADMIN','管理员'),(2,'WORKER','维修'),(3,'REPORTER','报修')");
        jdbc.update("INSERT INTO sys_user_role(user_id,role_id) VALUES(1,1),(20,2),(30,3)");
        jdbc.update("INSERT INTO campus_location(id,parent_id,level,name,status) VALUES(1,NULL,1,'校区','ENABLED'),(2,1,2,'楼栋','ENABLED'),(3,2,3,'房间','ENABLED')");
        jdbc.update("INSERT INTO fault_category(id,name,status) VALUES(7,'电气','ENABLED'),(8,'水暖','ENABLED'),(9,'停用类别','DISABLED')");
        jdbc.update("INSERT INTO worker_profile(id,user_id,base_location_id,on_duty,capacity,active_count) VALUES(101,20,2,TRUE,3,2)");
        jdbc.update("INSERT INTO worker_skill VALUES(101,7,50)");jdbc.update("INSERT INTO worker_area VALUES(101,1)");
        admin="Bearer "+tokens.issue(1,0);reporter="Bearer "+tokens.issue(30,0);
    }
    private MockHttpServletRequestBuilder call(String operation,long workerId,long categoryId,String proficiency) {
        String path="/api/admin/workers/"+workerId+"/skills";
        return switch(operation) {
            case "GET" -> get(path);
            case "POST" -> post(path).contentType(MediaType.APPLICATION_JSON).content("{\"categoryId\":"+categoryId+",\"proficiency\":"+proficiency+"}");
            case "PUT" -> put(path+"/"+categoryId).contentType(MediaType.APPLICATION_JSON).content("{\"proficiency\":"+proficiency+"}");
            case "DELETE" -> delete(path+"/"+categoryId);
            default -> throw new IllegalArgumentException(operation);
        };
    }
    @ParameterizedTest @ValueSource(strings={"GET","POST","PUT","DELETE"})
    void allOperationsRequireSysAdmin(String op) throws Exception {
        mvc.perform(call(op,101,7,"25")).andExpect(status().isUnauthorized());
        mvc.perform(call(op,101,7,"25").header("Authorization",reporter)).andExpect(status().isForbidden());
    }
    @ParameterizedTest @ValueSource(strings={"GET","POST","PUT","DELETE"})
    void workerMustExistAndUserIdDoesNotSubstituteForWorkerId(String op) throws Exception {
        mvc.perform(call(op,999,7,"25").header("Authorization",admin)).andExpect(status().isNotFound());
        mvc.perform(call(op,20,7,"25").header("Authorization",admin)).andExpect(status().isNotFound());
    }
    @Test void listIncludesNamesProficiencyAndDisabledState() throws Exception {
        jdbc.update("INSERT INTO worker_skill VALUES(101,9,10)");
        mvc.perform(call("GET",101,0,"0").header("Authorization",admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2)).andExpect(jsonPath("$.data[0].categoryName").value("电气"))
                .andExpect(jsonPath("$.data[0].proficiency").value(50)).andExpect(jsonPath("$.data[1].categoryStatus").value("DISABLED"));
    }
    @ParameterizedTest @ValueSource(longs={9,999})
    void cannotAddDisabledOrMissingCategory(long category) throws Exception {
        mvc.perform(call("POST",101,category,"25").header("Authorization",admin)).andExpect(status().isBadRequest());
    }
    @ParameterizedTest @ValueSource(strings={"PUT","DELETE"})
    void existingDisabledCategoryCannotBeWritten(String op) throws Exception {
        jdbc.update("INSERT INTO worker_skill VALUES(101,9,10)");
        mvc.perform(call(op,101,9,"25").header("Authorization",admin)).andExpect(status().isBadRequest());
        assertEquals(10,jdbc.queryForObject("SELECT proficiency FROM worker_skill WHERE worker_id=101 AND category_id=9",Integer.class));
    }
    @ParameterizedTest @ValueSource(ints={0,100})
    void proficiencyBoundariesWorkForAddAndUpdate(int value) throws Exception {
        mvc.perform(call("POST",101,8,""+value).header("Authorization",admin)).andExpect(status().isOk());
        mvc.perform(call("PUT",101,7,""+value).header("Authorization",admin)).andExpect(status().isOk());
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM worker_skill WHERE proficiency=?",Integer.class,value));
    }
    @ParameterizedTest @ValueSource(strings={"null","-1","101","1.5","\"25\"","2147483648"})
    void invalidProficiencyCannotBeCoercedOrPersisted(String value) throws Exception {
        for(String op:new String[]{"POST","PUT"})mvc.perform(call(op,101,op.equals("POST")?8:7,value).header("Authorization",admin))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
        assertEquals(50,jdbc.queryForObject("SELECT proficiency FROM worker_skill WHERE worker_id=101 AND category_id=7",Integer.class));
    }
    @Test void duplicateIs409AndExistingProficiencyIsPreserved() throws Exception {
        mvc.perform(call("POST",101,7,"10").header("Authorization",admin)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(409));
        assertEquals(50,jdbc.queryForObject("SELECT proficiency FROM worker_skill WHERE worker_id=101 AND category_id=7",Integer.class));
    }
    @Test void changeDeleteAndMissingOperationsHaveExpectedSemantics() throws Exception {
        for(int i=0;i<2;i++)mvc.perform(call("PUT",101,7,"75").header("Authorization",admin)).andExpect(status().isOk());
        mvc.perform(call("GET",101,0,"0").header("Authorization",admin)).andExpect(jsonPath("$.data[0].proficiency").value(75));
        mvc.perform(call("DELETE",101,7,"0").header("Authorization",admin)).andExpect(status().isOk());
        mvc.perform(call("DELETE",101,7,"0").header("Authorization",admin)).andExpect(status().isNotFound());
        mvc.perform(call("PUT",101,8,"25").header("Authorization",admin)).andExpect(status().isNotFound());
        mvc.perform(call("DELETE",101,999,"0").header("Authorization",admin)).andExpect(status().isNotFound());
        mvc.perform(call("GET",101,0,"0").header("Authorization",admin)).andExpect(jsonPath("$.data.length()").value(0));
    }
    @Test void missingFieldsAndInvalidIdsAre400() throws Exception {
        mvc.perform(post("/api/admin/workers/101/skills").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(call("POST",101,0,"20").header("Authorization",admin)).andExpect(status().isBadRequest());
        mvc.perform(call("GET",0,0,"0").header("Authorization",admin)).andExpect(status().isBadRequest());
    }
    @Test void forgedFieldsCannotChangeProfileOrRolesOrAreas() throws Exception {
        var profile=jdbc.queryForMap("SELECT * FROM worker_profile WHERE id=101");
        var roles=jdbc.queryForList("SELECT * FROM sys_user_role ORDER BY user_id");
        var areas=jdbc.queryForList("SELECT * FROM worker_area ORDER BY worker_id");
        mvc.perform(post("/api/admin/workers/101/skills").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"categoryId\":8,\"proficiency\":20,\"workerId\":999,\"userId\":30,\"activeCount\":0,\"capacity\":0,\"onDuty\":false,\"roles\":[\"WORKER\"],\"system\":true}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/admin/workers/101/skills/7").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"proficiency\":60,\"categoryId\":9,\"userId\":30}")) .andExpect(status().isOk());
        mvc.perform(call("DELETE",101,8,"0").header("Authorization",admin)).andExpect(status().isOk());
        assertEquals(profile,jdbc.queryForMap("SELECT * FROM worker_profile WHERE id=101"));
        assertEquals(roles,jdbc.queryForList("SELECT * FROM sys_user_role ORDER BY user_id"));assertEquals(areas,jdbc.queryForList("SELECT * FROM worker_area ORDER BY worker_id"));
    }
    @Test void allSkillWritesRollBackWithTheirOuterTransaction() {
        var before=jdbc.queryForList("SELECT * FROM worker_skill ORDER BY category_id");
        assertThrows(IllegalStateException.class,()->new TransactionTemplate(transactions).execute(s->{
            management.addSkill(101,8,20,actor);management.changeSkill(101,7,99,actor);management.deleteSkill(101,7,actor);
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM worker_skill WHERE category_id=8",Integer.class));
            throw new IllegalStateException("test rollback");
        }));
        assertEquals(before,jdbc.queryForList("SELECT * FROM worker_skill ORDER BY category_id"));
    }
    @Test void concurrentDuplicateAddHasExactlyOneSuccess() throws Exception {
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        Callable<Integer> add=()->{start.await();try{management.addSkill(101,8,20,actor);return 200;}catch(BusinessException e){return e.getCode();}};
        try{var first=pool.submit(add);var second=pool.submit(add);start.countDown();
            assertEquals(Set.of(200,409),Set.of(first.get(5,TimeUnit.SECONDS),second.get(5,TimeUnit.SECONDS)));
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM worker_skill WHERE worker_id=101 AND category_id=8",Integer.class));
        }finally{pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    @ParameterizedTest @ValueSource(booleans={true,false})
    void skillAndCapacityWritesShareProfileLock(boolean skillFirst) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var locked=new CountDownLatch(1);var release=new CountDownLatch(1);var waiting=new CountDownLatch(1);
        try{
            var first=pool.submit(()->new TransactionTemplate(transactions).execute(s->{
                if(skillFirst)management.addSkill(101,8,20,actor);else management.update(new WorkerChange(101,false,2),actor);
                locked.countDown();try{if(!release.await(5,TimeUnit.SECONDS))throw new IllegalStateException("test timeout");}
                catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}return true;
            }));
            assertTrue(locked.await(5,TimeUnit.SECONDS));
            var second=pool.submit(()->{waiting.countDown();if(skillFirst)management.update(new WorkerChange(101,false,2),actor);else management.addSkill(101,8,20,actor);return true;});
            assertTrue(waiting.await(5,TimeUnit.SECONDS));assertThrows(TimeoutException.class,()->second.get(150,TimeUnit.MILLISECONDS));
            release.countDown();assertTrue(first.get(5,TimeUnit.SECONDS));assertTrue(second.get(5,TimeUnit.SECONDS));
            assertEquals(2,jdbc.queryForObject("SELECT active_count FROM worker_profile WHERE id=101",Integer.class));
            assertEquals(2,jdbc.queryForObject("SELECT capacity FROM worker_profile WHERE id=101",Integer.class));
            assertFalse(jdbc.queryForObject("SELECT on_duty FROM worker_profile WHERE id=101",Boolean.class));
            assertEquals(20,jdbc.queryForObject("SELECT proficiency FROM worker_skill WHERE worker_id=101 AND category_id=8",Integer.class));
        }finally{release.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
}
