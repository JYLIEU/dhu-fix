package com.dhu.fix.modules.analytics.vo;

public record OverviewBaseRawVO(
        long totalOrders,
        long completedOrders,
        long validOrders,
        long acceptedOrderCount,
        long reworkOrderCount,
        Double avgSatisfactionStar,
        long evaluationCount
) {
}
