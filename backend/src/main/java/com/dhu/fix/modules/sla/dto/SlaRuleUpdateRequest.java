package com.dhu.fix.modules.sla.dto;

import com.dhu.fix.modules.audit.annotation.AuditSummaryProvider;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.io.IOException;

public record SlaRuleUpdateRequest(
        @NotBlank
        @Pattern(regexp = "URGENT|HIGH|NORMAL", message = "优先级必须为 URGENT/HIGH/NORMAL")
        String priority,

        @NotNull @Min(value = 1, message = "接单时限至少 1 分钟")
        @JsonDeserialize(using = StrictMinutes.class)
        Integer acceptMinutes,

        @NotNull @Min(value = 1, message = "维修时限至少 1 分钟")
        @JsonDeserialize(using = StrictMinutes.class)
        Integer repairMinutes
) implements AuditSummaryProvider {

    public static class StrictMinutes extends JsonDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Integer.class, "Expected integer minutes");
            }
            return parser.getIntValue();
        }
    }

    @Override
    public String toAuditSummary() {
        return "priority=" + priority + ", acceptMinutes=" + acceptMinutes + ", repairMinutes=" + repairMinutes;
    }
}
