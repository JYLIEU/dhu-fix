package com.dhu.fix.modules.files.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.files.contracts.FileInfo;
import com.dhu.fix.modules.system.service.M1OutcomeAudit;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** NEVER has no business transaction to roll back. Record only the final upload outcome. */
@Component
@Aspect
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class FileUploadAudit {
    private final M1OutcomeAudit audit;

    public FileUploadAudit(M1OutcomeAudit audit) { this.audit = audit; }

    @Around("execution(* com.dhu.fix.modules.files.service.FileUploadService.upload(..))")
    public Object upload(ProceedingJoinPoint call) throws Throwable {
        long start = System.nanoTime();
        Actor actor = (Actor) call.getArgs()[1];
        Long owner = actor == null || actor.system() || actor.userId() == null || actor.userId() <= 0
                ? null : actor.userId();
        String previous = MDC.get("traceId");
        MDC.put("traceId", M1OutcomeAudit.traceId());
        try {
            FileInfo info = (FileInfo) call.proceed();
            audit.record("FILE_UPLOAD", "FILE_METADATA", owner, info.fileId(), start, null);
            return info;
        } catch (Throwable failure) {
            audit.record("FILE_UPLOAD", "FILE_METADATA", owner, null, start, failure.getClass().getSimpleName());
            throw failure;
        } finally {
            if (previous == null) MDC.remove("traceId");
            else MDC.put("traceId", previous);
        }
    }
}
