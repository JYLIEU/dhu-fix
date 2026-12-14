package com.dhu.fix.modules.analytics.vo;

import java.math.BigDecimal;
import java.util.List;

public record OverviewStatisticsVO(
        long totalOrders,
        long completedOrders,
        long validOrders,
        BigDecimal completionRate,
        BigDecimal autoDispatchSuccessRate,
        Double avgAcceptMinutes,
        Double avgRepairMinutes,
        BigDecimal slaComplianceRate,
        long slaEvaluatedPhaseCount,
        long slaFinishedPhaseCount,
        BigDecimal reworkRate,
        Double avgSatisfactionStar,
        long evaluationCount,
        BigDecimal totalMaterialCost,
        List<FaultCategoryStatVO> faultCategoryDistribution,
        long pendingOrders,
        long processingOrders,
        long toAcceptOrders,
        long reworkOrders,
        long cancelledOrders,
        long rejectedOrders,
        List<OrderStatusStatVO> statusDistribution
) {
}
