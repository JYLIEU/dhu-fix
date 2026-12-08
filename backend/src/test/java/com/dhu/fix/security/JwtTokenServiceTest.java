package com.dhu.fix.security;

import org.junit.jupiter.api.Test;
import java.time.Clock;
import static org.junit.jupiter.api.Assertions.assertEquals;

class JwtTokenServiceTest {
    @Test
    void tokenCarriesUserAndAuthVersion() {
        JwtTokenService service = new JwtTokenService("01234567890123456789012345678901", "dhu-fix", 900, Clock.systemUTC());
        var claims = service.parse(service.issue(12L, 7L));
        assertEquals("12", claims.getSubject());
        assertEquals(7, claims.get("auth_version", Number.class).intValue());
    }
}
