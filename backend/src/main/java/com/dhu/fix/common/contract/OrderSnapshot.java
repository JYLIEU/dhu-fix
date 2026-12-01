package com.dhu.fix.common.contract;

import java.time.Instant;

/**
 * 工单只读快照，由 M2 的 WorkOrderQueryService 提供。
 * workerId 引用 worker_profile.id，不是 sys_user.id。
 */
public record OrderSnapshot(
        long id,
        Long reporterId,
        Long workerId,
        long categoryId,
        long locationId,
        String priority,
        String status,
        long version,
        int repairRound,
        Instant deadline
) {
}
