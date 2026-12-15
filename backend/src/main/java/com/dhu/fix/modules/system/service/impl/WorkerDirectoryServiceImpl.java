package com.dhu.fix.modules.system.service.impl;

import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.contracts.WorkerCandidate;
import com.dhu.fix.modules.system.contracts.WorkerDirectoryService;
import com.dhu.fix.modules.system.entity.WorkerProfile;
import com.dhu.fix.modules.system.mapper.WorkerProfileMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.OptionalLong;

@Service
public class WorkerDirectoryServiceImpl implements WorkerDirectoryService {

    // 总体契约 §6.2：历史评分缺失采用中性默认 80 分，由 M2 独立查询 M4 补充。
    private static final int NEUTRAL_QUALITY_SCORE = 80;

    private final WorkerProfileMapper mapper;
    private final Clock clock;

    public WorkerDirectoryServiceImpl(WorkerProfileMapper mapper, Clock clock) {
        this.mapper = mapper;
        this.clock = clock;
    }

    @Override
    public OptionalLong findUserIdByWorkerId(long workerId) {
        if (workerId <= 0) return OptionalLong.empty();
        Long userId = mapper.selectUserIdByWorkerId(workerId);
        return userId == null ? OptionalLong.empty() : OptionalLong.of(userId);
    }

    @Override
    public List<WorkerCandidate> findEligible(long categoryId, long locationId) {
        return List.copyOf(mapper.selectEligible(categoryId, locationId,
                RoleCodes.WORKER, NEUTRAL_QUALITY_SCORE));
    }

    @Override
    public boolean canAcceptMore(long workerId) {
        if (workerId <= 0) return false;
        WorkerProfile row = mapper.selectForUpdate(workerId);
        return row != null && row.onDuty() && row.capacity() > 0 && row.activeCount() < row.capacity();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public boolean lockAndReserve(long workerId, long categoryId, long locationId) {
        if (mapper.selectForUpdate(workerId) == null) {
            return false;
        }
        if (mapper.selectEligibleIdForUpdate(workerId, categoryId, locationId, RoleCodes.WORKER) == null) {
            return false;
        }
        return mapper.incrementActiveCount(workerId, clock.instant()) == 1;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void release(long workerId) {
        if (mapper.selectForUpdate(workerId) == null) {
            throw new BusinessException(409, "维修人员档案不存在，无法释放容量");
        }
        if (mapper.decrementActiveCount(workerId, clock.instant()) != 1) {
            throw new BusinessException(409, "维修人员负载已为零，无法释放容量");
        }
    }
}
