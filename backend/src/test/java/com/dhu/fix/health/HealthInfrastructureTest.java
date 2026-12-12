package com.dhu.fix.health;

import org.junit.jupiter.api.*;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.availability.*;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.sql.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class HealthInfrastructureTest {
    private ApplicationAvailabilityBean availability;
    private MockMvc mvc;
    private boolean failing;
    private boolean valid;
    private final AtomicInteger borrowed=new AtomicInteger(),closed=new AtomicInteger();
    private DatabaseHealthProbe probe;
    @BeforeEach void setup() {
        valid=true;failing=false;borrowed.set(0);closed.set(0);
        var ds=new AbstractDataSource() {
            @Override public Connection getConnection() throws SQLException {
                borrowed.incrementAndGet();
                if(failing)throw new SQLException("test-only-secret-jdbc-url-password");
                return (Connection)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{Connection.class},(p,m,a)->{
                    if(m.getName().equals("isValid")){assertEquals(2,a[0]);return valid;}
                    if(m.getName().equals("close")){closed.incrementAndGet();return null;}
                    throw new AssertionError("Unexpected JDBC operation: "+m.getName());
                });
            }
            @Override public Connection getConnection(String u,String p) throws SQLException {throw new AssertionError("Must reuse configured DataSource");}
        };
        probe=new DatabaseHealthProbe(ds);availability=new ApplicationAvailabilityBean();
        availability.onApplicationEvent(new AvailabilityChangeEvent<>(this,LivenessState.CORRECT));
        availability.onApplicationEvent(new AvailabilityChangeEvent<>(this,ReadinessState.ACCEPTING_TRAFFIC));
        mvc=MockMvcBuilders.standaloneSetup(new HealthController(availability,probe)).build();
    }
    @Test void livenessDoesNotBorrowDatabaseConnections() throws Exception {
        failing=true;mvc.perform(get("/api/health/liveness")).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("UP"));assertEquals(0,borrowed.get());
    }
    @Test void readinessValidatesAndClosesBorrowedConnection() throws Exception {
        mvc.perform(get("/api/health/readiness")).andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200)).andExpect(jsonPath("$.data.status").value("UP"));assertEquals(1,closed.get());
    }
    @Test void databaseFailureReturns503WithoutDetails() throws Exception {
        failing=true;String body=mvc.perform(get("/api/health/readiness")).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value(503)).andExpect(jsonPath("$.data.status").value("DOWN")).andReturn().getResponse().getContentAsString();
        assertFalse(body.contains("secret"));assertFalse(body.contains("jdbc"));assertFalse(body.contains("stack"));assertFalse(body.contains("components"));
    }
    @Test void invalidConnectionReturnsDownAndStillCloses() throws Exception {valid=false;assertFalse(probe.isReady());assertEquals(1,closed.get());}
    @Test void refusingTrafficReturns503WithoutDatabasePressure() throws Exception {
        availability.onApplicationEvent(new AvailabilityChangeEvent<>(this,ReadinessState.REFUSING_TRAFFIC));
        mvc.perform(get("/api/health/readiness")).andExpect(status().isServiceUnavailable());assertEquals(0,borrowed.get());
    }
    @Test void brokenLivenessIsDistinctFromDatabaseReadiness() throws Exception {
        availability.onApplicationEvent(new AvailabilityChangeEvent<>(this,LivenessState.BROKEN));
        mvc.perform(get("/api/health/liveness")).andExpect(status().isServiceUnavailable());assertEquals(0,borrowed.get());
    }
    @Test void startupRejectsDatabaseFailureWithSafeDiagnostic() {
        failing=true;var error=assertThrows(IllegalStateException.class,()->new DatabaseStartupCheck(probe).run(new DefaultApplicationArguments()));
        assertTrue(error.getMessage().contains("数据库连接检查失败"));assertFalse(error.getMessage().contains("secret"));assertNull(error.getCause());
    }
    @Test void startupPassesWhenDatabaseIsValid() {assertDoesNotThrow(()->new DatabaseStartupCheck(probe).run(new DefaultApplicationArguments()));}
    @Test void actualHikariPoolIsReusedAcrossChecks() {
        var config=new com.zaxxer.hikari.HikariConfig();config.setJdbcUrl("jdbc:h2:mem:m1_health_pool");config.setUsername("sa");config.setPassword("");config.setMaximumPoolSize(1);config.setMinimumIdle(0);
        try(var pool=new com.zaxxer.hikari.HikariDataSource(config)) {
            var check=new DatabaseHealthProbe(pool);assertTrue(check.isReady());assertTrue(check.isReady());
            assertEquals(1,pool.getHikariPoolMXBean().getTotalConnections());assertEquals(0,pool.getHikariPoolMXBean().getActiveConnections());
        }
    }
}
