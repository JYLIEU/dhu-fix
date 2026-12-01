package com.dhu.fix.modules.notification.spi;

/**
 * M4 催办限流 SPI 端口（对应 M1 @RateLimit Redis 限流能力）。
 * 超频抛出 BusinessException(429, ...)；限流器不可用抛出 BusinessException(503, ...)。
 */
public interface UrgeRateLimitGateway {

    void checkAndConsume(long userId, long orderId, long windowSeconds, int maxCount);
}
