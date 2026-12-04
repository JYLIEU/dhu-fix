package com.dhu.fix.modules.dispatch.spi;

import com.dhu.fix.modules.dispatch.contracts.WorkerCandidate;

import java.util.List;
import java.util.Optional;

/**
 * M2 依赖 M1 维修人员目录的端口（对应 WorkerDirectoryService）。
 * M1 未接入时由 M2 的临时适配器直接只读 worker_profile，绝不复制容量权威数据。
 */
public interface WorkerDirectoryPort {

    /**
     * 按硬约束筛选候选人：在岗、具备对应故障技能、服务区域覆盖工单位置、容量未满。
     */
    List<WorkerCandidate> findEligible(long categoryId, long locationId);

    Optional<Long> findWorkerIdByUserId(long userId);

    /**
     * 在调用方当前事务内锁定维修人员档案并复验资格与容量，成功后占用一个容量。
     *
     * @return 是否成功占用；false 表示容量已满或资格失效
     */
    boolean lockAndReserve(long workerId, long categoryId, long locationId);

    /** 释放一个容量占用，需与工单状态变更同一事务。 */
    void release(long workerId);
}
