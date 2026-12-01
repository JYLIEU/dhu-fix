package com.dhu.fix.modules.evaluation.dto;

import com.dhu.fix.modules.audit.annotation.AuditSummaryProvider;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record InspectionSubmitRequest(
        @NotNull(message = "expectedVersion 不能为空")
        Long expectedVersion,

        @NotNull(message = "passed 不能为空")
        Boolean passed,

        @Size(max = 500, message = "验收说明不能超过 500 字符")
        String reason
) implements AuditSummaryProvider {

    @Override
    public String toAuditSummary() {
        return "expectedVersion=" + expectedVersion + ", passed=" + passed + ", hasReason=" + (reason != null && !reason.isBlank());
    }
}
