package com.dhu.fix.common.ratelimit;

import com.dhu.fix.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RateLimitAspectTest {

    private static final long WINDOW_SECONDS = 1800L;

    static class MutableClock extends Clock {
        private final AtomicReference<Instant> instant;

        MutableClock(Instant initial) {
            this.instant = new AtomicReference<>(initial);
        }

        void advanceSeconds(long seconds) {
            instant.updateAndGet(value -> value.plusSeconds(seconds));
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return instant.get(); }
    }

    static class Target {
        private final AtomicInteger proceeded = new AtomicInteger();

        @RateLimit(keyParameterIndexes = {0, 1}, windowSecondsParameterIndex = 2,
                maxCountParameterIndex = 3, message = "urge limited")
        public void consume(long userId, long orderId, long windowSeconds, int maxCount) {
            proceeded.incrementAndGet();
        }
    }

    private record Fixture(MutableClock clock, Target target, Target proxy, RateLimitAspect aspect) {}

    private Fixture fixture() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-11T00:00:00Z"));
        Target target = new Target();
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        RateLimitAspect aspect = new RateLimitAspect(clock);
        factory.addAspect(aspect);
        return new Fixture(clock, target, factory.getProxy(), aspect);
    }

    @Test
    void allowsFirstRequestAndRejectsSecondWithinSlidingWindow() {
        Fixture f = fixture();

        f.proxy.consume(7L, 99L, WINDOW_SECONDS, 1);

        assertThatThrownBy(() -> f.proxy.consume(7L, 99L, WINDOW_SECONDS, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(429);
        assertThat(f.target.proceeded).hasValue(1);
    }

    @Test
    void allowsRequestAtExactWindowBoundary() {
        Fixture f = fixture();
        f.proxy.consume(7L, 99L, WINDOW_SECONDS, 1);

        f.clock.advanceSeconds(WINDOW_SECONDS);

        f.proxy.consume(7L, 99L, WINDOW_SECONDS, 1);
        assertThat(f.target.proceeded).hasValue(2);
    }

    @Test
    void isolatesDifferentUsersAndOrders() {
        Fixture f = fixture();

        f.proxy.consume(7L, 99L, WINDOW_SECONDS, 1);
        f.proxy.consume(8L, 99L, WINDOW_SECONDS, 1);
        f.proxy.consume(7L, 100L, WINDOW_SECONDS, 1);

        assertThat(f.target.proceeded).hasValue(3);
    }

    @Test
    void concurrentRequestsForSameKeyCannotExceedLimit() throws Exception {
        Fixture f = fixture();
        int callers = 32;
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        CountDownLatch ready = new CountDownLatch(callers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();

        try {
            for (int i = 0; i < callers; i++) {
                results.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        f.proxy.consume(7L, 99L, WINDOW_SECONDS, 1);
                        return true;
                    } catch (BusinessException rejected) {
                        if (rejected.getCode() != 429) throw rejected;
                        return false;
                    }
                }));
            }
            ready.await();
            start.countDown();

            int accepted = 0;
            for (Future<Boolean> result : results) {
                if (result.get()) accepted++;
            }
            assertThat(accepted).isEqualTo(1);
            assertThat(f.target.proceeded).hasValue(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void supportsSlidingWindowMaximumGreaterThanOne() {
        Fixture f = fixture();

        f.proxy.consume(7L, 99L, 60L, 2);
        f.clock.advanceSeconds(20);
        f.proxy.consume(7L, 99L, 60L, 2);

        assertThatThrownBy(() -> f.proxy.consume(7L, 99L, 60L, 2))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(429);

        f.clock.advanceSeconds(41);
        f.proxy.consume(7L, 99L, 60L, 2);
        assertThat(f.target.proceeded).hasValue(3);
    }

    @Test
    void cleanupAfter256SuccessfulRequestsPreservesAllLiveQuotas() {
        Fixture f = fixture();
        f.proxy.consume(7L, 99L, WINDOW_SECONDS, 1);
        f.clock.advanceSeconds(WINDOW_SECONDS - 1);
        for (long order = 1000; order < 1255; order++) {
            f.proxy.consume(8L, order, WINDOW_SECONDS, 1);
        }

        assertThatThrownBy(() -> f.proxy.consume(7L, 99L, WINDOW_SECONDS, 1))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo(429);
        assertThatThrownBy(() -> f.proxy.consume(8L, 1254L, WINDOW_SECONDS, 1))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo(429);
        assertThat(f.target.proceeded).hasValue(256);

        f.clock.advanceSeconds(1);
        f.proxy.consume(7L, 99L, WINDOW_SECONDS, 1);
        assertThat(f.target.proceeded).hasValue(257);
    }

    @Test
    void cleanupRemovesExpiredKeysButRetainsKeysWithLongerWindows() {
        Fixture f = fixture();
        f.proxy.consume(7L, 99L, 60L, 1);
        f.proxy.consume(7L, 100L, WINDOW_SECONDS, 1);
        f.clock.advanceSeconds(60);
        for (long order = 1000; order < 1254; order++) {
            f.proxy.consume(8L, order, 10L, 1);
        }

        Object states = ReflectionTestUtils.getField(f.aspect, "windows");
        assertThat(states).isInstanceOf(java.util.Map.class);
        assertThat(((java.util.Map<?, ?>) states).size()).isEqualTo(255);
        assertThatThrownBy(() -> f.proxy.consume(7L, 100L, WINDOW_SECONDS, 1))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo(429);
        f.proxy.consume(7L, 99L, 60L, 1);
        assertThat(f.target.proceeded).hasValue(257);
    }

    @Test
    void cleanupPreservesUnexpiredPartOfMultiRequestQuota() {
        Fixture f = fixture();
        f.proxy.consume(7L, 99L, 60L, 2);
        f.clock.advanceSeconds(30);
        f.proxy.consume(7L, 99L, 60L, 2);
        f.clock.advanceSeconds(30);
        for (long order = 1000; order < 1254; order++) {
            f.proxy.consume(8L, order, 60L, 1);
        }

        f.proxy.consume(7L, 99L, 60L, 2);
        assertThatThrownBy(() -> f.proxy.consume(7L, 99L, 60L, 2))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo(429);
        assertThat(f.target.proceeded).hasValue(257);
    }

    @Test
    void invalidLimiterArgumentsFailClosedWith503() {
        Fixture f = fixture();

        assertThatThrownBy(() -> f.proxy.consume(7L, 99L, 0L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(503);
        assertThat(f.target.proceeded).hasValue(0);
    }
}
