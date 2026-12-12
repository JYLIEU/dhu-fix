package com.dhu.fix.modules.workorder.vo;

import java.time.Instant;

/**
 * 重复工单候选的公开投影。不返回报修人等归属字段，避免跨用户查询时泄漏隐私。
 */
public record OrderDuplicateView(
        Long id,
        String orderNo,
        String title,
        String status,
        String priority,
        Long categoryId,
        Long locationId,
        Instant createdAt,
        double similarity
) {
}
