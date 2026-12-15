package com.dhu.fix.modules.sla.dto;

import jakarta.validation.constraints.Size;

public record SlaEventQuery(
        Long orderId,
        String eventType,
        String status,
        Long campusId,
        Integer page,
        Integer size,
        @Size(max = 255) String keyword
) {
    public SlaEventQuery {
        keyword = keyword == null ? null : keyword.strip();
    }
}
