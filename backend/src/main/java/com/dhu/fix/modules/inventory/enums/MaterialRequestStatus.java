package com.dhu.fix.modules.inventory.enums;

/**
 * 领用单状态。审批只表达许可，确认出库才扣库存。
 * 部分/全部退库后状态仍为 ISSUED，以明细 returned_qty 反映。
 */
public enum MaterialRequestStatus {
    PENDING,
    APPROVED,
    ISSUED,
    REJECTED,
    CANCELLED
}
