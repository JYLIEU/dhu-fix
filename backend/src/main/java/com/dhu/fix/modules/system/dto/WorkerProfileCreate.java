package com.dhu.fix.modules.system.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.*;
import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.databind.*;
import java.io.IOException;

public record WorkerProfileCreate(@NotNull @Positive Long userId,
    @NotNull @Min(0) @JsonDeserialize(using=StrictCapacity.class) Integer capacity,
    @Positive Long baseLocationId) {
    public static class StrictCapacity extends JsonDeserializer<Integer> {
        @Override public Integer deserialize(JsonParser parser,DeserializationContext context) throws IOException {
            if(!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) return context.reportInputMismatch(Integer.class,"capacity必须为整数");
            return parser.getIntValue();
        }
    }
}
