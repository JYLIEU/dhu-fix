package com.dhu.fix.modules.analytics.vo;

public record PhaseDurationSlaRawVO(
        long finishedPhaseCount,
        Double avgDurationSeconds,
        long slaEvaluatedCount,
        long compliantPhaseCount
) {
}
