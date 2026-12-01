package com.dhu.fix.modules.audit.dto;

import java.time.Instant;

public record OperationLogQuery(
        Long actorUserId,
        String action,
        String outcome,
        String traceId,
        Instant startTime,
        Instant endTime,
        Integer page,
        Integer size
) {
}
