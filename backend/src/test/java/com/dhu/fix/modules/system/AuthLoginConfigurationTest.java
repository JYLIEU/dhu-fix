package com.dhu.fix.modules.system;

import com.dhu.fix.modules.stub.MutableTestClock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:login_config;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.sql.init.schema-locations=classpath:schema-m1-auth-h2.sql,classpath:schema-worker-create-h2.sql",
        "dhu-fix.auth.login-window-seconds=10", "dhu-fix.auth.login-max-count=2",
        "dhu-fix.files.enabled=false", "dhu-fix.dev-actor.enabled=false"})
@ActiveProfiles("test")
@Import(AuthTestTime.class)
@AutoConfigureMockMvc
class AuthLoginConfigurationTest {
    @Autowired MockMvc mvc;
    @Autowired MutableTestClock clock;

    @Test void testOverridesStaySeparateFromProductionDefaults() throws Exception {
        var env = new MockEnvironment();
        var loader = new YamlPropertySourceLoader();
        loader.load("main", new ClassPathResource("application.yml")).forEach(env.getPropertySources()::addLast);
        assertEquals("60", env.getProperty("dhu-fix.auth.login-window-seconds"));
        assertEquals("5", env.getProperty("dhu-fix.auth.login-max-count"));
        loader.load("test", new ClassPathResource("application-test.yml")).forEach(env.getPropertySources()::addFirst);
        assertEquals("100", env.getProperty("dhu-fix.auth.login-max-count"));
        assertEquals("5", env.getProperty("dhu-fix.auth.register-max-count"));
    }

    @Test void configuredQuotaAndWindowApplyToBothCounters() throws Exception {
        attempt("alice", 1, 401);
        attempt("alice", 2, 401);
        attempt("bob", 1, 401);
        clock.advance(Duration.ofSeconds(9));
        attempt("alice", 3, 429);
        attempt("carol", 1, 429);
        clock.advance(Duration.ofSeconds(1));
        attempt("alice", 1, 401);
    }

    private void attempt(String name, int ip, int expected) throws Exception {
        mvc.perform(post("/api/auth/login").contentType("application/json")
                .with(r -> { r.setRemoteAddr("192.0.2." + ip); return r; })
                .content("""
                        {"username":"%s","password":"wrong-test-password"}
                        """.formatted(name))).andExpect(status().is(expected));
    }
}
