package com.dhu.fix.security;

import com.dhu.fix.DhuFixApplication;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;
import org.springframework.test.context.web.ServletTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 非默认TTL下验证真实注册、登录、JWT和/me链路；仅独立H2，不连接外部数据库。 */
@SpringBootTest(classes = DhuFixApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:m1_auth_configured_ttl;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:schema-m1-auth-h2.sql,classpath:schema-auth-credentials-h2.sql",
        "dhu-fix.security.jwt.secret=test-only-configured-ttl-secret-with-at-least-32-characters",
        "dhu-fix.security.jwt.issuer=m1-configured-ttl",
        "dhu-fix.security.jwt.access-ttl-seconds=1234",
        "dhu-fix.dev-actor.enabled=false", "dhu-fix.files.enabled=false",
        "dhu-fix.m4.scheduling.enabled=false"
})
@ActiveProfiles("m1-auth")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners({ServletTestExecutionListener.class, DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class})
class AuthConfiguredTtlIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired JwtTokenService tokens;
    @Autowired Environment environment;

    @Test void configuredLifetimeMatchesLoginResponseAndJwtClaims() throws Exception {
        try (var connection = jdbc.getDataSource().getConnection()) {
            assertTrue(connection.getMetaData().getURL().startsWith("jdbc:h2:mem:m1_auth_configured_ttl"));
        }
        jdbc.update("INSERT INTO sys_role(id,role_code,role_name) VALUES(1,'REPORTER','报修用户')");
        var credentials = Map.of("username","configured-ttl-user","password","test-only-ttl-password");
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username",credentials.get("username"),
                                "password",credentials.get("password"),"displayName","TTL测试"))))
                .andExpect(status().isOk());
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(credentials)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var data = json.readTree(body).path("data");
        long ttl = environment.getRequiredProperty("dhu-fix.security.jwt.access-ttl-seconds", Long.class);
        assertEquals(1234, ttl);
        assertNotEquals(900, data.path("expiresInSeconds").asLong());
        assertEquals(ttl, tokens.getAccessTtlSeconds());
        assertEquals(ttl, data.path("expiresInSeconds").asLong());
        String token = data.path("accessToken").asText();
        var claims = tokens.parse(token);
        assertEquals(ttl, (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000);
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.roles", contains("REPORTER")));
    }
}
