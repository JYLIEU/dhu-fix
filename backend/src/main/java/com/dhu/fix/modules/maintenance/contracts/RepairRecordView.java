package com.dhu.fix.modules.maintenance.contracts;

import java.time.Instant;

/**
 * 维修记录只读视图，字段与总体方案 9.2 的 RepairRecordView 一致。
 */
public record RepairRecordView(
        long recordId,
        int repairRound,
        long workerId,
        String progress,
        String diagnosis,
        String measures,
        Instant startedAt,
        Instant finishedAt
) {
}
