package com.dhu.fix.common.ratelimit;

import com.dhu.fix.common.exception.BusinessException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 基于 JVM 内存的滑动窗口限流切面。
 *
 * 每个限流 key 的状态通过 ConcurrentHashMap.compute 原子更新；
 * 同一 key 的并发请求不会同时越过 maxCount。不同 key 相互独立。
 * 该实现仅保证单个应用实例内的限流，不提供多实例间协调能力。
 */
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RateLimitAspect {

    private static final Logger log = LoggerFactory.getLogger(RateLimitAspect.class);
    private static final int CLEANUP_INTERVAL = 256;

    private final Clock clock;
    private final Map<String, WindowState> windows = new ConcurrentHashMap<>();
    private final AtomicLong operations = new AtomicLong();

    public RateLimitAspect(Clock clock) {
        this.clock = clock;
    }

    @Around("@annotation(rateLimit)")
    public Object enforce(ProceedingJoinPoint joinPoint, RateLimit rateLimit) throws Throwable {
        try {
            Object[] args = joinPoint.getArgs();
            String key = buildKey(joinPoint, rateLimit, args);
            long windowSeconds = numericArgument(args, rateLimit.windowSecondsParameterIndex(), "windowSeconds");
            int maxCount = Math.toIntExact(
                    numericArgument(args, rateLimit.maxCountParameterIndex(), "maxCount"));
            if (windowSeconds <= 0 || maxCount <= 0) {
                throw new IllegalArgumentException("Rate limit window and maxCount must be positive");
            }

            Instant now = clock.instant();
            Instant cutoff = now.minus(Duration.ofSeconds(windowSeconds));
            windows.compute(key, (ignored, current) -> {
                WindowState state = current == null ? new WindowState() : current;
                // Use a conservative per-key retention window for periodic cleanup.
                state.retentionSeconds = Math.max(state.retentionSeconds, windowSeconds);
                state.removeExpired(cutoff);
                if (state.timestamps.size() >= maxCount) {
                    throw new BusinessException(429, rateLimit.message());
                }
                state.timestamps.addLast(now);
                return state;
            });

            cleanupOccasionally(now);
        } catch (BusinessException expected) {
            throw expected;
        } catch (RuntimeException limiterFailure) {
            log.error("RATE_LIMITER_UNAVAILABLE method={}", joinPoint.getSignature().toShortString(),
                    limiterFailure);
            throw new BusinessException(503, "限流服务暂不可用，请稍后重试");
        }

        return joinPoint.proceed();
    }

    private String buildKey(ProceedingJoinPoint joinPoint, RateLimit annotation, Object[] args) {
        int[] indexes = annotation.keyParameterIndexes();
        if (indexes.length == 0) {
            throw new IllegalArgumentException("Rate limit key must contain at least one argument");
        }
        StringBuilder key = new StringBuilder(joinPoint.getSignature().toLongString());
        for (int index : indexes) {
            if (index < 0 || index >= args.length || args[index] == null) {
                throw new IllegalArgumentException("Invalid rate limit key parameter index: " + index);
            }
            key.append('|').append(args[index]);
        }
        return key.toString();
    }

    private long numericArgument(Object[] args, int index, String name) {
        if (index < 0 || index >= args.length || !(args[index] instanceof Number number)) {
            throw new IllegalArgumentException("Rate limit " + name + " argument is missing or non-numeric");
        }
        return number.longValue();
    }

    private void cleanupOccasionally(Instant now) {
        if (operations.incrementAndGet() % CLEANUP_INTERVAL != 0) {
            return;
        }
        windows.forEach((key, ignored) -> windows.computeIfPresent(key, (unused, state) -> {
            // Cleanup must use this key's window, not the triggering request's time
            // as an expiry cutoff; otherwise every live quota would be reset.
            state.removeExpired(now.minusSeconds(state.retentionSeconds));
            return state.timestamps.isEmpty() ? null : state;
        }));
    }

    private static final class WindowState {
        private final ArrayDeque<Instant> timestamps = new ArrayDeque<>();
        private long retentionSeconds;

        private void removeExpired(Instant cutoff) {
            while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
                timestamps.removeFirst();
            }
        }
    }
}
