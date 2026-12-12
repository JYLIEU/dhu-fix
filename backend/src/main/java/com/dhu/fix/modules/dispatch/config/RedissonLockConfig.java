package com.dhu.fix.modules.dispatch.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Redisson 客户端配置。
 *
 * <p>仅在 {@code dhu-fix.dispatch.redis-lock.enabled=true} 时创建客户端：
 * 本地开发或单测关闭分布式锁时不会尝试连接 Redis，也不会因缺少 Redis 导致应用启动失败。</p>
 *
 * <p>连接参数复用 {@code spring.data.redis.*}，与 Spring Data Redis 保持同一份配置，
 * 避免出现两套地址不一致的问题。</p>
 */
@Configuration
@ConditionalOnProperty(name = "dhu-fix.dispatch.redis-lock.enabled", havingValue = "true")
public class RedissonLockConfig {

    @Bean(destroyMethod = "shutdown")
    public RedissonClient redissonClient(
            @Value("${spring.data.redis.host:localhost}") String host,
            @Value("${spring.data.redis.port:6379}") int port,
            @Value("${spring.data.redis.password:}") String password,
            @Value("${spring.data.redis.database:0}") int database) {
        Config config = new Config();
        SingleServerConfig server = config.useSingleServer()
                .setAddress("redis://" + host + ":" + port)
                .setDatabase(database)
                .setTimeout(3000)
                .setConnectTimeout(3000)
                .setRetryAttempts(1);
        if (password != null && !password.isBlank()) {
            server.setPassword(password);
        }
        return Redisson.create(config);
    }
}
