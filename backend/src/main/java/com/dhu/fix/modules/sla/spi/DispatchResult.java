package com.dhu.fix.modules.sla.spi;

/**
 * 超时自动重派返回结果。
 * outcome 取值：ASSIGNED / CONFLICT / ALREADY_ACCEPTED / MAX_RETRY_EXCEEDED / NO_CANDIDATE
 */
public record DispatchResult(
        boolean assigned,
        Long workerId,
        Long orderVersion,
        String outcome
) {
}
