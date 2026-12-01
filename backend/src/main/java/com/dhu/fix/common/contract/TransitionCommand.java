package com.dhu.fix.common.contract;

/**
 * 工单状态转换命令，由 M3/M4 提交给 M2 的统一状态服务执行。
 */
public record TransitionCommand(
        long orderId,
        long expectedVersion,
        OrderAction action,
        Long targetWorkerId,
        String reason
) {
}
