package com.dhu.fix.modules.analytics.vo;

import java.math.BigDecimal;

public record WorkerEfficiencyVO(
        long workerId,
        long workerUserId,
        long finishedRoundCount,
        Double avgAcceptMinutes,
        Double avgRepairMinutes,
        BigDecimal reworkRate,
        Double avgSatisfactionStar,
        long evaluationCount,
        String workerDisplayName
) {
}
