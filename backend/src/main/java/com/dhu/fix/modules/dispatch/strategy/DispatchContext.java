package com.dhu.fix.modules.dispatch.strategy;

/**
 * 派单上下文：候选筛选与评分所需的工单侧输入。
 */
public record DispatchContext(
        long orderId,
        String priority,
        long categoryId,
        long locationId
) {
}
