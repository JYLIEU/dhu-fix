package com.dhu.fix.modules.audit.vo;

public record PerformanceSummaryVO(
        long totalCount,
        long successCount,
        long failedCount,
        long rolledBackCount,
        Double failureRatePercent,
        Double avgDurationMs,
        Long maxDurationMs,
        long slowCount
) {
}
