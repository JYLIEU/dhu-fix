package com.dhu.fix.modules.system.service;

import com.dhu.fix.modules.audit.entity.OperationLogEntity;
import com.dhu.fix.modules.audit.service.OperationLogWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.UUID;

/** Result-only events for anonymous authentication and nontransactional uploads. */
@Component
public class M1OutcomeAudit {
    private static final Logger log = LoggerFactory.getLogger(M1OutcomeAudit.class);
    private final OperationLogWriter writer;
    private final Clock clock;

    public M1OutcomeAudit(OperationLogWriter writer, Clock clock) {
        this.writer = writer;
        this.clock = clock;
    }

    public static String traceId() {
        String trace = MDC.get("traceId");
        return trace != null && trace.matches("[0-9a-fA-F-]{16,64}") ? trace : UUID.randomUUID().toString();
    }

    public void record(String action, String type, Long actor, Long target, long start, String error) {
        try {
            var row = new OperationLogEntity();
            row.setActorUserId(actor);
            row.setTargetType(type);
            row.setTargetId(target == null ? null : target.toString());
            row.setAction(action);
            row.setOutcome(error == null ? "SUCCESS" : "FAILED");
            row.setErrorType(error);
            row.setTraceId(traceId());
            row.setDurationMs(Math.max(0, (System.nanoTime() - start) / 1_000_000));
            row.setOccurredAt(clock.instant());
            writer.saveIndependently(row);
        } catch (RuntimeException failure) {
            log.warn("M1_AUDIT_UNAVAILABLE action={} failureType={}", action, failure.getClass().getSimpleName());
        }
    }
}
