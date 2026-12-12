package com.dhu.fix.modules.workorder.enums;

/**
 * 优先级。紧急/特急使用不同的调度权重，但不允许跳过技能等硬约束。
 */
public enum Priority {

    LOW,
    NORMAL,
    HIGH,
    URGENT;

    public boolean isUrgent() {
        return this == HIGH || this == URGENT;
    }

    public static Priority of(String value) {
        if (value == null || value.isBlank()) {
            return NORMAL;
        }
        return Priority.valueOf(value.trim().toUpperCase());
    }
}
