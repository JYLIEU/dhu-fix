package com.dhu.fix.modules.dispatch.service;

import com.dhu.fix.common.exception.BusinessException;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 工单调度分布式锁（Redisson）。
 *
 * <p>职责边界：</p>
 * <ul>
 *   <li>锁在数据库事务<b>外</b>获取，事务提交后才释放，避免「锁已释放但数据未提交」的窗口期；</li>
 *   <li>使用 Redisson {@link RLock} 的可重入、所有权校验与看门狗续期，
 *       业务执行时间超过租期时锁会被自动延长，不会中途失效；</li>
 *   <li>Redis 不可用时<b>拒绝服务</b>（503），不降级为无锁派单；</li>
 *   <li>数据库行锁与 version 条件更新仍然保留，作为最终一致性兜底。</li>
 * </ul>
 *
 * <p>默认关闭：当前项目按单机部署，不要求 Redis；并发安全由 MySQL 行锁与 version 条件更新保证。
 * 多实例部署时才开启 {@code dhu-fix.dispatch.redis-lock.enabled} 并配置 spring.data.redis.*。</p>
 */
@Service
public class OrderLockService {

    private static final Logger log = LoggerFactory.getLogger(OrderLockService.class);

    /** 抢锁最长等待时间，超时即认为存在并发派单。 */
    private static final long WAIT_MILLIS = 3000L;

    private final ObjectProvider<RedissonClient> redissonClientProvider;
    private final boolean enabled;

    public OrderLockService(ObjectProvider<RedissonClient> redissonClientProvider,
                            @Value("${dhu-fix.dispatch.redis-lock.enabled:false}") boolean enabled) {
        this.redissonClientProvider = redissonClientProvider;
        this.enabled = enabled;
        if (!enabled) {
            log.info("工单调度分布式锁未启用，按单机模式运行，并发安全由数据库行锁与 version 条件更新保证");
        }
    }

    public <T> T executeWithLock(long orderId, Supplier<T> action) {
        if (!enabled) {
            return action.get();
        }
        RedissonClient client = redissonClientProvider.getIfAvailable();
        if (client == null) {
            throw new BusinessException(503, "调度锁服务未配置，暂停派单");
        }

        String key = "lock:order:" + orderId;
        RLock lock = client.getLock(key);
        boolean acquired;
        try {
            // 不指定 leaseTime，交由 Redisson 看门狗自动续期
            acquired = lock.tryLock(WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(503, "获取调度锁被中断，暂停派单");
        } catch (RedisException ex) {
            throw new BusinessException(503, "调度锁服务不可用，暂停派单");
        }

        if (!acquired) {
            throw new BusinessException(409, "工单正在由其他请求派单，请稍后重试");
        }

        try {
            return action.get();
        } finally {
            releaseQuietly(lock, key);
        }
    }

    private void releaseQuietly(RLock lock, String key) {
        try {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        } catch (RedisException ex) {
            // 释放失败不覆盖业务异常，等看门狗停止续期后锁自然过期
            log.warn("释放工单调度锁失败，等待自动过期: key={}", key, ex);
        }
    }
}
