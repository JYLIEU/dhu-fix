package com.dhu.fix.modules.notification.service.impl;

import com.dhu.fix.common.ratelimit.RateLimit;
import com.dhu.fix.modules.notification.spi.UrgeRateLimitGateway;
import org.springframework.stereotype.Component;

/**
 * M1 单实例限流适配器。
 * 实际计数由 RateLimitAspect 完成；此组件将现有 M4 SPI 接入生产限流切面。
 */
@Component
public class JvmUrgeRateLimitGateway implements UrgeRateLimitGateway {

    @Override
    @RateLimit(
            keyParameterIndexes = {0, 1},
            windowSecondsParameterIndex = 2,
            maxCountParameterIndex = 3,
            message = "催办过于频繁，请 30 分钟后再试"
    )
    public void checkAndConsume(long userId, long orderId, long windowSeconds, int maxCount) {
        // Intentionally empty: RateLimitAspect atomically checks and consumes the quota.
    }
}
