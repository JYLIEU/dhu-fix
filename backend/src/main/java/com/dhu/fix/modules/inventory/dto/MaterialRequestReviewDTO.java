package com.dhu.fix.modules.inventory.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 领用单审批：仅许可，不扣库存。
 */
public record MaterialRequestReviewDTO(
        @NotNull Boolean approved,
        @Size(max = 500) String reason
) {
}
