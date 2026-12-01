package com.dhu.fix.modules.notification.spi;

import java.time.Instant;

/**
 * 工单流转视图（供 order_flow 补扫重建通知）。
 */
public record OrderFlowView(
        long id,
        long orderId,
        long version,
        int repairRound,
        String action,
        String fromStatus,
        String toStatus,
        Long actorUserId,
        Long reporterId,
        Long campusId,
        Long oldWorkerId,
        Long newWorkerId,
        Instant occurredAt,
        String reason
) {
}
