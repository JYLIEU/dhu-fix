package com.dhu.fix.modules.analytics.vo;

public record OverviewBaseRawVO(
        long totalOrders,
        long completedOrders,
        long validOrders,
        long pendingOrders,
        long processingOrders,
        long toAcceptOrders,
        long reworkOrders,
        long cancelledOrders,
        long rejectedOrders,
        long acceptedOrderCount,
        long reworkOrderCount,
        Double avgSatisfactionStar,
        long evaluationCount
) {
}
