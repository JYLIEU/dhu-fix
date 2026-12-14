package com.dhu.fix.modules.analytics.dto;

import java.time.Instant;
import java.util.List;

public record StatisticsQuery(
        Instant startTimeUtc,
        Instant endTimeUtc,
        Long campusId,
        Long categoryId,
        String granularity,
        boolean allCampusAccess,
        List<Long> allowedCampusIds
) {
}
