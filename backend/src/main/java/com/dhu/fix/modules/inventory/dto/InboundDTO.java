package com.dhu.fix.modules.inventory.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 入库命令。operationKey 由客户端生成，用于幂等控制。
 */
public record InboundDTO(
        @NotNull Long materialId,
        @NotNull @DecimalMin(value = "0.01") BigDecimal quantity,
        @DecimalMin(value = "0.00") BigDecimal unitPrice,
        @NotBlank @Size(max = 128) String operationKey
) {
}
