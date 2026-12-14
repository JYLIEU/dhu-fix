package com.dhu.fix.modules.system;

import com.dhu.fix.modules.stub.MutableTestClock;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import java.time.Instant;

@TestConfiguration
public class AuthTestTime {
    @Bean @Primary
    MutableTestClock authTestClock() { return new MutableTestClock(Instant.now()); }
}
