package com.dhu.fix.modules.inventory.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/**
 * 创建领用单。同一物料重复提交时由服务端合并数量。
 */
public record MaterialRequestCreateDTO(
        @NotNull Long repairRecordId,
        @NotEmpty @Valid List<Detail> details
) {

    public record Detail(
            @NotNull Long materialId,
            @NotNull @DecimalMin(value = "0.01") BigDecimal quantity
    ) {
    }
}
