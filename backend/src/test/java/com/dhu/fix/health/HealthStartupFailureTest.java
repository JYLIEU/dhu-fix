package com.dhu.fix.health;

import com.dhu.fix.security.JwtTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.Banner;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import java.sql.*;
import static org.junit.jupiter.api.Assertions.*;

class HealthStartupFailureTest {
    @TestConfiguration
    @Import({DatabaseHealthProbe.class,DatabaseStartupCheck.class})
    static class FailedDatabase {
        @Bean javax.sql.DataSource source() {
            return new org.springframework.jdbc.datasource.AbstractDataSource() {
                @Override public Connection getConnection() throws SQLException {throw new SQLException("test-only-sensitive-connection-detail");}
                @Override public Connection getConnection(String u,String p) throws SQLException {return getConnection();}
            };
        }
    }
    @TestConfiguration
    @Import(JwtTokenService.class)
    static class TokenConfiguration {
        @Bean static PropertySourcesPlaceholderConfigurer placeholders(){return new PropertySourcesPlaceholderConfigurer();}
        @Bean java.time.Clock clock(){return java.time.Clock.systemUTC();}
    }
    @Test void databaseFailureActuallyAbortsSpringApplicationRun() {
        var app=new SpringApplication(FailedDatabase.class);app.setWebApplicationType(WebApplicationType.NONE);
        app.setBannerMode(Banner.Mode.OFF);app.setLogStartupInfo(false);app.setRegisterShutdownHook(false);
        var error=assertThrows(IllegalStateException.class,()->app.run());
        assertTrue(error.getMessage().contains("数据库连接检查失败"));assertNull(error.getCause());
    }
    @Test void missingJwtSecretFailsContainerCreation() {
        new ApplicationContextRunner().withUserConfiguration(TokenConfiguration.class)
                .run(c->{assertNotNull(c.getStartupFailure());assertTrue(messages(c.getStartupFailure()).contains("dhu-fix.security.jwt.secret"));});
    }
    @Test void shortJwtSecretFailsContainerWithExplicitReason() {
        new ApplicationContextRunner().withUserConfiguration(TokenConfiguration.class)
                .withPropertyValues("dhu-fix.security.jwt.secret=short")
                .run(c->{assertNotNull(c.getStartupFailure());assertTrue(messages(c.getStartupFailure()).contains("at least 32 characters"));});
    }
    @Test void incompletePoolConfigurationIsNotSilentlyAccepted() {
        assertThrows(IllegalArgumentException.class,()->new com.zaxxer.hikari.HikariDataSource(new com.zaxxer.hikari.HikariConfig()));
    }
    private String messages(Throwable e){StringBuilder b=new StringBuilder();for(Throwable t=e;t!=null;t=t.getCause())b.append(t.getMessage());return b.toString();}
}
