package com.dhu.fix.modules.dispatch.strategy;

/**
 * 单候选人的评分明细，持久化到 dispatch_record.score_detail 供实验对比与排障。
 */
public record ScoreBreakdown(
        long workerId,
        double distanceScore,
        double loadScore,
        double skillScore,
        double qualityScore,
        double total,
        boolean distanceEstimated
) {
}
