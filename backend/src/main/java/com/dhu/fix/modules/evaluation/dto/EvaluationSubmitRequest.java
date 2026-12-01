package com.dhu.fix.modules.evaluation.dto;

import com.dhu.fix.modules.audit.annotation.AuditSummaryProvider;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record EvaluationSubmitRequest(
        @NotNull @Min(1) @Max(5) Integer speedScore,
        @NotNull @Min(1) @Max(5) Integer attitudeScore,
        @NotNull @Min(1) @Max(5) Integer qualityScore,
        @Size(max = 1000, message = "评价内容不能超过 1000 字符") String content
) implements AuditSummaryProvider {

    @Override
    public String toAuditSummary() {
        return "speed=" + speedScore + ", attitude=" + attitudeScore + ", quality=" + qualityScore;
    }
}
