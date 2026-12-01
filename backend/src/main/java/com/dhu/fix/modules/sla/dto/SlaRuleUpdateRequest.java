package com.dhu.fix.modules.sla.dto;

import com.dhu.fix.modules.audit.annotation.AuditSummaryProvider;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record SlaRuleUpdateRequest(
        @NotBlank
        @Pattern(regexp = "URGENT|HIGH|NORMAL", message = "优先级必须为 URGENT/HIGH/NORMAL")
        String priority,

        @NotNull @Min(value = 1, message = "接单时限至少 1 分钟")
        Integer acceptMinutes,

        @NotNull @Min(value = 1, message = "维修时限至少 1 分钟")
        Integer repairMinutes
) implements AuditSummaryProvider {

    @Override
    public String toAuditSummary() {
        return "priority=" + priority + ", acceptMinutes=" + acceptMinutes + ", repairMinutes=" + repairMinutes;
    }
}
