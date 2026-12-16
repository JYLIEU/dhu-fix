package com.dhu.fix.modules.dispatch.contracts;

import java.time.Instant;

/**
 * 调度候选维修人员视图。distanceMeters 为 null 表示距离未知，
 * 评分时必须采用中性分值并标记为估计，禁止把未知距离当作 0 米。
 */
public record WorkerCandidate(
        long workerId,
        long userId,
        String displayName,
        int capacity,
        int activeCount,
        Integer distanceMeters,
        int proficiency,
        int qualityScore,
        Instant lastAssignedAt
) {

    public double loadRatio() {
        return capacity <= 0 ? 1.0 : (double) activeCount / capacity;
    }

    public boolean hasCapacity() {
        return capacity > 0 && activeCount < capacity;
    }
}
