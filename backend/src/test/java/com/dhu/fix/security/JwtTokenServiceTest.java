package com.dhu.fix.security;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class JwtTokenServiceTest {
    private static final String SECRET = "01234567890123456789012345678901";

    @Test
    void absentTtlPropertyUsesDefaultSigningLifetime() {
        new ApplicationContextRunner().withBean(Clock.class, Clock::systemUTC)
                .withUserConfiguration(JwtTokenService.class)
                .withPropertyValues("dhu-fix.security.jwt.secret=test-only-default-ttl-secret-with-at-least-32-characters")
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    var service = context.getBean(JwtTokenService.class);
                    var claims = service.parse(service.issue(12L, 7L));
                    assertEquals(900, service.getAccessTtlSeconds());
                    assertEquals(900, (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000);
                });
    }

    @Test
    void tokenCarriesUserAndAuthVersion() {
        JwtTokenService service = new JwtTokenService(SECRET, "dhu-fix", 900, Clock.systemUTC());
        var claims = service.parse(service.issue(12L, 7L));
        assertEquals(900, service.getAccessTtlSeconds());
        assertEquals(900, (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000);
        assertEquals("12", claims.getSubject());
        assertEquals(7, claims.get("auth_version", Number.class).intValue());
    }

    @Test
    void configuredPositiveTtlIsPreserved() {
        JwtTokenService service = new JwtTokenService(SECRET, "dhu-fix", 1234, Clock.systemUTC());

        assertEquals(1234, service.getAccessTtlSeconds());
        var claims = service.parse(service.issue(12L, 7L));
        assertEquals(1234, (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000);
    }

    @Test
    void rejectsZeroAndNegativeTtl() {
        assertThrows(IllegalArgumentException.class,
                () -> new JwtTokenService(SECRET, "dhu-fix", 0, Clock.systemUTC()));
        assertThrows(IllegalArgumentException.class,
                () -> new JwtTokenService(SECRET, "dhu-fix", -1, Clock.systemUTC()));
    }

    @Test
    void rejectsTtlWhenSecondsToMillisecondsWouldOverflow() {
        assertThrows(IllegalArgumentException.class,
                () -> new JwtTokenService(SECRET, "dhu-fix", Long.MAX_VALUE, Clock.systemUTC()));
    }

    @Test
    void rejectsTtlWhenCurrentTimePlusLifetimeWouldOverflow() {
        Clock nearMaximumDate = Clock.fixed(
                Instant.ofEpochMilli(Long.MAX_VALUE - 500), ZoneOffset.UTC);

        assertThrows(IllegalArgumentException.class,
                () -> new JwtTokenService(SECRET, "dhu-fix", 1, nearMaximumDate));
    }

    @Test
    void rechecksExpirationOverflowWhenIssuingToken() {
        MutableClock clock = new MutableClock(Long.MAX_VALUE - 2_000);
        JwtTokenService service = new JwtTokenService(SECRET, "dhu-fix", 1, clock);

        // 构造时仍在可表示范围内；模拟运行期间时钟推进到无法安全计算过期时间的位置。
        clock.setMillis(Long.MAX_VALUE - 500);

        assertThrows(IllegalStateException.class, () -> service.issue(12L, 7L));
    }

    @Test
    void invalidTtlPreventsSpringContextStartup() {
        assertContextFailsForTtl("0");
        assertContextFailsForTtl("-1");
        assertContextFailsForTtl(Long.toString(Long.MAX_VALUE));
    }

    private void assertContextFailsForTtl(String ttl) {
        new ApplicationContextRunner().withBean(Clock.class, Clock::systemUTC)
                .withUserConfiguration(JwtTokenService.class)
                .withPropertyValues(
                        "dhu-fix.security.jwt.secret=test-only-default-ttl-secret-with-at-least-32-characters",
                        "dhu-fix.security.jwt.access-ttl-seconds=" + ttl)
                .run(context -> {
                    Throwable startupFailure = context.getStartupFailure();
                    assertNotNull(startupFailure, "Application context should fail for TTL=" + ttl);
                    assertTrue(hasCause(startupFailure, IllegalArgumentException.class),
                            "Startup failure should explain invalid JWT TTL");
                });
    }

    private boolean hasCause(Throwable failure, Class<? extends Throwable> expectedType) {
        Throwable current = failure;
        while (current != null) {
            if (expectedType.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static final class MutableClock extends Clock {
        private final AtomicLong millis;
        private final ZoneId zone;

        private MutableClock(long initialMillis) {
            this(new AtomicLong(initialMillis), ZoneOffset.UTC);
        }

        private MutableClock(AtomicLong millis, ZoneId zone) {
            this.millis = millis;
            this.zone = zone;
        }

        private void setMillis(long value) {
            millis.set(value);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(millis, zone);
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(millis.get());
        }

        @Override
        public long millis() {
            return millis.get();
        }
    }
}
