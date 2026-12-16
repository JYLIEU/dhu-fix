package com.dhu.fix.modules.system.service.impl;

import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.modules.dispatch.contracts.WorkerCandidate;
import com.dhu.fix.modules.dispatch.spi.QualityScorePort;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.system.contracts.WorkerDirectoryService;
import com.dhu.fix.modules.system.mapper.WorkerProfileMapper;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** Prefer the M1 skill and area relations over the temporary single-column dispatch lookup. */
@Primary
@Component
public class DispatchWorkerDirectoryAdapter implements WorkerDirectoryPort {
    private final WorkerDirectoryService directory;
    private final WorkerProfileMapper profiles;
    private final QualityScorePort quality;

    public DispatchWorkerDirectoryAdapter(WorkerDirectoryService directory, WorkerProfileMapper profiles,
                                          QualityScorePort quality) {
        this.directory = directory;
        this.profiles = profiles;
        this.quality = quality;
    }

    @Override
    public List<WorkerCandidate> findEligible(long categoryId, long locationId) {
        return directory.findEligible(categoryId, locationId).stream()
                .map(w -> new WorkerCandidate(w.workerId(), w.userId(), w.displayName(), w.capacity(), w.activeCount(),
                        w.distanceMeters(), w.proficiency(), quality.workerQuality(w.workerId()).orElse(w.qualityScore()),
                        w.lastAssignedAt()))
                .toList();
    }

    @Override
    public Optional<Long> findWorkerIdByUserId(long userId) {
        return Optional.ofNullable(profiles.selectWorkerIdForAccount(userId, RoleCodes.WORKER));
    }

    @Override
    public boolean canAcceptMore(long workerId) {
        return directory.canAcceptMore(workerId);
    }

    @Override
    public boolean lockAndReserve(long workerId, long categoryId, long locationId) {
        return directory.lockAndReserve(workerId, categoryId, locationId);
    }

    @Override
    public void release(long workerId) {
        directory.release(workerId);
    }
}
