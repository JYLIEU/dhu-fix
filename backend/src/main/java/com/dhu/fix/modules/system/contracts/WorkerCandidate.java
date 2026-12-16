package com.dhu.fix.modules.system.contracts;

import java.time.Instant;

public record WorkerCandidate(long workerId, long userId, String displayName, int capacity,
                              int activeCount, Integer distanceMeters, int proficiency,
                              int qualityScore, Instant lastAssignedAt) {
}
