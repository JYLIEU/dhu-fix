package com.dhu.fix.modules.sla.dto;

public record SlaEventQuery(
        Long orderId,
        String eventType,
        String status,
        Long campusId,
        Integer page,
        Integer size
) {
}
