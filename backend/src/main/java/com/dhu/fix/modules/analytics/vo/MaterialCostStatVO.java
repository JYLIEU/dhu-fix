package com.dhu.fix.modules.analytics.vo;

import java.math.BigDecimal;

public record MaterialCostStatVO(
        long materialId,
        String sku,
        String materialName,
        String unit,
        BigDecimal netQuantity,
        BigDecimal netCost
) {
}
