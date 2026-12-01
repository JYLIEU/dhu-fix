package com.dhu.fix.modules.evaluation.vo;

import com.dhu.fix.modules.evaluation.entity.RepairAcceptance;

import java.time.Instant;

public record AcceptanceRecordVO(
        long id,
        long orderId,
        int repairRound,
        long reporterId,
        boolean passed,
        String reason,
        Instant createdAt
) {
    public static AcceptanceRecordVO from(RepairAcceptance e) {
        return new AcceptanceRecordVO(
                e.getId(),
                e.getOrderId(),
                e.getRepairRound(),
                e.getReporterId(),
                Boolean.TRUE.equals(e.getPassed()),
                e.getReason(),
                e.getCreatedAt()
        );
    }
}
