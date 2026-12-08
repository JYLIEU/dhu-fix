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
    private final Clock clock;
    public JwtTokenService(@Value("${dhu-fix.security.jwt.secret}") String secret,
                           @Value("${dhu-fix.security.jwt.issuer:dhu-fix}") String issuer,
                           @Value("${dhu-fix.security.jwt.access-ttl-seconds:900}") long ttlSeconds,
                           Clock clock) {
        if (secret.length() < 32) throw new IllegalArgumentException("JWT secret must be at least 32 characters");
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.issuer = issuer; this.ttlSeconds = ttlSeconds; this.clock = clock;
    }
    public String issue(long userId, long authVersion) {
        Date issued = Date.from(clock.instant());
        return Jwts.builder().issuer(issuer).subject(Long.toString(userId)).claim("auth_version", authVersion)
                .issuedAt(issued).expiration(new Date(issued.getTime() + ttlSeconds * 1000)).signWith(key).compact();
    }
    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).requireIssuer(issuer).build().parseSignedClaims(token).getPayload();
    }
}
