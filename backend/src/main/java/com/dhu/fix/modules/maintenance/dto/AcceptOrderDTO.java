package com.dhu.fix.modules.maintenance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * 接单命令。expectedVersion 来自工单快照，防止并发覆盖。
 */
public record AcceptOrderDTO(
        @NotNull @PositiveOrZero Long expectedVersion
) {
}
