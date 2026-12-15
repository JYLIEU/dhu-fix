package com.dhu.fix.modules.evaluation.vo;

import com.dhu.fix.modules.maintenance.contracts.RepairRecordView;

import java.time.Instant;

public record QualityRepairRecordVO(
        long recordId,
        int repairRound,
        long workerId,
        String progress,
        String diagnosis,
        String measures,
        Instant startedAt,
        Instant finishedAt,
        String workerName
) {
    public static QualityRepairRecordVO from(RepairRecordView record, String workerName) {
        return new QualityRepairRecordVO(record.recordId(), record.repairRound(), record.workerId(),
                record.progress(), record.diagnosis(), record.measures(), record.startedAt(),
                record.finishedAt(), workerName);
    }
}
