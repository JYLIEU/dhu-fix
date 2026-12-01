package com.dhu.fix.modules.inventory.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 编辑物料基础字段。null 表示不修改；stock_quantity 永远不可通过本接口修改。
 */
public record MaterialUpdateDTO(
        Long categoryId,
        @Size(max = 128) String name,
        @Size(max = 128) String specification,
        @Size(max = 16) String unit,
        @DecimalMin(value = "0.00") BigDecimal unitPrice,
        @DecimalMin(value = "0.00") BigDecimal safeStock,
        @Min(0) @Max(1) Integer status
) {
}
