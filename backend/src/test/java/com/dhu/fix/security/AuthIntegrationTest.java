package com.dhu.fix.security;

import com.dhu.fix.DhuFixApplication;
import com.dhu.fix.common.contract.CurrentActorProvider;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.system.contracts.IdentityService;
import com.dhu.fix.modules.system.entity.SysUser;
import com.dhu.fix.modules.system.mapper.SysUserMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionEvaluationReport;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;
import org.springframework.test.context.web.ServletTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 真实 Boot 自动配置、Controller、BCrypt、MyBatis XML 和 JWT；仅使用独立 H2 测试库。 */
@SpringBootTest(classes = {DhuFixApplication.class, AuthIntegrationTest.Endpoints.class}, properties = {
        "spring.datasource.url=jdbc:h2:mem:m1_auth_batch;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.sql.init.mode=always", "spring.sql.init.schema-locations=classpath:schema-m1-auth-h2.sql,classpath:schema-lifecycle-h2.sql",
        "dhu-fix.security.jwt.secret=m1-auth-integration-test-only-secret-with-at-least-32-characters",
        "dhu-fix.security.jwt.issuer=m1-auth-integration", "dhu-fix.security.jwt.access-ttl-seconds=900",
        "dhu-fix.dev-actor.enabled=false", "dhu-fix.files.enabled=false",
        "dhu-fix.m4.scheduling.enabled=false"
})
@ActiveProfiles("m1-auth")
@org.springframework.context.annotation.Import(com.dhu.fix.modules.system.AuthTestTime.class)
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
// 本类无 Mockito 替身，仅保留实际使用的监听器，避免启动无关的动态代理附加进程。
@TestExecutionListeners({ServletTestExecutionListener.class, DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class})
public class AuthIntegrationTest {
    private static final String PASSWORD = "test-only-valid-password";
    private static final String SECRET = "m1-auth-integration-test-only-secret-with-at-least-32-characters";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired SysUserMapper users;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtTokenService tokens;
    @Autowired ObjectMapper json;
    @Autowired ConfigurableApplicationContext context;
    @Autowired com.dhu.fix.modules.system.service.CredentialService credentials;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;

    /** 仅在独立 H2 Schema 中提供生产 XML 所需的 MySQL 时间函数。 */
    public static java.sql.Timestamp utcTimestamp(int precision) {
        if (precision != 3) throw new IllegalArgumentException("Test schema supports UTC_TIMESTAMP(3) only");
        return java.sql.Timestamp.valueOf(java.time.LocalDateTime.now(java.time.Clock.systemUTC())
                .truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
    }

    @TestConfiguration
    @Import(WorkerOnlyProbe.class)
    static class Endpoints {}

    @RestController
    static class WorkerOnlyProbe {
        private final IdentityService identity;
        WorkerOnlyProbe(IdentityService identity) { this.identity = identity; }
        @GetMapping("/m1-auth-test/worker-only")
        ApiResponse<Void> workerOnly() {
            RoleGuard.requireWorker(identity.requireActor());
            return ApiResponse.success();
        }
    }

    @BeforeEach
    void seedIsolatedDatabase(@Autowired com.dhu.fix.modules.stub.MutableTestClock clock) throws Exception {
        clock.advance(java.time.Duration.ofSeconds(61));
        try (var connection = jdbc.getDataSource().getConnection()) {
            assertTrue(connection.getMetaData().getURL().startsWith("jdbc:h2:mem:m1_auth_batch"));
        }
        // 每次 HTTP 调用保持自己的真实事务边界，避免测试长事务的一级缓存掩盖账号变更。
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM sys_user_campus");
        jdbc.update("DELETE FROM campus_location");
        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM sys_user_role");
        jdbc.update("DELETE FROM sys_user");
        jdbc.update("DELETE FROM sys_role");
        jdbc.update("INSERT INTO sys_role(id,role_code,role_name) VALUES(1,?,?),(2,?,?),(3,?,?)",
                RoleCodes.REPORTER, "报修用户", RoleCodes.WORKER, "维修人员", RoleCodes.SYS_ADMIN, "系统管理员");
        insertUser(101, "admin-test", "ENABLED", 3, 3);
        insertUser(202, "worker-test", "ENABLED", 7, 2);
        jdbc.update("INSERT INTO worker_profile(id,user_id) VALUES(999,202)");
    }

    private void insertUser(long id, String username, String status, long version, long roleId) {
        jdbc.update("INSERT INTO sys_user(id,username,password_hash,display_name,status,auth_version,created_at,updated_at) "
                        + "VALUES(?,?,?,?,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
                id, username, passwords.encode(PASSWORD), username + " display", status, version);
        jdbc.update("INSERT INTO sys_user_role(user_id,role_id) VALUES(?,?)", id, roleId);
    }

    private String login(String username) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", PASSWORD))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.expiresInSeconds").value(900))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).path("data").path("accessToken").asText();
    }

    @Test void excludesDefaultUsersAndKeepsOnlyJwtAuthentication() {
        assertTrue(ConditionEvaluationReport.get(context.getBeanFactory()).getExclusions()
                .contains(UserDetailsServiceAutoConfiguration.class.getName()));
        assertTrue(context.getBeansOfType(UserDetailsService.class).isEmpty());
        assertFalse(context.containsBean("inMemoryUserDetailsManager"));
        assertEquals(1, context.getBeansOfType(CurrentActorProvider.class).size());
        var chains = context.getBean(FilterChainProxy.class).getFilterChains();
        assertEquals(1, chains.size());
        var filters = chains.get(0).getFilters();
        assertEquals(1, filters.stream().filter(JwtAuthenticationFilter.class::isInstance).count());
        assertTrue(filters.stream().noneMatch(filter -> filter instanceof BasicAuthenticationFilter
                || filter instanceof UsernamePasswordAuthenticationFilter));
    }

    @Test void correctDatabasePasswordIssuesTokenAndMeReturnsDatabaseAdmin() throws Exception {
        assertTrue(users.findByUsername("admin-test").getPasswordHash().startsWith("$2"));
        String token = login("admin-test");
        var claims = tokens.parse(token);
        assertEquals(900, (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000);
        assertEquals("101", claims.getSubject());
        assertEquals(3, ((Number) claims.get("auth_version")).longValue());
        assertFalse(claims.containsKey("roles"));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.userId").value(101))
                .andExpect(jsonPath("$.data.username").value("admin-test"))
                .andExpect(jsonPath("$.data.displayName").value("admin-test display"))
                .andExpect(jsonPath("$.data.roles", contains(RoleCodes.SYS_ADMIN)));
    }

    @Test void wrongPasswordAndMissingUserHaveTheSameSafe401() throws Exception {
        for (String username : new String[]{"admin-test", "not-existing"}) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("username", username, "password", "wrong-password"))))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401))
                    .andExpect(jsonPath("$.message").value("用户名或密码错误"))
                    .andExpect(jsonPath("$.data").isEmpty());
        }
    }

    @Test void disabledAccountCannotLoginOrReuseAnAlreadyIssuedToken() throws Exception {
        String token = login("admin-test");
        jdbc.update("UPDATE sys_user SET status='DISABLED' WHERE id=101");
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "admin-test", "password", PASSWORD))))
                .andExpect(status().isUnauthorized());
        assertMeUnauthorized(token);
    }

    @Test void actualMapperVersionIncrementRejectsOldTokenAndNewLoginWorks() throws Exception {
        String oldToken = login("admin-test");
        assertEquals(1, users.incrementAuthVersion(101));
        assertEquals(4, users.findById(101).getAuthVersion());
        assertMeUnauthorized(oldToken);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + login("admin-test")))
                .andExpect(status().isOk());
    }

    @Test void roleChangeWithVersionIncrementRevokesOldTokenAndLoadsNewDatabaseRole() throws Exception {
        String oldToken = login("admin-test");
        jdbc.update("UPDATE sys_user_role SET role_id=1 WHERE user_id=101");
        assertEquals(1, users.incrementAuthVersion(101));
        assertMeUnauthorized(oldToken);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + login("admin-test")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.roles", contains(RoleCodes.REPORTER)));
    }

    @Test void passwordChangeWithVersionIncrementRevokesOldToken() throws Exception {
        String oldToken = login("admin-test");
        jdbc.update("UPDATE sys_user SET password_hash=? WHERE id=101", passwords.encode("test-only-new-password"));
        assertEquals(1, users.incrementAuthVersion(101));
        assertMeUnauthorized(oldToken);
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "admin-test", "password", PASSWORD))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "admin-test", "password", "test-only-new-password"))))
                .andExpect(status().isOk());
    }

    @Test void expiredTokenAndMissingTokenAreUnauthorized() throws Exception {
        String expired = Jwts.builder().issuer("m1-auth-integration").subject("101").claim("auth_version", 3)
                .expiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        assertMeUnauthorized(expired);
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test void sysAdminDoesNotImplicitlyBecomeWorkerAndWorkerCanAccess() throws Exception {
        mvc.perform(get("/m1-auth-test/worker-only").header("Authorization", "Bearer " + login("admin-test")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        mvc.perform(get("/m1-auth-test/worker-only").header("Authorization", "Bearer " + login("worker-test")))
                .andExpect(status().isOk());
    }

    @Test void differentUsersRemainIsolatedAndBearerDoesNotCreateAnHttpSession() throws Exception {
        String admin = login("admin-test");
        String worker = login("worker-test");
        var result = mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + worker))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.userId").value(202)).andReturn();
        assertNull(result.getRequest().getSession(false));
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.userId").value(101));
    }

    @Test void registrationCannotAcceptClientSuppliedIdentityOrRoles() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"new-reporter\",\"password\":\"test-only-register-password\","
                                + "\"displayName\":\"新报修用户\",\"userId\":101,\"roles\":[\"SYS_ADMIN\",\"WORKER\"],\"system\":true}"))
                .andExpect(status().isOk());
        SysUser registered = users.findByUsername("new-reporter");
        assertNotNull(registered);
        assertNotEquals(101L, registered.getId());
        assertEquals(java.util.List.of(RoleCodes.REPORTER), users.findRoleCodes(registered.getId()));
        assertTrue(passwords.matches("test-only-register-password", registered.getPasswordHash()));
    }

    static java.util.stream.Stream<Arguments> validRegistrationBoundaries() {
        return java.util.stream.Stream.of(
                Arguments.of("normal", "boundary-user", PASSWORD, "报修用户"),
                Arguments.of("username-64", "u".repeat(64), PASSWORD, "报修用户"),
                Arguments.of("unicode-username-64", "用".repeat(64), PASSWORD, "报修用户"),
                Arguments.of("display-name-100", "boundary-user", PASSWORD, "名".repeat(100)),
                Arguments.of("ascii-password-72-bytes", "boundary-user", "p".repeat(72), "报修用户"),
                Arguments.of("utf8-password-72-bytes", "boundary-user", "汉".repeat(24), "报修用户"));
    }

    @ParameterizedTest(name="{index}: {0}")
    @MethodSource("validRegistrationBoundaries")
    void registrationAcceptsValidBoundaries(String label, String username, String password, String displayName) throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username",username,"password",password,"displayName",displayName))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").isEmpty());
        var user = users.findByUsername(username);
        assertNotNull(user);
        assertEquals(displayName, user.getDisplayName());
        assertTrue(passwords.matches(password, user.getPasswordHash()));
        assertNotEquals(password, user.getPasswordHash());
        assertEquals(java.util.List.of(RoleCodes.REPORTER), users.findRoleCodes(user.getId()));
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username",username,"password",password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = json.readTree(body).path("data").path("accessToken").asText();
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.roles", contains(RoleCodes.REPORTER)));
    }

    static java.util.stream.Stream<Arguments> invalidRegistrationBoundaries() {
        return java.util.stream.Stream.of(
                Arguments.of("empty-username", "", PASSWORD, "报修用户"),
                Arguments.of("blank-username", " \t\n", PASSWORD, "报修用户"),
                Arguments.of("unicode-blank-username", "　", PASSWORD, "报修用户"),
                Arguments.of("nbsp-username", "\u00a0", PASSWORD, "报修用户"),
                Arguments.of("null-username", null, PASSWORD, "报修用户"),
                Arguments.of("username-65", "u".repeat(65), PASSWORD, "报修用户"),
                Arguments.of("empty-display-name", "boundary-user", PASSWORD, ""),
                Arguments.of("blank-display-name", "boundary-user", PASSWORD, " \t\n"),
                Arguments.of("unicode-blank-display-name", "boundary-user", PASSWORD, "　\u00a0"),
                Arguments.of("null-display-name", "boundary-user", PASSWORD, null),
                Arguments.of("display-name-101", "boundary-user", PASSWORD, "名".repeat(101)),
                Arguments.of("empty-password", "boundary-user", "", "报修用户"),
                Arguments.of("blank-password", "boundary-user", " ".repeat(8), "报修用户"),
                Arguments.of("unicode-blank-password", "boundary-user", "　".repeat(8), "报修用户"),
                Arguments.of("nbsp-password", "boundary-user", "\u00a0".repeat(8), "报修用户"),
                Arguments.of("null-password", "boundary-user", null, "报修用户"),
                Arguments.of("short-password", "boundary-user", "short", "报修用户"),
                Arguments.of("utf8-password-73-bytes", "boundary-user", "汉".repeat(24) + "a", "报修用户"),
                Arguments.of("ascii-password-73-bytes", "boundary-user", "p".repeat(73), "报修用户"));
    }

    @ParameterizedTest(name="{index}: {0}")
    @MethodSource("invalidRegistrationBoundaries")
    void registrationRejectsInvalidBoundariesWithoutWriting(String label, String username, String password, String displayName) throws Exception {
        var request = new java.util.HashMap<String,Object>();
        request.put("username",username); request.put("password",password); request.put("displayName",displayName);
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user", Integer.class);
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(request)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data").isEmpty());
        assertEquals(before, jdbc.queryForObject("SELECT COUNT(*) FROM sys_user", Integer.class));
    }

    @ParameterizedTest(name="invalid-json-{index}")
    @ValueSource(strings={"{}", "[]", "{", "{\"username\":{},\"password\":\"test-only-password\",\"displayName\":\"name\"}"})
    void registrationRejectsMissingFieldsAndInvalidJson(String body) throws Exception {
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user", Integer.class);
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
        assertEquals(before, jdbc.queryForObject("SELECT COUNT(*) FROM sys_user", Integer.class));
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void invalidRegistrationDoesNotExposePassword(CapturedOutput output) throws Exception {
        String password = "test-only-do-not-log-" + "汉".repeat(25);
        String request = json.writeValueAsString(new com.dhu.fix.modules.system.dto.RegisterRequest(
                "private-boundary", password, "name"));
        assertEquals(3, json.readTree(request).size());
        assertFalse(json.readTree(request).has("passwordWithinUtf8Limit"));
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertFalse(body.contains(password));
        assertFalse(output.getAll().contains(password));
        assertNull(users.findByUsername("private-boundary"));
    }

    private void assertMeUnauthorized(String token) throws Exception {
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));
    }
    private org.springframework.test.web.servlet.ResultActions change(String token,String oldPassword,String newPassword) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/users/me/password")
                .header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("oldPassword",oldPassword,"newPassword",newPassword))));
    }
    @Test void currentUserPasswordChangeRevokesAllOldTokensAndNewPasswordLogsIn() throws Exception {
        String token=login("admin-test"),second=tokens.issue(101,3);
        change(token,PASSWORD,"test-only-updated-password").andExpect(status().isOk());
        assertEquals(4,users.findById(101).getAuthVersion());assertMeUnauthorized(token);assertMeUnauthorized(second);
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("username","admin-test","password",PASSWORD)))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("username","admin-test","password","test-only-updated-password")))).andExpect(status().isOk());
    }
    @Test void wrongOldPasswordOrInvalidNewPasswordLeavesCredentialsUntouched() throws Exception {
        String token=login("admin-test"),hash=users.findById(101).getPasswordHash();
        change(token,"wrong","test-only-next-password").andExpect(status().isBadRequest());
        for(String next:new String[]{"short"," ","汉".repeat(25)}) change(token,PASSWORD,next).andExpect(status().isBadRequest());
        assertEquals(hash,users.findById(101).getPasswordHash());assertEquals(3,users.findById(101).getAuthVersion());
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+token)).andExpect(status().isOk());
    }
    @Test void requestCannotSelectAnotherUserAndWorkerIdIsNotUserId() throws Exception {
        String token=login("worker-test"),adminHash=users.findById(101).getPasswordHash();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/users/me/password?userId=101")
                .header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("oldPassword",PASSWORD,"newPassword","test-only-worker-password","userId",101,"system",true))))
                .andExpect(status().isOk());
        assertEquals(adminHash,users.findById(101).getPasswordHash());assertEquals(3,users.findById(101).getAuthVersion());
        assertEquals(8,users.findById(202).getAuthVersion());assertTrue(passwords.matches("test-only-worker-password",users.findById(202).getPasswordHash()));
    }
    @Test void serverLogoutRevokesOtherTokensForSameUserButNotOtherUsers() throws Exception {
        String token=login("admin-test"),worker=login("worker-test"),other=tokens.issue(101,3);
        mvc.perform(post("/api/auth/logout").header("Authorization","Bearer "+token)).andExpect(status().isOk());
        assertMeUnauthorized(token);assertMeUnauthorized(other);assertEquals(4,users.findById(101).getAuthVersion());
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+worker)).andExpect(status().isOk());
        mvc.perform(post("/api/auth/logout").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
    }
    @Test void missingIdentityCannotLogoutOrChangePassword() throws Exception {
        mvc.perform(post("/api/auth/logout")).andExpect(status().isUnauthorized());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/users/me/password").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("oldPassword",PASSWORD,"newPassword","test-only-password")))).andExpect(status().isUnauthorized());
    }
    @Test void concurrentLogoutRechecksVersionUnderLock() throws Exception {
        String token=login("admin-test");var pool=java.util.concurrent.Executors.newFixedThreadPool(2);var go=new java.util.concurrent.CountDownLatch(1);
        try {
            java.util.concurrent.Callable<Integer> action=()->{go.await();return mvc.perform(post("/api/auth/logout").header("Authorization","Bearer "+token)).andReturn().getResponse().getStatus();};
            var a=pool.submit(action);var b=pool.submit(action);go.countDown();
            var codes=java.util.List.of(a.get(10,java.util.concurrent.TimeUnit.SECONDS),b.get(10,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(1,codes.stream().filter(x->x==200).count());assertEquals(1,codes.stream().filter(x->x==401).count());
            assertEquals(4,users.findById(101).getAuthVersion());
        } finally{pool.shutdownNow();}
    }
    @Test void concurrentVersionIncrementsAreAtomic() throws Exception {
        var pool=java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            var tasks=new java.util.ArrayList<java.util.concurrent.Future<Integer>>();for(int i=0;i<4;i++)tasks.add(pool.submit(()->users.incrementAuthVersion(101)));
            for(var task:tasks)assertEquals(1,task.get(10,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(7,users.findById(101).getAuthVersion());
        } finally{pool.shutdownNow();}
    }
    @Test void concurrentPasswordChangesCannotBothUseTheOldCredential() throws Exception {
        String token=login("admin-test");var pool=java.util.concurrent.Executors.newFixedThreadPool(2);var go=new java.util.concurrent.CountDownLatch(1);
        try {
            var a=pool.submit(()->{go.await();return change(token,PASSWORD,"test-only-concurrent-a").andReturn().getResponse().getStatus();});
            var b=pool.submit(()->{go.await();return change(token,PASSWORD,"test-only-concurrent-b").andReturn().getResponse().getStatus();});
            go.countDown();var codes=java.util.List.of(a.get(10,java.util.concurrent.TimeUnit.SECONDS),b.get(10,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(1,codes.stream().filter(x->x==200).count());assertEquals(1,codes.stream().filter(x->x==401).count());
            var user=users.findById(101);assertEquals(4,user.getAuthVersion());
            assertTrue(passwords.matches("test-only-concurrent-a",user.getPasswordHash()) ^ passwords.matches("test-only-concurrent-b",user.getPasswordHash()));
        } finally{pool.shutdownNow();}
    }
    @Test void transactionRollbackRestoresPasswordAndVersionTogether() throws Exception {
        String token=login("admin-test"),hash=users.findById(101).getPasswordHash();
        var authentication=new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(tokens.parse(token),null,java.util.List.of());
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(authentication);
        try {
            assertThrows(IllegalStateException.class,()->new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(s->{
                credentials.changePassword(new com.dhu.fix.modules.system.dto.PasswordChangeRequest(PASSWORD,"test-only-rolled-back"));
                throw new IllegalStateException("test-only transaction failure");
            }));
        } finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
        assertEquals(hash,users.findById(101).getPasswordHash());assertEquals(3,users.findById(101).getAuthVersion());
    }

    private org.springframework.test.web.servlet.ResultActions cancel(String token, Map<String,String> data) throws Exception {
        return mvc.perform(post("/api/users/me/cancel").header("Authorization","Bearer "+token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(data)));
    }

    private org.springframework.test.web.servlet.ResultActions state(String token, long id, String action) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/api/admin/users/"+id+"/"+action).header("Authorization","Bearer "+token));
    }

    @Test void cancelOnlySelfAndKeepOrders() throws Exception {
        insertUser(303,"report-life","ENABLED",0,1);
        String token = login("report-life"), admin = login("admin-test");
        var valid = Map.of("currentPassword", PASSWORD);
        cancel(admin, valid).andExpect(status().isForbidden());
        cancel(token, Map.of("currentPassword", PASSWORD, "userId","101")).andExpect(status().isBadRequest());
        cancel(token, Map.of("currentPassword","wrong")).andExpect(status().isBadRequest());
        jdbc.update("INSERT INTO repair_order(id,reporter_id,status) VALUES(7,303,'TO_ACCEPT')");
        cancel(token, valid).andExpect(status().isConflict());
        jdbc.update("UPDATE repair_order SET status='COMPLETED' WHERE id=7");
        cancel(token, valid).andExpect(status().isOk());
        assertMeUnauthorized(token);
        assertEquals("CANCELLED",users.findById(303).getStatus());
        assertEquals(1L,users.findById(303).getAuthVersion());
        assertEquals(303L,jdbc.queryForObject("SELECT reporter_id FROM repair_order WHERE id=7",Long.class));
        state(admin,303,"enable").andExpect(status().isConflict());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username","report-life","password",PASSWORD))))
                .andExpect(status().isUnauthorized());
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM operation_log WHERE summary LIKE ?",Integer.class,"%"+PASSWORD+"%"));
    }

    private void changeRoles(String token, String roles, String campuses, String extra, int expected) throws Exception {
        var data = new java.util.HashMap<String,Object>();
        data.put("previousRoles", users.findRoleCodes(303L));
        data.put("previousCampusIds", jdbc.queryForList("SELECT campus_id FROM sys_user_campus WHERE user_id=303",Long.class));
        data.put("roles", roles.isEmpty() ? java.util.List.of() : java.util.List.of(roles.split(",")));
        data.put("campusIds", campuses.isEmpty() ? java.util.List.of() : java.util.List.of(Long.valueOf(campuses)));
        if (!extra.isEmpty()) data.put("capacity", 3);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/admin/users/303/roles")
                .header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(data))).andExpect(status().is(expected));
    }

    @Test void businessRolesAndProfile() throws Exception {
        insertUser(303,"report-roles","ENABLED",0,1);
        jdbc.update("INSERT INTO sys_role VALUES(4,'LOGISTICS_ADMIN','logistics')");
        jdbc.update("INSERT INTO campus_location VALUES(8,1,NULL,'ENABLED')");
        String admin = login("admin-test");
        changeRoles(login("worker-test"),"WORKER","","new",403);
        changeRoles(admin,"SYS_ADMIN","","",400);
        changeRoles(admin,"WORKER","","",400);
        changeRoles(admin,"LOGISTICS_ADMIN","","",400);
        changeRoles(admin,"WORKER,LOGISTICS_ADMIN","99","new",400);
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM worker_profile WHERE user_id=303",Integer.class));
        changeRoles(admin,"WORKER,LOGISTICS_ADMIN","8","new",200);
        assertEquals(2,users.findRoleCodes(303L).size());
        Long profile=jdbc.queryForObject("SELECT id FROM worker_profile WHERE user_id=303",Long.class);
        jdbc.update("INSERT INTO repair_order(id,worker_id,reporter_id,status) VALUES(88,?,303,'TO_ACCEPT')",profile);
        changeRoles(admin,"LOGISTICS_ADMIN","8","",409);
        jdbc.update("UPDATE repair_order SET status='COMPLETED' WHERE id=88");
        changeRoles(admin,"REPORTER,LOGISTICS_ADMIN","8","",200);
        assertEquals(8L,jdbc.queryForObject("SELECT campus_id FROM sys_user_campus WHERE user_id=303",Long.class));
        changeRoles(admin,"REPORTER,WORKER","","",200);
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM operation_log WHERE action='ACCOUNT_ROLES_UPDATE' AND target_id='303' AND outcome='SUCCESS'",Integer.class) >= 3);
        assertEquals(profile,jdbc.queryForObject("SELECT id FROM worker_profile WHERE user_id=303",Long.class));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_campus WHERE user_id=303",Integer.class));
        assertEquals(java.util.Set.of("REPORTER","WORKER"),new java.util.HashSet<>(users.findRoleCodes(303L)));
    }

    @Test void createAndRestoreAccounts() throws Exception {
        jdbc.update("INSERT INTO sys_role VALUES(4,'LOGISTICS_ADMIN','logistics')");
        jdbc.update("INSERT INTO campus_location VALUES(8,1,NULL,'ENABLED')");
        String admin = login("admin-test");
        for (String role : java.util.List.of("WORKER","REPORTER","LOGISTICS_ADMIN","SYS_ADMIN")) {
            var data = new java.util.HashMap<String,Object>();
            data.put("account",Map.of("username",role,"password",PASSWORD,"displayName","test"));
            data.put("role", role);
            data.put("campusIds", role.equals("LOGISTICS_ADMIN") ? java.util.List.of(8) : java.util.List.of());
            if (role.equals("WORKER")) data.put("capacity", 5);
            var response = mvc.perform(post("/api/admin/users").header("Authorization","Bearer "+admin)
                    .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(data)));
            if (role.equals("SYS_ADMIN")) {
                response.andExpect(status().isBadRequest());
                assertNull(users.findByUsername(role));
                continue;
            }
            response.andExpect(status().isOk());
            long id = users.findByUsername(role).getId();
            assertEquals(java.util.List.of(role),users.findRoleCodes(id));
            if (role.equals("WORKER")) assertEquals(5,jdbc.queryForObject("SELECT capacity FROM worker_profile WHERE user_id=?",Integer.class,id));
            if (role.equals("LOGISTICS_ADMIN")) {
                String old = login(role);
                state(admin,id,"disable").andExpect(status().isOk());
                assertMeUnauthorized(old);
                state(tokens.issue(202,7),id,"enable").andExpect(status().isForbidden());
                state(admin,id,"enable").andExpect(status().isOk());
                assertMeUnauthorized(old);
                assertNotNull(login(role));
                for (String action : java.util.List.of("ACCOUNT_DISABLE","ACCOUNT_ENABLE")) {
                    assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM operation_log WHERE action=? AND target_id=? AND outcome='SUCCESS'",
                            Integer.class,action,String.valueOf(id)) > 0);
                }
                assertEquals(java.util.List.of(role),users.findRoleCodes(id));
                assertEquals(8L,jdbc.queryForObject("SELECT campus_id FROM sys_user_campus WHERE user_id=?",Long.class,id));
            }
        }
    }

    @Test void rejectStaleOrderAfterCancellation() throws Exception {
        insertUser(404,"stale-report","ENABLED",0,1);
        String token = login("stale-report");
        cancel(token,Map.of("currentPassword",PASSWORD)).andExpect(status().isOk());
        var security = org.springframework.security.core.context.SecurityContextHolder.getContext();
        try {
            security.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                    tokens.parse(token), null, java.util.List.of()));
            var staleOrder = new com.dhu.fix.modules.workorder.entity.RepairOrder();
            staleOrder.setReporterId(404L);
            var orders = context.getBean(com.dhu.fix.modules.workorder.mapper.RepairOrderMapper.class);
            var rejected = assertThrows(com.dhu.fix.common.exception.BusinessException.class, () -> orders.insert(staleOrder));
            assertEquals(401, rejected.getCode());
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }

    @Test void rejectInvalidLinksWithoutLeavingAnAccount() throws Exception {
        String admin = login("admin-test");
        jdbc.update("INSERT INTO sys_role VALUES(4,'LOGISTICS_ADMIN','logistics')");
        for (var role : java.util.List.of("WORKER","LOGISTICS_ADMIN")) {
            var data = new java.util.HashMap<String,Object>();
            data.put("account",Map.of("username","invalid-link","password",PASSWORD,"displayName","test"));
            data.put("role",role);
            data.put("campusIds", role.equals("WORKER") ? java.util.List.of() : java.util.List.of(9999));
            if (role.equals("WORKER")) {
                data.put("capacity", 3);
                data.put("baseLocationId", 9999);
            }
            mvc.perform(post("/api/admin/users").header("Authorization","Bearer "+admin)
                    .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(data)))
                    .andExpect(status().isBadRequest());
            assertNull(users.findByUsername("invalid-link"));
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM worker_profile",Integer.class));
        }
    }

    @Test void cannotCancelWithAdditionalRoles() throws Exception {
        jdbc.update("INSERT INTO sys_user_role VALUES(202,1)");
        cancel(login("worker-test"),Map.of("currentPassword",PASSWORD)).andExpect(status().isForbidden());
        assertEquals("ENABLED",users.findById(202).getStatus());
    }
}
