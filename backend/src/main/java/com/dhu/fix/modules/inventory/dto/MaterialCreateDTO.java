package com.dhu.fix.modules.inventory.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 新建物料。库存余额不允许由客户端指定，初始为 0。
 */
public record MaterialCreateDTO(
        @NotBlank @Size(max = 64) String sku,
        @NotNull Long categoryId,
        @NotBlank @Size(max = 128) String name,
        @Size(max = 128) String specification,
        @NotBlank @Size(max = 16) String unit,
        @NotNull @DecimalMin(value = "0.00") BigDecimal unitPrice,
        @NotNull @DecimalMin(value = "0.00") BigDecimal safeStock
) {
}
