package com.dhu.fix.common.contract;

/**
 * 工单状态机动作，定义在 M2 契约中。
 * M3 只使用 ACCEPT / DECLINE / COMPLETE_REPAIR。
 */
public enum OrderAction {
    REVIEW_APPROVE,
    REVIEW_REJECT,
    REQUEST_INFO,
    RESUBMIT,
    CANCEL,
    ASSIGN,
    CLAIM,
    ACCEPT,
    DECLINE,
    TRANSFER,
    COMPLETE_REPAIR,
    ACCEPT_RESULT,
    REQUEST_REWORK,
    REQUEUE_REWORK,
    REQUEUE_TIMEOUT
}
