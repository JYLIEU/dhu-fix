package com.dhu.fix.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Date;

@Service
public class JwtTokenService {
    private final SecretKey key;
    private final String issuer;
    private final long ttlSeconds;
    private final long ttlMillis;
    private final Clock clock;

    public JwtTokenService(@Value("${dhu-fix.security.jwt.secret}") String secret,
                           @Value("${dhu-fix.security.jwt.issuer:dhu-fix}") String issuer,
                           @Value("${dhu-fix.security.jwt.access-ttl-seconds:900}") long ttlSeconds,
                           Clock clock) {
        if (secret.length() < 32) {
            throw new IllegalArgumentException("JWT secret must be at least 32 characters");
        }
        if (ttlSeconds <= 0) {
            throw new IllegalArgumentException("JWT access TTL must be greater than zero");
        }

        this.clock = clock;
        this.ttlSeconds = ttlSeconds;
        try {
            // 不设置未经契约确认的业务最大值；仅拒绝无法安全表示的毫秒期限或过期时间。
            this.ttlMillis = Math.multiplyExact(ttlSeconds, 1_000L);
            Math.addExact(clock.millis(), this.ttlMillis);
        } catch (ArithmeticException invalidTimeRange) {
            throw new IllegalArgumentException(
                    "JWT access TTL exceeds the supported timestamp range", invalidTimeRange);
        }

        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.issuer = issuer;
    }

    public long getAccessTtlSeconds() {
        return ttlSeconds;
    }

    public String issue(long userId, long authVersion) {
        final long issuedAtMillis;
        final long expirationAtMillis;
        try {
            issuedAtMillis = clock.millis();
            expirationAtMillis = Math.addExact(issuedAtMillis, ttlMillis);
        } catch (ArithmeticException invalidTimeRange) {
            throw new IllegalStateException(
                    "JWT expiration timestamp exceeds the supported range", invalidTimeRange);
        }

        Date issued = new Date(issuedAtMillis);
        Date expiration = new Date(expirationAtMillis);
        return Jwts.builder().issuer(issuer).subject(Long.toString(userId)).claim("auth_version", authVersion)
                .issuedAt(issued).expiration(expiration).signWith(key).compact();
    }

    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).requireIssuer(issuer).build().parseSignedClaims(token).getPayload();
    }
}
