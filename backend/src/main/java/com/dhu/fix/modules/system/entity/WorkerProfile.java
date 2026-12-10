package com.dhu.fix.modules.system.entity;

import java.time.Instant;

public record WorkerProfile(long id, long userId, Long baseLocationId, boolean onDuty,
                            int capacity, int activeCount, Instant lastAssignedAt,
                            Instant createdAt, Instant updatedAt) {
}
