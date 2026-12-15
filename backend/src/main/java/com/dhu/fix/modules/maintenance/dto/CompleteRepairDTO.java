package com.dhu.fix.modules.maintenance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 提交维修完成命令。必须已完成所有领用结算。
 * diagnosis/measures 为提交时随工单一并落库的维修过程内容，避免维修员先手工"保存过程"。
 */
public record CompleteRepairDTO(
        @NotNull @PositiveOrZero Long expectedVersion,
        List<Long> fileIds,
        @Size(max = 500) String diagnosis,
        @Size(max = 4000) String measures
) {
}
