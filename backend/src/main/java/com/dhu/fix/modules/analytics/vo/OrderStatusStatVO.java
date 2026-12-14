package com.dhu.fix.modules.analytics.vo;

import java.math.BigDecimal;

public record OrderStatusStatVO(
        String status,
        long orderCount,
        BigDecimal ratioPercent
) {
}
