package com.dhu.fix.modules.inventory.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 退库命令。quantity 为本次退库数量，不得超过领用未退数量。
 */
public record MaterialReturnDTO(
        @NotNull Long materialId,
        @NotNull @DecimalMin(value = "0.01") BigDecimal quantity,
        @NotBlank @Size(max = 128) String operationKey,
        @Size(max = 500) String reason
) {
}
