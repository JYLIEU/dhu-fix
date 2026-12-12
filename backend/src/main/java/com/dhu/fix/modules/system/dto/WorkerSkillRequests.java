package com.dhu.fix.modules.system.dto;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.*;
import java.io.IOException;

public final class WorkerSkillRequests {
    private WorkerSkillRequests() {}
    public record Add(@NotNull @Positive Long categoryId,
                      @NotNull @Min(0) @Max(100) @JsonDeserialize(using=StrictInteger.class) Integer proficiency) {}
    public record Change(@NotNull @Min(0) @Max(100) @JsonDeserialize(using=StrictInteger.class) Integer proficiency) {}
    /** 不改变公共Jackson配置，拒绝将小数或字符串静默转换成熟练度整数。 */
    public static class StrictInteger extends JsonDeserializer<Integer> {
        @Override public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT))
                return context.reportInputMismatch(Integer.class,"proficiency必须为整数");
            return parser.getIntValue();
        }
    }
}
