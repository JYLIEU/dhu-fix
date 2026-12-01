package com.dhu.fix.modules.audit.aspect;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.audit.annotation.PerformanceMonitor;
import com.dhu.fix.modules.audit.entity.OperationLogEntity;
import com.dhu.fix.modules.audit.service.OperationLogWriter;
import com.dhu.fix.modules.audit.util.SensitiveDataMasker;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.time.Clock;
import java.util.UUID;

/**
 * 事务感知的 Spring AOP 操作审计与性能监控切面。
 * @Order(LOWEST_PRECEDENCE - 10) 确保切面固定包在 @Transactional（默认 LOWEST_PRECEDENCE）外层。
 */
@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class OperationLogAspect {

    private static final Logger log = LoggerFactory.getLogger(OperationLogAspect.class);

    private final ActorAccessor actorAccessor;
    private final OperationLogWriter operationLogWriter;
    private final SensitiveDataMasker masker;
    private final Clock clock;
    private final ExpressionParser spelParser = new SpelExpressionParser();
    private final DefaultParameterNameDiscoverer nameDiscoverer = new DefaultParameterNameDiscoverer();

    public OperationLogAspect(ActorAccessor actorAccessor,
                              OperationLogWriter operationLogWriter,
                              SensitiveDataMasker masker,
                              Clock clock) {
        this.actorAccessor = actorAccessor;
        this.operationLogWriter = operationLogWriter;
        this.masker = masker;
        this.clock = clock;
    }

    @Pointcut("@annotation(com.dhu.fix.modules.audit.annotation.OperationLog)")
    public void operationLogPointcut() {
    }

    @Pointcut("(@annotation(com.dhu.fix.modules.audit.annotation.PerformanceMonitor) "
            + "|| @within(com.dhu.fix.modules.audit.annotation.PerformanceMonitor)) "
            + "&& !@annotation(com.dhu.fix.modules.audit.annotation.OperationLog)")
    public void standalonePerformancePointcut() {
    }

    @Around("standalonePerformancePointcut()")
    public Object aroundPerformanceOnly(ProceedingJoinPoint pjp) throws Throwable {
        long startNs = System.nanoTime();
        try {
            return pjp.proceed();
        } finally {
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
            PerformanceMonitor pm = resolvePerformanceAnnotation(pjp);
            long threshold = pm != null ? pm.thresholdMs() : 500L;
            if (elapsedMs >= threshold) {
                log.warn("[PerfMonitor] slow method={} durationMs={} thresholdMs={}",
                        pjp.getSignature().toShortString(), elapsedMs, threshold);
            }
        }
    }

    @Around("operationLogPointcut() && @annotation(opLog)")
    public Object aroundOperationLog(ProceedingJoinPoint pjp, OperationLog opLog) throws Throwable {
        long startNs = System.nanoTime();
        String traceId = resolveOrGenerateTraceId();
        Long actorUserId = resolveActorUserIdSafely(pjp);
        String targetId = evaluateSpel(pjp, opLog.targetIdSpel());
        String explicitSummary = evaluateSpel(pjp, opLog.summarySpel());
        String maskedSummary = StringUtils.hasText(explicitSummary)
                ? masker.scrubFallback(explicitSummary)
                : masker.summarizeArgs(pjp.getArgs());

        boolean outerTxActive = TransactionSynchronizationManager.isActualTransactionActive();
        boolean methodTransactional = isMethodOrClassTransactional(pjp);
        PerformanceMonitor pm = resolvePerformanceAnnotation(pjp);
        long perfThreshold = pm != null ? pm.thresholdMs() : 1000L;

        Throwable caught = null;
        try {
            Object result = pjp.proceed();
            long durationMs = (System.nanoTime() - startNs) / 1_000_000L;
            OperationLogEntity entry = buildBaseEntry(
                    actorUserId, opLog, targetId, durationMs, traceId, null, maskedSummary);

            if (outerTxActive) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == STATUS_COMMITTED) {
                            entry.setOutcome("SUCCESS");
                        } else {
                            entry.setOutcome("ROLLED_BACK");
                            if (entry.getErrorType() == null) {
                                entry.setErrorType("OUTER_TX_ROLLED_BACK");
                            }
                        }
                        persistSafely(entry);
                    }
                });
            } else {
                entry.setOutcome("SUCCESS");
                persistSafely(entry);
            }
            return result;
        } catch (Throwable ex) {
            caught = ex;
            long durationMs = (System.nanoTime() - startNs) / 1_000_000L;
            OperationLogEntity entry = buildBaseEntry(
                    actorUserId, opLog, targetId, durationMs, traceId, ex.getClass().getSimpleName(), maskedSummary);

            if (outerTxActive) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        entry.setOutcome(status == STATUS_COMMITTED ? "FAILED" : "ROLLED_BACK");
                        persistSafely(entry);
                    }
                });
            } else if (methodTransactional) {
                entry.setOutcome("ROLLED_BACK");
                persistSafely(entry);
            } else {
                entry.setOutcome("FAILED");
                persistSafely(entry);
            }
            throw ex;
        } finally {
            long durationMs = (System.nanoTime() - startNs) / 1_000_000L;
            if (durationMs >= perfThreshold && caught == null) {
                log.warn("[PerfMonitor/Audit] slow action={} durationMs={} thresholdMs={} traceId={}",
                        opLog.action(), durationMs, perfThreshold, traceId);
            }
        }
    }

    private void persistSafely(OperationLogEntity entry) {
        try {
            operationLogWriter.saveIndependently(entry);
        } catch (Throwable logEx) {
            log.error("Audit log writer failed completely (isolated), action={}, traceId={}",
                    entry.getAction(), entry.getTraceId(), logEx);
        }
    }

    private boolean isMethodOrClassTransactional(ProceedingJoinPoint pjp) {
        Class<?> targetClass = pjp.getTarget().getClass();
        Method specificMethod = AopUtils.getMostSpecificMethod(
                ((MethodSignature) pjp.getSignature()).getMethod(), targetClass);
        return AnnotatedElementUtils.hasAnnotation(specificMethod, Transactional.class)
                || AnnotatedElementUtils.hasAnnotation(targetClass, Transactional.class);
    }

    private OperationLogEntity buildBaseEntry(Long actorUserId, OperationLog opLog, String targetId,
                                              long durationMs, String traceId, String errorType, String summary) {
        OperationLogEntity entry = new OperationLogEntity();
        entry.setActorUserId(actorUserId);
        entry.setAction(opLog.action());
        entry.setTargetType(opLog.targetType());
        entry.setTargetId(targetId);
        entry.setDurationMs(Math.max(0L, durationMs));
        entry.setTraceId(traceId);
        entry.setErrorType(errorType);
        entry.setSummary(summary);
        entry.setOccurredAt(clock.instant());
        return entry;
    }

    private Long resolveActorUserIdSafely(ProceedingJoinPoint pjp) {
        try {
            Actor actor = actorAccessor.requireActor();
            if (actor != null && actor.userId() != null) {
                return actor.userId();
            }
        } catch (Exception ignored) {
            // Fall back to explicit Actor argument when ThreadLocal/SecurityContext is absent.
        }
        Object[] args = pjp.getArgs();
        if (args != null) {
            for (Object arg : args) {
                if (arg instanceof Actor actorArg && actorArg.userId() != null) {
                    return actorArg.userId();
                }
            }
        }
        return null;
    }

    private String resolveOrGenerateTraceId() {
        String mdcTrace = MDC.get("traceId");
        return StringUtils.hasText(mdcTrace) ? mdcTrace : UUID.randomUUID().toString().replace("-", "");
    }

    private String evaluateSpel(ProceedingJoinPoint pjp, String spel) {
        if (!StringUtils.hasText(spel)) {
            return null;
        }
        try {
            Method signatureMethod = ((MethodSignature) pjp.getSignature()).getMethod();
            Method method = pjp.getTarget() != null
                    ? AopUtils.getMostSpecificMethod(signatureMethod, pjp.getTarget().getClass())
                    : signatureMethod;
            String[] paramNames = nameDiscoverer.getParameterNames(method);
            EvaluationContext ctx = new StandardEvaluationContext();
            Object[] args = pjp.getArgs();
            if (paramNames != null) {
                for (int i = 0; i < paramNames.length && i < args.length; i++) {
                    ctx.setVariable(paramNames[i], args[i]);
                }
            }
            Object value = spelParser.parseExpression(spel).getValue(ctx);
            return value != null ? String.valueOf(value) : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private PerformanceMonitor resolvePerformanceAnnotation(ProceedingJoinPoint pjp) {
        Class<?> targetClass = pjp.getTarget().getClass();
        Method method = AopUtils.getMostSpecificMethod(
                ((MethodSignature) pjp.getSignature()).getMethod(), targetClass);
        PerformanceMonitor ann = AnnotatedElementUtils.findMergedAnnotation(method, PerformanceMonitor.class);
        return ann != null ? ann : AnnotatedElementUtils.findMergedAnnotation(targetClass, PerformanceMonitor.class);
    }
}
