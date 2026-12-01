package com.dhu.fix.modules.sla.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

/**
 * M4 全局 UTC 时钟与定时调度配置。
 * 时钟 Bean 可在测试中被 @Primary Clock 覆盖；调度开关可通过 dhu-fix.m4.scheduling.enabled=false 关闭。
 */
@Configuration
public class M4ClockAndSchedulingConfig {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock systemUtcClock() {
        return Clock.systemUTC();
    }

    @Configuration
    @EnableScheduling
    @ConditionalOnProperty(prefix = "dhu-fix.m4.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
    static class SchedulingConfiguration {
    }
}
