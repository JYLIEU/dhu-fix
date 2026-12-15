package com.dhu.fix.modules.sla.vo;

import com.dhu.fix.modules.sla.entity.SlaEvent;

import java.time.Instant;

public record SlaEventVO(
        long id,
        long orderId,
        int repairRound,
        String eventKey,
        long phaseVersion,
        String eventType,
        String status,
        int retryCount,
        Instant nextRetryAt,
        String lastError,
        Instant deadline,
        Instant detectedAt,
        Instant updatedAt,
        String orderNo,
        String orderTitle
) {
    public static SlaEventVO from(SlaEvent e) {
        return new SlaEventVO(
                e.getId(),
                e.getOrderId(),
                e.getRepairRound(),
                e.getEventKey(),
                e.getPhaseVersion(),
                e.getEventType(),
                e.getStatus(),
                e.getRetryCount() == null ? 0 : e.getRetryCount(),
                e.getNextRetryAt(),
                e.getLastError(),
                e.getDeadline(),
                e.getDetectedAt(),
                e.getUpdatedAt(),
                e.getOrderNo(),
                e.getOrderTitle()
        );
    }
}
