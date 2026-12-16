package com.dhu.fix.modules.system.service;

import com.dhu.fix.common.ratelimit.RateLimit;
import org.springframework.stereotype.Component;

/** Separate method signatures give each dimension its own RateLimitAspect namespace. */
@Component
public class AuthRateLimitGateway {
    @RateLimit(keyParameterIndexes = 0, windowSecondsParameterIndex = 1, maxCountParameterIndex = 2)
    public void loginIp(String ip, long seconds, int max) {}

    @RateLimit(keyParameterIndexes = 0, windowSecondsParameterIndex = 1, maxCountParameterIndex = 2)
    public void loginAccount(String digest, long seconds, int max) {}

    @RateLimit(keyParameterIndexes = 0, windowSecondsParameterIndex = 1, maxCountParameterIndex = 2)
    public void registerIp(String ip, long seconds, int max) {}

    @RateLimit(keyParameterIndexes = 0, windowSecondsParameterIndex = 1, maxCountParameterIndex = 2)
    public void cancelAccount(long userId, long seconds, int max) {}
}
