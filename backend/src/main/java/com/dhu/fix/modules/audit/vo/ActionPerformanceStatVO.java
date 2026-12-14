package com.dhu.fix.modules.audit.vo;

public record ActionPerformanceStatVO(
        String action,
        long totalCount,
        long successCount,
        long failedOrRolledBackCount,
        Double failureRatePercent,
        Double avgDurationMs,
        Long maxDurationMs,
        long slowCount
) {
}
