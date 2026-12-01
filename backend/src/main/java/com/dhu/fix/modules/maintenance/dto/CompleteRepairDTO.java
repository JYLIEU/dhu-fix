package com.dhu.fix.modules.maintenance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.List;

/**
 * 提交维修完成命令。必须已完成所有领用结算。
 */
public record CompleteRepairDTO(
        @NotNull @PositiveOrZero Long expectedVersion,
        List<Long> fileIds
) {
}
