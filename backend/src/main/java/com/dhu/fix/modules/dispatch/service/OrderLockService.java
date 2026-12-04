package com.dhu.fix.modules.dispatch.service;

import com.dhu.fix.common.exception.BusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 工单调度分布式锁。锁在数据库事务外获取，避免锁先于事务提交释放。
 * Redis 不可用时返回 503，不降级为无锁派单；数据库行锁与 version 条件更新仍作为最终一致性保障。
 */
@Service
public class OrderLockService {

    private static final Logger log = LoggerFactory.getLogger(OrderLockService.class);
    private static final Duration LOCK_TTL = Duration.ofSeconds(15);
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final boolean enabled;

    public OrderLockService(ObjectProvider<StringRedisTemplate> redisTemplateProvider,
                            @Value("${dhu-fix.dispatch.redis-lock.enabled:true}") boolean enabled) {
        this.redisTemplateProvider = redisTemplateProvider;
        this.enabled = enabled;
    }

    public <T> T executeWithLock(long orderId, Supplier<T> action) {
        if (!enabled) {
            return action.get();
        }
        StringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        if (redisTemplate == null) {
            throw new BusinessException(503, "调度锁服务未配置，暂停派单");
        }
        String key = "lock:order:" + orderId;
        String token = UUID.randomUUID().toString();
        try {
            Boolean acquired = redisTemplate.opsForValue().setIfAbsent(key, token, LOCK_TTL);
            if (!Boolean.TRUE.equals(acquired)) {
                throw new BusinessException(409, "工单正在由其他请求派单，请稍后重试");
            }
        } catch (RedisSystemException ex) {
            throw new BusinessException(503, "调度锁服务不可用，暂停派单");
        }

        try {
            return action.get();
        } finally {
            try {
                redisTemplate.execute(UNLOCK_SCRIPT, List.of(key), token);
            } catch (RedisSystemException ex) {
                log.warn("释放工单调度锁失败，等待TTL自动过期: key={}", key, ex);
            }
        }
    }
}
