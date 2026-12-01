package com.dhu.fix.modules.analytics.vo;

import java.math.BigDecimal;

public record FaultCategoryStatVO(
        long categoryId,
        String categoryName,
        long orderCount,
        BigDecimal ratioPercent
) {
}
