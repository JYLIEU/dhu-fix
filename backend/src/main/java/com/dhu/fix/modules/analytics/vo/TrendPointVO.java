package com.dhu.fix.modules.analytics.vo;

import java.math.BigDecimal;

public record TrendPointVO(
        String timeBucket,
        long totalCount,
        long validCount,
        long completedCount,
        BigDecimal completionRate
) {
}
