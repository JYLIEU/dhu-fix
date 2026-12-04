package com.dhu.fix.modules.dispatch.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * M2 全局 UTC 时钟。与 M4 的同名 Bean 互斥（@ConditionalOnMissingBean），
 * 测试中可用 @Primary Clock 覆盖，保证 SLA 计算与容量时间戳可被精确控制。
 */
@Configuration
public class M2ClockConfig {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock m2SystemUtcClock() {
        return Clock.systemUTC();
    }
}
