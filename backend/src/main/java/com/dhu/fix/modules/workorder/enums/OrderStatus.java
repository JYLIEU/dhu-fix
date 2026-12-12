package com.dhu.fix.modules.workorder.enums;

import java.util.Set;

/**
 * 工单主状态。M2 是唯一所有者，M3/M4 只能通过 WorkOrderService.transition 间接流转。
 * 等待材料属于维修记录子状态，不占用主状态。
 */
public enum OrderStatus {

    PENDING_REVIEW,
    NEED_INFO,
    REJECTED,
    TO_ASSIGN,
    ASSIGNED,
    PROCESSING,
    TO_ACCEPT,
    REWORK,
    COMPLETED,
    CANCELLED;

    private static final Set<OrderStatus> TERMINAL = Set.of(COMPLETED, REJECTED, CANCELLED);

    public boolean isTerminal() {
        return TERMINAL.contains(this);
    }

    /** 撤销仅允许在分配之前（以及待审核/补充资料阶段）。 */
    public boolean isCancellable() {
        return this == PENDING_REVIEW || this == NEED_INFO || this == TO_ASSIGN;
    }

    /** 是否处于占用维修人员容量的状态。 */
    public boolean holdsWorkerCapacity() {
        return this == ASSIGNED || this == PROCESSING || this == TO_ACCEPT || this == REWORK;
    }

    public static OrderStatus of(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("工单状态不能为空");
        }
        return OrderStatus.valueOf(value.trim().toUpperCase());
    }
}
