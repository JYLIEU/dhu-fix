package com.dhu.fix.modules.audit.vo;

import java.util.List;

public record PerformanceDashboardVO(
        long slowThresholdMs,
        PerformanceSummaryVO summary,
        List<ActionPerformanceStatVO> actionStats,
        List<PerformanceTrendPointVO> dailyTrends,
        List<OperationLogVO> slowOperations
) {
}
