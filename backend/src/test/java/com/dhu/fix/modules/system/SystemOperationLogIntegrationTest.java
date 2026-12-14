package com.dhu.fix.modules.system;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.stub.MutableTestClock;
import com.dhu.fix.modules.system.dto.*;
import com.dhu.fix.modules.system.dto.CatalogModels.*;
import com.dhu.fix.modules.system.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "dhu-fix.auth.login-window-seconds=60", "dhu-fix.auth.login-max-count=5",
        "spring.datasource.url=jdbc:h2:mem:m1_oplogs;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.sql.init.schema-locations=classpath:schema-m1-auth-h2.sql,classpath:schema-worker-create-h2.sql",
        "dhu-fix.files.enabled=false", "dhu-fix.dev-actor.enabled=false"})
@ActiveProfiles("test")
@Import(AuthTestTime.class)
@AutoConfigureMockMvc
class SystemOperationLogIntegrationTest {
    private static final Actor ADMIN = new Actor(1L, Set.of("SYS_ADMIN"), false);
    private static final String PASSWORD = "only-for-audit-test";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MutableTestClock clock;
    @Autowired JdbcTemplate db;
    @Autowired AdminScopeManagementService scopes;
    @Autowired WorkerAccountCreationService accounts;
    @Autowired WorkerProfileCreationService profiles;
    @Autowired WorkerManagementService workers;
    @Autowired DictionaryWriteService dictionaries;
    @Autowired DictionaryCatalogService catalog;
    @Autowired PlatformTransactionManager tx;

    @BeforeEach void seed() {
        clock.advance(Duration.ofSeconds(61));
        db.execute("""
                CREATE TABLE IF NOT EXISTS sys_user_campus(user_id BIGINT,campus_id BIGINT,
                  created_by BIGINT,created_at TIMESTAMP,PRIMARY KEY(user_id,campus_id))
                """);
        for (String table : "operation_log sys_user_campus worker_skill worker_area worker_profile campus_location fault_category sys_user_role sys_role sys_user".split(" ")) {
            db.update("DELETE FROM " + table);
        }
        db.update("""
                INSERT INTO sys_user VALUES
                (1,'root-test','unused','Admin','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),
                (2,'manager-test','unused','Manager','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                """);
        db.update("INSERT INTO sys_role VALUES(1,'SYS_ADMIN','A'),(2,'LOGISTICS_ADMIN','L'),(3,'WORKER','W'),(4,'REPORTER','R')");
        db.update("INSERT INTO sys_user_role VALUES(1,1),(2,2)");
        db.update("INSERT INTO campus_location(id,parent_id,level,name,status) VALUES(1,NULL,1,'Campus','ENABLED'),(2,1,2,'Building','ENABLED')");
    }

    private void once(String action, String outcome, Long actor) {
        var ids = db.queryForList("SELECT actor_user_id FROM operation_log WHERE action=? AND outcome=?", Long.class, action, outcome);
        assertEquals(1, ids.size(), action);
        assertEquals(actor, ids.get(0), action);
    }

    private String credentials(String password) throws Exception {
        return json.writeValueAsString(Map.of("username","audit-user","password",password));
    }

    private String login(String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType("application/json").content(credentials(password)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = json.readTree(body).path("data").path("accessToken").asText();
        assertFalse(token.isBlank());
        return token;
    }

    @Test void authenticationOutcomesAndCredentialChanges() throws Exception {
        String request = json.writeValueAsString(Map.of("username","audit-user","password",PASSWORD,"displayName","Private Name"));
        mvc.perform(post("/api/auth/register").contentType("application/json").content(request)).andExpect(status().isOk());
        long uid = db.queryForObject("SELECT id FROM sys_user WHERE username='audit-user'", Long.class);
        mvc.perform(post("/api/auth/register").contentType("application/json").content(request)).andExpect(status().isConflict());
        mvc.perform(post("/api/auth/login").contentType("application/json").content(credentials("wrong-pass"))).andExpect(status().isUnauthorized());
        String token = login(PASSWORD);
        once("AUTH_REGISTER","SUCCESS",uid);
        once("AUTH_REGISTER","FAILED",null);
        once("AUTH_LOGIN","FAILED",null);
        once("AUTH_LOGIN","SUCCESS",uid);
        mvc.perform(put("/api/users/me/password").header("Authorization","Bearer " + token)
                .contentType("application/json").content(json.writeValueAsString(Map.of("oldPassword",PASSWORD,"newPassword","new-secret-test"))))
                .andExpect(status().isOk());
        String second = login("new-secret-test");
        mvc.perform(post("/api/auth/logout").header("Authorization","Bearer " + second)).andExpect(status().isOk());
        once("AUTH_PASSWORD_CHANGE","SUCCESS",uid);
        once("AUTH_LOGOUT","SUCCESS",uid);
        String rows = db.queryForList("SELECT * FROM operation_log").toString();
        for (String secret : new String[]{PASSWORD, token, second, "wrong-pass", "new-secret-test", "Private Name", "audit-user"}) {
            assertFalse(rows.contains(secret));
        }
        assertEquals(7, db.queryForObject("SELECT COUNT(*) FROM operation_log", Integer.class));
    }

    @Test void wrongPasswordConsumesAccountQuotaEvenAcrossDifferentIps() throws Exception {
        String registration = json.writeValueAsString(Map.of("username","audit-user","password",PASSWORD,"displayName","Test"));
        mvc.perform(post("/api/auth/register").contentType("application/json").content(registration))
                .andExpect(status().isOk());
        for (int i=1; i<=5; i++) {
            String remote = "192.0.2." + i;
            mvc.perform(post("/api/auth/login").with(r -> { r.setRemoteAddr(remote); return r; })
                    .contentType("application/json").content(credentials("wrong-pass")))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").contentType("application/json").content(credentials(PASSWORD)))
                .andExpect(status().isTooManyRequests());
        assertEquals(6, db.queryForObject("""
                SELECT COUNT(*) FROM operation_log WHERE action='AUTH_LOGIN'
                AND outcome='FAILED' AND actor_user_id IS NULL
                """, Integer.class));
        clock.advance(Duration.ofSeconds(60));
        login(PASSWORD);
    }

    @Test void missingReporterRoleRollsBackRegistrationAndKeepsFailureAnonymous() throws Exception {
        db.update("DELETE FROM sys_role WHERE role_code='REPORTER'");
        String request = json.writeValueAsString(Map.of("username","audit-user","password",PASSWORD,"displayName","Test"));
        mvc.perform(post("/api/auth/register").contentType("application/json").content(request))
                .andExpect(status().isInternalServerError());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE username='audit-user'",Integer.class));
        once("AUTH_REGISTER","FAILED",null);
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM operation_log", Integer.class));
    }

    @Test void idempotentGrantAndRevokeAuditRequestsOnly() {
        for (int i=0; i<2; i++) scopes.grant(2,1,ADMIN);
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM sys_user_campus", Integer.class));
        for (int i=0; i<2; i++) scopes.revoke(2,1,ADMIN);
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM sys_user_campus", Integer.class));
        for (String action : new String[]{"ADMIN_CAMPUS_GRANT_REQUEST","ADMIN_CAMPUS_REVOKE_REQUEST"}) {
            assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM operation_log WHERE actor_user_id=1 AND target_id='2' AND action=? AND outcome='SUCCESS'",Integer.class,action));
        }
    }

    @Test void outerRollbackNeverReportsSuccess() {
        new TransactionTemplate(tx).executeWithoutResult(status -> {
            scopes.grant(2,1,ADMIN);
            status.setRollbackOnly();
        });
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM sys_user_campus",Integer.class));
        once("ADMIN_CAMPUS_GRANT_REQUEST","ROLLED_BACK",1L);
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM operation_log WHERE outcome='SUCCESS'",Integer.class));
    }

    @Test void failedAuditInsertDoesNotUndoBusiness() {
        db.execute("ALTER TABLE operation_log ADD CONSTRAINT test_failure CHECK(action <> 'ADMIN_CAMPUS_GRANT_REQUEST')");
        try {
            scopes.grant(2,1,ADMIN);
            assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM sys_user_campus",Integer.class));
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM operation_log",Integer.class));
        } finally { db.execute("ALTER TABLE operation_log DROP CONSTRAINT test_failure"); }
    }

    @Test void oneEventPerWorkerAndDictionaryCommand() {
        long user = accounts.create(new RegisterRequest("worker-audit",PASSWORD,"Worker"),ADMIN);
        long worker = profiles.create(new WorkerProfileCreate(user,5,null),ADMIN);
        workers.update(new WorkerChange(worker,true,6),ADMIN);
        workers.changeBaseLocation(worker,new WorkerBaseLocationChange(2L),ADMIN);
        long category = dictionaries.create("fault-types",new DictionaryCreate("Repair",null,null),ADMIN).id();
        dictionaries.rename("fault-types",category,new DictionaryRename("Repair2"),ADMIN);
        workers.addSkill(worker,category,60,ADMIN);
        workers.changeSkill(worker,category,70,ADMIN);
        workers.deleteSkill(worker,category,ADMIN);
        workers.addArea(worker,1,ADMIN);
        workers.deleteArea(worker,1,ADMIN);
        catalog.setStatus("fault-types",category,"DISABLED",ADMIN);
        for (String action : new String[]{"WORKER_ACCOUNT_CREATE","WORKER_PROFILE_CREATE","WORKER_PROFILE_UPDATE",
                "WORKER_BASE_LOCATION_CHANGE","WORKER_SKILL_ADD","WORKER_SKILL_UPDATE","WORKER_SKILL_DELETE",
                "WORKER_AREA_ADD","WORKER_AREA_DELETE","DICTIONARY_CREATE","DICTIONARY_RENAME","DICTIONARY_STATUS_CHANGE"}) {
            once(action,"SUCCESS",1L);
        }
        assertEquals(12, db.queryForObject("SELECT COUNT(*) FROM operation_log",Integer.class));
        assertFalse(db.queryForList("SELECT * FROM operation_log").toString().contains(PASSWORD));
    }
}
