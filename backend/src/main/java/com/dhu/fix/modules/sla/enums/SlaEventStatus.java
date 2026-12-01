package com.dhu.fix.modules.sla.enums;

public enum SlaEventStatus {
    PENDING,
    PROCESSING,
    RETRY_WAIT,
    NOTIFIED,
    REASSIGNED,
    SKIPPED_CONFLICT,
    ESCALATED,
    FAILED
}
