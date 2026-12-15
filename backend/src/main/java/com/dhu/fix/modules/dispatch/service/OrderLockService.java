package com.dhu.fix.modules.dispatch.service;

import com.dhu.fix.common.exception.BusinessException;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DeadlockLoserDataAccessException;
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
    private final int maxDeadlockRetries;
    private final long backoffMillis;

    public OrderLockService(ObjectProvider<RedissonClient> redissonClientProvider,
                            @Value("${dhu-fix.dispatch.redis-lock.enabled:false}") boolean enabled,
                            @Value("${dhu-fix.dispatch.deadlock-retry.max-attempts:3}") int maxDeadlockRetries,
                            @Value("${dhu-fix.dispatch.deadlock-retry.backoff-millis:50}") long backoffMillis) {
        this.redissonClientProvider = redissonClientProvider;
        this.enabled = enabled;
        this.maxDeadlockRetries = maxDeadlockRetries;
        this.backoffMillis = backoffMillis;
        if (!enabled) {
            log.info("工单调度分布式锁未启用，按单机模式运行，并发安全由数据库行锁与 version 条件更新保证");
        }
    }

    public <T> T executeWithLock(long orderId, Supplier<T> action) {
        if (!enabled) {
            return executeWithDeadlockRetry(orderId, action);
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
            return executeWithDeadlockRetry(orderId, action);
        } finally {
            releaseQuietly(lock, key);
        }
    }

    /**
     * 对派单动作做数据库死锁重试。
     *
     * <p>跨工单并发派单时，「失败候选人的 FOR UPDATE 行锁持有至事务提交」叠加
     * 「不同工单策略给出的候选人首选顺序差异」，会形成 worker_profile 行锁交叉等待，
     * InnoDB 死锁检测会整体回滚其中一个事务并抛出 DeadlockLoserDataAccessException
     * （客户端错误码 1213），派单接口随之表现为间歇性 500。</p>
     *
     * <p>受害者事务已被数据库干净回滚（容量等字段无半提交状态），整体重试是安全的：
     * 重试在新事务中重新读取工单状态并复验版本（lockOrder + requireVersion），
     * 状态机守卫与容量校验全部重新生效；版本若已被另一事务变更，则重试自然转化为
     * 409 版本冲突由前端处理，不会出现「重试穿透状态机」。重试次数有限并带退避，
     * 耗尽后原样抛出（仅极端并发下发生）。</p>
     */
    private <T> T executeWithDeadlockRetry(long orderId, Supplier<T> action) {
        for (int attempt = 1; ; attempt++) {
            try {
                return action.get();
            } catch (DeadlockLoserDataAccessException ex) {
                if (attempt >= maxDeadlockRetries) {
                    throw ex;
                }
                log.warn("派单遭遇数据库死锁，准备整体重试: orderId={}, attempt={}/{}",
                        orderId, attempt, maxDeadlockRetries, ex);
                try {
                    Thread.sleep(backoffMillis * attempt);
                } catch (InterruptedException ex2) {
                    Thread.currentThread().interrupt();
                    throw new BusinessException(503, "派单死锁重试被中断");
                }
            }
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
