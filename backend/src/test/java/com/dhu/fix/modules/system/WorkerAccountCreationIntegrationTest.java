package com.dhu.fix.modules.system;

import com.dhu.fix.DhuFixApplication;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.modules.system.entity.SysUser;
import com.dhu.fix.modules.system.mapper.SysUserMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;
import org.springframework.test.context.web.ServletTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 维修人员账号创建集成测试。
 * 使用独立 H2 数据库，验证真实 Security/JWT、Controller、Service、BCrypt 和 MyBatis XML。
 * 不连接、不写入项目的真实 MySQL 数据库。
 */
@SpringBootTest(classes = DhuFixApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:m1_worker_account_creation;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:schema-m1-auth-h2.sql,classpath:schema-auth-credentials-h2.sql",
        "dhu-fix.security.jwt.secret=m1-worker-account-test-only-secret-with-at-least-32-characters",
        "dhu-fix.security.jwt.issuer=m1-worker-account-test",
        "dhu-fix.security.jwt.access-ttl-seconds=900",
        "dhu-fix.dev-actor.enabled=false",
        "dhu-fix.files.enabled=false",
        "dhu-fix.m4.scheduling.enabled=false"
})
@ActiveProfiles("m1-auth")
@org.springframework.context.annotation.Import(com.dhu.fix.modules.system.AuthTestTime.class)
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners({
        ServletTestExecutionListener.class,
        DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class
})
class WorkerAccountCreationIntegrationTest {

    private static final String PASSWORD = "test-only-valid-password";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired SysUserMapper users;
    @Autowired PasswordEncoder passwords;
    @Autowired ObjectMapper json;

    @BeforeEach
    void seedIsolatedDatabase(@Autowired com.dhu.fix.modules.stub.MutableTestClock clock) throws Exception {
        clock.advance(java.time.Duration.ofSeconds(61));
        // 写入前强制确认当前数据源是本测试专用 H2，防止误连真实 MySQL。
        try (var connection = jdbc.getDataSource().getConnection()) {
            assertTrue(connection.getMetaData().getURL()
                    .startsWith("jdbc:h2:mem:m1_worker_account_creation"));
        }

        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM sys_user_role");
        jdbc.update("DELETE FROM sys_user");
        jdbc.update("DELETE FROM sys_role");

        jdbc.update(
                "INSERT INTO sys_role(id,role_code,role_name) VALUES(1,?,?),(2,?,?),(3,?,?)",
                RoleCodes.REPORTER, "报修用户",
                RoleCodes.WORKER, "维修人员",
                RoleCodes.SYS_ADMIN, "系统管理员"
        );

        insertUser(101L, "admin-test", 3L);
        insertUser(202L, "reporter-test", 1L);
    }

    private void insertUser(long id, String username, long roleId) {
        jdbc.update(
                "INSERT INTO sys_user(id,username,password_hash,display_name,status,auth_version,created_at,updated_at) "
                        + "VALUES(?,?,?,?,?,0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
                id, username, passwords.encode(PASSWORD), username + " display", "ENABLED"
        );
        jdbc.update("INSERT INTO sys_user_role(user_id,role_id) VALUES(?,?)", id, roleId);
    }

    private String login(String username) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "username", username,
                                "password", PASSWORD
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn()
                .getResponse()
                .getContentAsString();

        return json.readTree(body).path("data").path("accessToken").asText();
    }

    private String accountBody(String username) throws Exception {
        return json.writeValueAsString(Map.of(
                "username", username,
                "password", PASSWORD,
                "displayName", "维修人员-" + username
        ));
    }

    @Test
    void sysAdminCanCreateWorkerAccountAndTheNewAccountCanLogin() throws Exception {
        String adminToken = login("admin-test");

        var result = mvc.perform(post("/api/admin/workers/accounts")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accountBody("new-worker")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").isNumber())
                .andReturn();

        String response = result.getResponse().getContentAsString();
        long userId = json.readTree(response).path("data").asLong();

        SysUser user = users.findById(userId);
        assertNotNull(user);
        assertEquals("new-worker", user.getUsername());
        assertEquals("ENABLED", user.getStatus());
        assertEquals(0L, user.getAuthVersion());
        assertTrue(user.getPasswordHash().startsWith("$2"));
        assertTrue(passwords.matches(PASSWORD, user.getPasswordHash()));
        assertNotEquals(PASSWORD, user.getPasswordHash());
        assertEquals(List.of(RoleCodes.WORKER), users.findRoleCodes(userId));

        // 响应只返回用户 ID，不泄漏明文密码或密码哈希。
        assertFalse(response.contains(PASSWORD));
        assertFalse(response.contains(user.getPasswordHash()));

        // 账号创建与档案创建是两个独立步骤；本接口不自动创建 worker_profile。
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM worker_profile WHERE user_id=?",
                Integer.class, userId
        ));

        String workerToken = login("new-worker");
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(userId))
                .andExpect(jsonPath("$.data.roles", contains(RoleCodes.WORKER)));
    }

    @Test
    void reporterAndWorkerCannotCreateWorkerAccounts() throws Exception {
        insertUser(303L, "worker-test", 2L);

        String reporterToken = login("reporter-test");
        String workerToken = login("worker-test");

        mvc.perform(post("/api/admin/workers/accounts")
                        .header("Authorization", "Bearer " + reporterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accountBody("created-by-reporter")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mvc.perform(post("/api/admin/workers/accounts")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accountBody("created-by-worker")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        assertNull(users.findByUsername("created-by-reporter"));
        assertNull(users.findByUsername("created-by-worker"));
    }

    @Test
    void duplicateUsernameReturns409AndDoesNotCreateAnotherAccount() throws Exception {
        String adminToken = login("admin-test");

        mvc.perform(post("/api/admin/workers/accounts")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accountBody("duplicate-worker")))
                .andExpect(status().isOk());

        mvc.perform(post("/api/admin/workers/accounts")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accountBody("duplicate-worker")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE username=?",
                Integer.class, "duplicate-worker"
        ));
    }

    @Test
    void missingWorkerRoleRollsBackTheInsertedUser() throws Exception {
        String adminToken = login("admin-test");

        // 当前测试库没有 WORKER 账号关联，因此可以安全移除测试角色行。
        jdbc.update("DELETE FROM sys_role WHERE role_code=?", RoleCodes.WORKER);

        mvc.perform(post("/api/admin/workers/accounts")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accountBody("worker-role-missing")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(500));

        // 角色插入失败时，sys_user 插入必须随同一事务回滚。
        assertNull(users.findByUsername("worker-role-missing"));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE username=?",
                Integer.class, "worker-role-missing"
        ));
    }

    @Test
    void publicRegistrationStillCreatesReporterOnlyEvenIfClientSendsRoles() throws Exception {
        String request = """
                {
                  "username": "public-register-test",
                  "password": "test-only-valid-password",
                  "displayName": "公开注册测试",
                  "roles": ["SYS_ADMIN", "WORKER"],
                  "userId": 101,
                  "system": true
                }
                """;

        mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        SysUser registered = users.findByUsername("public-register-test");
        assertNotNull(registered);
        assertEquals(List.of(RoleCodes.REPORTER), users.findRoleCodes(registered.getId()));
        assertTrue(passwords.matches(PASSWORD, registered.getPasswordHash()));
    }
}
