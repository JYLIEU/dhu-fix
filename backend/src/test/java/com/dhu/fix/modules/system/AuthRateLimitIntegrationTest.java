package com.dhu.fix.modules.system;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.stub.MutableTestClock;
import com.dhu.fix.modules.system.service.AuthRateLimitGateway;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "dhu-fix.auth.login-window-seconds=60", "dhu-fix.auth.login-max-count=5",
        "spring.datasource.url=jdbc:h2:mem:auth_limits;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.sql.init.schema-locations=classpath:schema-m1-auth-h2.sql,classpath:schema-worker-create-h2.sql",
        "dhu-fix.files.enabled=false", "dhu-fix.dev-actor.enabled=false"})
@ActiveProfiles("test")
@Import(AuthTestTime.class)
@AutoConfigureMockMvc
class AuthRateLimitIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired MutableTestClock clock;
    @Autowired AuthRateLimitGateway gateway;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void freshWindow() {
        clock.advance(Duration.ofSeconds(61));
        jdbc.update("DELETE FROM operation_log");
    }

    private MockHttpServletRequestBuilder login(String name, int ip) {
        return post("/api/auth/login").contentType("application/json")
                .with(r -> { r.setRemoteAddr("192.0.2." + ip); return r; })
                .content("{\"username\":\"" + name + "\",\"password\":\"wrong-test-password\"}");
    }

    @Test void accountAcrossAddressesAndExactExpiry() throws Exception {
        for (int i=1; i<=5; i++) mvc.perform(login("Missing", i)).andExpect(status().isUnauthorized());
        mvc.perform(login(" missing ", 6)).andExpect(status().isTooManyRequests());
        mvc.perform(login("another", 6)).andExpect(status().isUnauthorized());
        clock.advance(Duration.ofSeconds(60));
        mvc.perform(login("Missing", 6)).andExpect(status().isUnauthorized());
    }

    @Test void ipAcrossAccountsAndSeparateRegistrationQuota() throws Exception {
        for (int i=0; i<6; i++) {
            mvc.perform(login("n" + i, 8).header("X-Forwarded-For", "198.51.100." + i))
                    .andExpect(status().is(i == 5 ? 429 : 401));
        }
        for (int i=0; i<6; i++) {
            mvc.perform(post("/api/auth/register").contentType("application/json").content("{}")
                    .with(r -> {r.setRemoteAddr("192.0.2.8"); return r;}))
                    .andExpect(status().is(i == 5 ? 429 : 400));
        }
        assertEquals(12, jdbc.queryForObject("SELECT COUNT(*) FROM operation_log WHERE actor_user_id IS NULL AND outcome='FAILED'", Integer.class));
    }

    @Test void concurrentAccountQuota() throws Exception {
        var pool = Executors.newFixedThreadPool(12);
        var start = new CountDownLatch(1);
        var results = new ArrayList<Future<Integer>>();
        try {
            for (int i=1; i<=12; i++) {
                int ip = i;
                results.add(pool.submit(() -> {
                    start.await();
                    return mvc.perform(login("parallel", ip)).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            int accepted = 0;
            for (var future : results) {
                int code = future.get(30, TimeUnit.SECONDS);
                if (code == 401) accepted++;
                else assertEquals(429, code);
            }
            assertEquals(5, accepted);
        } finally { pool.shutdownNow(); }
    }

    @Test void badLimiterArgumentsFailClosed() {
        assertEquals(503, assertThrows(BusinessException.class, () -> gateway.registerIp("192.0.2.7", 0, 5)).getCode());
    }
}
