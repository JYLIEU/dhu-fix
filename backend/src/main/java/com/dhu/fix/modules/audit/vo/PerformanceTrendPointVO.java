package com.dhu.fix.modules.audit.vo;

public record PerformanceTrendPointVO(
        String timeBucket,
        long totalCount,
        long failedOrRolledBackCount,
        Double avgDurationMs,
        long slowCount
) {
}
