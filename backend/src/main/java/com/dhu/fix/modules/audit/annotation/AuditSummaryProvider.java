package com.dhu.fix.modules.audit.annotation;

/**
 * 审计摘要白名单契约：实现该接口的 DTO 仅输出脱敏安全字段。
 */
public interface AuditSummaryProvider {
    String toAuditSummary();
}
