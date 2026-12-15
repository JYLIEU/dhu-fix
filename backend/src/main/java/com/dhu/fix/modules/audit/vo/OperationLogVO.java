package com.dhu.fix.modules.audit.vo;

import com.dhu.fix.modules.audit.entity.OperationLogEntity;

import java.time.Instant;

public record OperationLogVO(
        long id,
        Long actorUserId,
        String action,
        String targetType,
        String targetId,
        String outcome,
        long durationMs,
        String traceId,
        String errorType,
        String summary,
        Instant occurredAt,
        String actorName,
        String targetName
) {
    public OperationLogVO(long id, Long actorUserId, String action, String targetType, String targetId,
                          String outcome, long durationMs, String traceId, String errorType, String summary,
                          Instant occurredAt) {
        this(id, actorUserId, action, targetType, targetId, outcome, durationMs, traceId, errorType, summary,
                occurredAt, null, null);
    }

    public static OperationLogVO from(OperationLogEntity e, String actorName, String targetName) {
        return new OperationLogVO(
                e.getId(),
                e.getActorUserId(),
                e.getAction(),
                e.getTargetType(),
                e.getTargetId(),
                e.getOutcome(),
                e.getDurationMs() == null ? 0L : e.getDurationMs(),
                e.getTraceId(),
                e.getErrorType(),
                e.getSummary(),
                e.getOccurredAt(),
                actorName,
                targetName
        );
    }
}
