package com.dhu.fix.modules.maintenance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 维修过程登记。progress 取值 INSPECTING/WAITING_MATERIAL/PROCESSING。
 * fileIds 为 M1 已上传文件的 ID，绑定到当前维修轮次。
 */
public record RepairProgressDTO(
        @NotNull @PositiveOrZero Long expectedVersion,
        @Size(max = 20) String progress,
        @Size(max = 500) String diagnosis,
        @Size(max = 4000) String measures,
        List<Long> fileIds
) {
}
