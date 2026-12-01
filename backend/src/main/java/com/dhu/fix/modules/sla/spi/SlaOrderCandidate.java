package com.dhu.fix.modules.sla.spi;

import java.time.Instant;

/**
 * SLA 监控候选工单快照。
 */
public record SlaOrderCandidate(
        long orderId,
        long campusId,
        Long reporterId,
        Long workerId,
        String status,
        int repairRound,
        long version,
        Instant phaseStartedAt,
        Instant deadline
) {
}
