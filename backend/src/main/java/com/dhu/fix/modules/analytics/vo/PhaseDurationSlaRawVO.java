package com.dhu.fix.modules.analytics.vo;

public record PhaseDurationSlaRawVO(
        long finishedPhaseCount,
        Double avgDurationSeconds,
        long compliantPhaseCount
) {
}
