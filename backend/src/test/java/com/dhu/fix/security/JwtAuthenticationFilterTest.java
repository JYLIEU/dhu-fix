package com.dhu.fix.security;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.exception.GlobalExceptionHandler;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.system.contracts.IdentityService;
import com.dhu.fix.modules.system.entity.SysUser;
import com.dhu.fix.modules.system.mapper.SysUserMapper;
import com.dhu.fix.modules.system.service.impl.IdentityServiceImpl;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.*;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.access.ExceptionTranslationFilter;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.*;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 真实 JWT + 原 SecurityConfig/过滤器链 + 独立 MVC；数据库替身仅位于本测试文件。 */
class JwtAuthenticationFilterTest {
    private static final String SECRET = "test-only-jwt-signing-key-for-m1-security-with-64-characters-123456";
    private static final String ISSUER = "m1-security-test";
    private static AnnotationConfigWebApplicationContext context;
    private static MockMvc mvc;
    private static TestUserMapper users;
    private static JwtTokenService tokens;

    static class TestUserMapper implements SysUserMapper {
        final Map<Long, SysUser> records = new HashMap<>();
        List<String> roles = List.of("REPORTER");
        RuntimeException userFailure;
        RuntimeException roleFailure;
        int userQueries;
        int roleQueries;

        @Override public SysUser findById(long id) {
            userQueries++;
            if (userFailure != null) throw userFailure;
            return records.get(id);
        }
        @Override public List<String> findRoleCodes(long id) {
            roleQueries++;
            if (roleFailure != null) throw roleFailure;
            return roles;
        }
        @Override public SysUser findByUsername(String username) { throw new UnsupportedOperationException(); }
        @Override public int insert(SysUser user) { throw new UnsupportedOperationException(); }
        @Override public int insertReporterRole(long userId) { throw new UnsupportedOperationException(); }
        @Override public int countAdmins() { throw new UnsupportedOperationException(); }
        @Override public int insertRoleByCode(long userId, String roleCode) { throw new UnsupportedOperationException(); }
        @Override public int incrementAuthVersion(long id) { throw new UnsupportedOperationException(); }
    }

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, GlobalExceptionHandler.class, IdentityServiceImpl.class})
    static class WebConfig {
        @Bean TestUserMapper userMapper() { return new TestUserMapper(); }
        @Bean JwtTokenService tokens() { return new JwtTokenService(SECRET, ISSUER, 900, Clock.systemUTC()); }
        @Bean ProbeController probe(IdentityService identity) { return new ProbeController(identity); }
    }

    @RestController
    static class ProbeController {
        private final IdentityService identity;

        ProbeController(IdentityService identity) { this.identity = identity; }

        @GetMapping("/probe/actor")
        ApiResponse<Map<String, Object>> actor() {
            Actor actor = identity.requireActor();
            var authorities = SecurityContextHolder.getContext().getAuthentication().getAuthorities()
                    .stream().map(authority -> authority.getAuthority()).toList();
            return ApiResponse.success(Map.of("userId", actor.userId(), "roles", actor.roles(),
                    "system", actor.system(), "authorities", authorities));
        }

        @GetMapping("/api/auth/login")
        ApiResponse<Map<String, Boolean>> anonymousProbe() {
            return ApiResponse.success(Map.of("anonymous",
                    SecurityContextHolder.getContext().getAuthentication() instanceof AnonymousAuthenticationToken));
        }

        @GetMapping("/probe/forbidden")
        ApiResponse<Void> forbidden() { throw new BusinessException(403, "无权限"); }

        @GetMapping("/probe/downstream")
        ApiResponse<Void> downstream() { throw new BusinessException(409, "业务冲突"); }
    }

    @BeforeAll static void open() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(WebConfig.class);
        context.refresh();
        users = context.getBean(TestUserMapper.class);
        tokens = context.getBean(JwtTokenService.class);
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", FilterChainProxy.class)).build();
    }

    @AfterAll static void close() { if (context != null) context.close(); }

    @BeforeEach void reset() {
        SecurityContextHolder.clearContext();
        users.records.clear();
        users.roles = List.of("REPORTER");
        users.userFailure = null;
        users.roleFailure = null;
        users.userQueries = 0;
        users.roleQueries = 0;
        SysUser user = new SysUser();
        user.setId(2001L); user.setStatus("ENABLED"); user.setAuthVersion(3L);
        users.records.put(2001L, user);
    }

    private String validToken() { return tokens.issue(2001, 3); }

    @Test void authenticatesRealActorAndDatabaseAuthorities() throws Exception {
        mvc.perform(get("/probe/actor").header("Authorization", "Bearer " + validToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.userId").value(2001))
                .andExpect(jsonPath("$.data.roles[0]").value("REPORTER"))
                .andExpect(jsonPath("$.data.authorities[0]").value("ROLE_REPORTER"))
                .andExpect(jsonPath("$.data.system").value(false));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test void missingTokenRemainsAnonymousOnPublicRouteAnd401OnProtectedRoute() throws Exception {
        mvc.perform(get("/api/auth/login")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.anonymous").value(true));
        mvc.perform(get("/probe/actor")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        assertEquals(0, users.userQueries);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-a-jwt", "a.b.c", "Bearer not-a-jwt"})
    void malformedTokenUsesExisting401EntryPoint(String token) throws Exception {
        mvc.perform(get("/probe/actor").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("未登录"));
        assertEquals(0, users.userQueries);
    }

    @Test void expiredTokenReturns401BeforeDatabaseQuery() throws Exception {
        String expired = new JwtTokenService(
                SECRET,
                ISSUER,
                900,
                Clock.fixed(Instant.now().minusSeconds(3600), java.time.ZoneOffset.UTC)
        ).issue(2001, 3);

        mvc.perform(get("/probe/actor").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));

        assertEquals(0, users.userQueries);
    }

    @Test void wrongSignatureReturns401() throws Exception {
        String forged = new JwtTokenService("different-test-signing-key-with-at-least-64-characters-123456789012", ISSUER, 900, Clock.systemUTC()).issue(2001, 3);
        mvc.perform(get("/probe/actor").header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));
        assertEquals(0, users.userQueries);
    }

    @Test void missingUserReturns401WithoutRoleQuery() throws Exception {
        users.records.clear();
        mvc.perform(get("/probe/actor").header("Authorization", "Bearer " + validToken()))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));
        assertEquals(0, users.roleQueries);
    }

    @Test void disabledUserReturns401() throws Exception {
        users.records.get(2001L).setStatus("DISABLED");
        mvc.perform(get("/probe/actor").header("Authorization", "Bearer " + validToken()))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));
        assertEquals(0, users.roleQueries);
    }

    @Test void versionMismatchReturns401() throws Exception {
        users.records.get(2001L).setAuthVersion(4L);
        mvc.perform(get("/probe/actor").header("Authorization", "Bearer " + validToken()))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));
        assertEquals(0, users.roleQueries);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-version", "text-version", "fractional-version", "negative-version", "bad-user", "missing-expiration"})
    void malformedIdentityClaimsReturn401(String scenario) throws Exception {
        var builder = Jwts.builder().issuer(ISSUER).subject(scenario.equals("bad-user") ? "bad-id" : "2001");
        if (!scenario.equals("missing-version")) {
            Object version = switch (scenario) {
                case "text-version" -> "not-a-number";
                case "fractional-version" -> 3.5;
                case "negative-version" -> -1;
                default -> 3;
            };
            builder.claim("auth_version", version);
        }
        if (!scenario.equals("missing-expiration")) builder.expiration(Date.from(Instant.now().plusSeconds(300)));
        String token = builder.signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        mvc.perform(get("/probe/actor").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));
        assertEquals(0, users.userQueries);
    }

    @ParameterizedTest
    @ValueSource(strings = {"user-connection", "user-timeout", "role-connection", "role-timeout"})
    void databaseFailuresReturnSafe503AndNever401(String scenario) throws Exception {
        DataAccessException error = scenario.endsWith("timeout")
                ? new QueryTimeoutException("SELECT secret_column TEST_INTERNAL_SENTINEL")
                : new DataAccessResourceFailureException("database password=TEST_INTERNAL_SENTINEL");
        if (scenario.startsWith("user")) users.userFailure = error;
        else users.roleFailure = error;
        mvc.perform(get("/probe/actor").header("Authorization", "Bearer " + validToken()))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value(503))
                .andExpect(jsonPath("$.message").value("认证依赖暂不可用，请稍后重试"))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(content().string(not(containsString("TEST_INTERNAL_SENTINEL"))))
                .andExpect(content().string(not(containsString("SELECT"))))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @ParameterizedTest
    @ValueSource(strings = {"user", "role"})
    void unexpectedQueryRuntimeFailuresReturnSafe500(String query) throws Exception {
        RuntimeException failure = new IllegalArgumentException("TEST_INTERNAL_SENTINEL");
        if (query.equals("user")) users.userFailure = failure;
        else users.roleFailure = failure;
        mvc.perform(get("/probe/actor").header("Authorization", "Bearer " + validToken()))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("系统繁忙，请稍后重试"))
                .andExpect(content().string(not(containsString("TEST_INTERNAL_SENTINEL"))));
    }

    @Test void validRequestThenAnonymousRequestCannotReuseIdentity() throws Exception {
        mvc.perform(get("/probe/actor").header("Authorization", "Bearer " + validToken())).andExpect(status().isOk());
        mvc.perform(get("/probe/actor")).andExpect(status().isUnauthorized());
        mvc.perform(get("/probe/actor").header("Authorization", "Bearer malformed")).andExpect(status().isUnauthorized());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test void downstreamBusiness403And409KeepTheirExistingMappings() throws Exception {
        mvc.perform(get("/probe/forbidden").header("Authorization", "Bearer " + validToken()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        mvc.perform(get("/probe/downstream").header("Authorization", "Bearer " + validToken()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(409));
    }

    @Test void realFilterOrderPlacesJwtBeforeAnonymousAndExceptionTranslation() {
        var chain = context.getBean("springSecurityFilterChain", FilterChainProxy.class).getFilterChains().get(0).getFilters();
        var types = chain.stream().map(filter -> filter.getClass()).toList();
        assertTrue(types.indexOf(JwtAuthenticationFilter.class) >= 0);
        assertTrue(types.indexOf(JwtAuthenticationFilter.class) < types.indexOf(AnonymousAuthenticationFilter.class));
        assertTrue(types.indexOf(JwtAuthenticationFilter.class) < types.indexOf(ExceptionTranslationFilter.class));
        assertTrue(types.indexOf(ExceptionTranslationFilter.class) < types.indexOf(AuthorizationFilter.class));
    }
}
