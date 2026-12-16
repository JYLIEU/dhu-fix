package com.dhu.fix.modules.dispatch.spi;

import com.dhu.fix.modules.dispatch.contracts.WorkerCandidate;
import com.dhu.fix.modules.dispatch.entity.WorkerProfileRow;
import com.dhu.fix.modules.dispatch.mapper.DispatchWorkerProfileMapper;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * M1 WorkerDirectoryService 接入前的临时适配器：只读 worker_profile，容量计数与工单状态同事务。
 *
 * <p>待 M1 提供权威 WorkerDirectoryService（含技能/服务区域关系表与校区距离矩阵）后，
 * 由 M1 的实现加 @Primary 覆盖本 Bean，M2 业务代码无需改动。</p>
 */
@Component
public class WorkerProfileDirectoryAdapter implements WorkerDirectoryPort {

    /** 无历史评价时的中性默认质量分（总体方案 6.2）。 */
    private static final int DEFAULT_QUALITY = 80;

    private final DispatchWorkerProfileMapper workerProfileMapper;
    private final QualityScorePort qualityScorePort;
    private final Clock clock;

    public WorkerProfileDirectoryAdapter(DispatchWorkerProfileMapper workerProfileMapper,
                                         QualityScorePort qualityScorePort,
                                         Clock clock) {
        this.workerProfileMapper = workerProfileMapper;
        this.qualityScorePort = qualityScorePort;
        this.clock = clock;
    }

    @Override
    public List<WorkerCandidate> findEligible(long categoryId, long locationId) {
        List<WorkerProfileRow> rows = workerProfileMapper.selectEligible(categoryId, locationId);
        List<WorkerCandidate> candidates = new ArrayList<>(rows.size());
        for (WorkerProfileRow row : rows) {
            candidates.add(toCandidate(row));
        }
        return candidates;
    }

    @Override
    public Optional<Long> findWorkerIdByUserId(long userId) {
        return Optional.ofNullable(workerProfileMapper.selectWorkerIdByUserId(userId));
    }

    @Override
    public boolean canAcceptMore(long workerId) {
        WorkerProfileRow row = workerProfileMapper.selectByWorkerId(workerId);
        if (row == null || !Boolean.TRUE.equals(row.getOnDuty())) {
            return false;
        }
        int capacity = row.getCapacity() == null ? 0 : row.getCapacity();
        int active = row.getActiveCount() == null ? 0 : row.getActiveCount();
        return capacity > 0 && active < capacity;
    }

    @Override
    public boolean lockAndReserve(long workerId, long categoryId, long locationId) {
        WorkerProfileRow locked = workerProfileMapper.selectByWorkerIdForUpdate(workerId);
        if (locked == null
                || !Boolean.TRUE.equals(locked.getOnDuty())
                || !Long.valueOf(categoryId).equals(locked.getCategoryId())
                || !Long.valueOf(locationId).equals(locked.getLocationId())) {
            return false;
        }
        int capacity = locked.getCapacity() == null ? 0 : locked.getCapacity();
        int active = locked.getActiveCount() == null ? 0 : locked.getActiveCount();
        if (capacity <= 0 || active >= capacity) {
            return false;
        }
        return workerProfileMapper.incrementActiveCount(workerId, Instant.now(clock)) == 1;
    }

    @Override
    public void release(long workerId) {
        workerProfileMapper.decrementActiveCount(workerId);
    }

    private WorkerCandidate toCandidate(WorkerProfileRow row) {
        OptionalInt quality = qualityScorePort.workerQuality(row.getId());
        return new WorkerCandidate(
                row.getId(),
                row.getUserId(),
                null,
                row.getCapacity() == null ? 0 : row.getCapacity(),
                row.getActiveCount() == null ? 0 : row.getActiveCount(),
                null,
                row.getProficiency() == null ? DEFAULT_QUALITY : row.getProficiency(),
                quality.orElse(DEFAULT_QUALITY),
                row.getLastAssignedAt()
        );
    }
}
