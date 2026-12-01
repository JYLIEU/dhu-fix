package com.dhu.fix.modules.evaluation.vo;

import com.dhu.fix.modules.evaluation.entity.RepairEvaluation;

import java.time.Instant;

public record EvaluationVO(
        long id,
        long orderId,
        long reporterId,
        long workerId,
        int speedScore,
        int attitudeScore,
        int qualityScore,
        double avgScore,
        String content,
        Instant createdAt
) {
    public static EvaluationVO from(RepairEvaluation e) {
        double avg = Math.round(((e.getSpeedScore() + e.getAttitudeScore() + e.getQualityScore()) / 3.0) * 100.0) / 100.0;
        return new EvaluationVO(
                e.getId(),
                e.getOrderId(),
                e.getReporterId(),
                e.getWorkerId(),
                e.getSpeedScore(),
                e.getAttitudeScore(),
                e.getQualityScore(),
                avg,
                e.getContent(),
                e.getCreatedAt()
        );
    }
}
