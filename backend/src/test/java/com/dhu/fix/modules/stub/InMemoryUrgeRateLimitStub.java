package com.dhu.fix.modules.stub;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.notification.spi.UrgeRateLimitGateway;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 催办限流测试替身：支持可推进时钟下的 30 分钟冷却与 Redis 503 故障模拟。
 */
public class InMemoryUrgeRateLimitStub implements UrgeRateLimitGateway {

    private final MutableTestClock clock;
    private final Map<String, Instant> lastAllowedAt = new ConcurrentHashMap<>();
    private final AtomicBoolean unavailable = new AtomicBoolean(false);

    public InMemoryUrgeRateLimitStub(MutableTestClock clock) {
        this.clock = clock;
    }

    public void clear() {
        lastAllowedAt.clear();
        unavailable.set(false);
    }

    public void setUnavailable(boolean unavailable) {
        this.unavailable.set(unavailable);
    }

    @Override
    public void checkAndConsume(long userId, long orderId, long windowSeconds, int maxCount) {
        if (unavailable.get()) {
            throw new BusinessException(503, "限流服务暂不可用，请稍后重试");
        }
        String key = userId + ":" + orderId;
        Instant now = clock.instant();
        Instant prev = lastAllowedAt.get(key);
        if (prev != null && now.isBefore(prev.plusSeconds(windowSeconds))) {
            throw new BusinessException(429, "催办过于频繁，请 30 分钟后再试");
        }
        lastAllowedAt.put(key, now);
    }
}
