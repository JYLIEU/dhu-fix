package com.dhu.fix.modules.stub;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.Instant;

/**
 * M4 集成测试统一支撑配置：仅由 M4 测试类通过 @Import 显式引入，绝不扫描激活，避免污染 M3 测试。
 */
@TestConfiguration
public class M4TestSupportConfig {

    private static final String MYSQL_URL_TEMPLATE =
            "jdbc:mysql://127.0.0.1:%d/dhu_fix_m4_test?connectionTimeZone=UTC"
                    + "&sslMode=DISABLED&allowPublicKeyRetrieval=true";

    private static int resolveMysqlPort(Environment env) {
        String raw = env.getProperty("M4_MYSQL_PORT");
        if (!StringUtils.hasText(raw)) {
            raw = System.getenv("M4_MYSQL_PORT");
        }
        if (!StringUtils.hasText(raw)) {
            return 3306;
        }
        int port;
        try {
            port = Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalStateException("Invalid M4_MYSQL_PORT: " + raw, ex);
        }
        if (port < 1024 || port > 65535) {
            throw new IllegalStateException("M4_MYSQL_PORT must be between 1024 and 65535: " + port);
        }
        return port;
    }

    @Bean
    public static BeanFactoryPostProcessor m4DataSourceConfigurationGuard(Environment env) {
        return factory -> {
            String url = env.getRequiredProperty("spring.datasource.url");
            String poolUrl = env.getProperty("spring.datasource.hikari.jdbc-url", url);
            if (env.acceptsProfiles(Profiles.of("mysql-m4"))) {
                int port = resolveMysqlPort(env);
                String expectedUrl = MYSQL_URL_TEMPLATE.formatted(port);
                if (!expectedUrl.equals(url) || !expectedUrl.equals(poolUrl)) {
                    throw new IllegalStateException("M4 MySQL tests require 127.0.0.1:" + port + "/dhu_fix_m4_test");
                }
                if (!StringUtils.hasText(System.getenv("M4_MYSQL_USERNAME"))
                        || !StringUtils.hasLength(System.getenv("M4_MYSQL_PASSWORD"))) {
                    throw new IllegalStateException("Set M4_MYSQL_USERNAME and M4_MYSQL_PASSWORD");
                }
            } else if (!url.startsWith("jdbc:h2:mem:") || !poolUrl.startsWith("jdbc:h2:mem:")) {
                throw new IllegalStateException("Default M4 tests require an in-memory H2 database");
            }
        };
    }

    @Bean
    public InitializingBean m4TestDatabaseInitializer(DataSource dataSource, Environment env) {
        return () -> {
            if (env.acceptsProfiles(Profiles.of("mysql-m4"))) {
                try (Connection connection = dataSource.getConnection()) {
                    var metadata = connection.getMetaData();
                    if (!"dhu_fix_m4_test".equals(connection.getCatalog())
                            || !"MySQL".equals(metadata.getDatabaseProductName())
                            || metadata.getDatabaseMajorVersion() != 8) {
                        throw new IllegalStateException("M4 tests require MySQL 8 and schema dhu_fix_m4_test");
                    }
                }
            } else {
                ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
                populator.addScript(new ClassPathResource("schema-m4-h2.sql"));
                populator.execute(dataSource);
            }
        };
    }

    @Bean
    @Primary
    public MutableTestClock mutableTestClock() {
        return new MutableTestClock(Instant.parse("2026-12-10T08:00:00Z"));
    }

    @Bean
    @Primary
    public TestIdentityStub testIdentityStub() {
        return new TestIdentityStub();
    }

    @Bean
    @Primary
    public InMemoryWorkOrderStub inMemoryWorkOrderStub(MutableTestClock clock, TestIdentityStub identityStub) {
        return new InMemoryWorkOrderStub(clock, identityStub);
    }

    @Bean
    @Primary
    public InMemoryUrgeRateLimitStub inMemoryUrgeRateLimitStub(MutableTestClock clock) {
        return new InMemoryUrgeRateLimitStub(clock);
    }
}
