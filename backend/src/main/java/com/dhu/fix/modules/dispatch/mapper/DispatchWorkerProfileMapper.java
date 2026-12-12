package com.dhu.fix.modules.dispatch.mapper;

import com.dhu.fix.modules.dispatch.entity.WorkerProfileRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

/**
 * 维修人员档案只读投影与容量计数。
 * 真实权威实现属于 M1 WorkerDirectoryService；本 Mapper 仅在 M1 未接入时供 M2 临时适配使用。
 * 容量以 worker_profile.active_count 为唯一权威，不使用 Redis 保存计数。
 *
 * <p>类名加 Dispatch 前缀，避免与 M1 的
 * {@code com.dhu.fix.modules.system.mapper.WorkerProfileMapper} 在 MyBatis 扫描时
 * 产生同名 Bean（workerProfileMapper）冲突。</p>
 */
@Mapper
public interface DispatchWorkerProfileMapper {

    List<WorkerProfileRow> selectEligible(@Param("categoryId") long categoryId,
                                          @Param("locationId") long locationId);

    WorkerProfileRow selectByWorkerId(@Param("workerId") long workerId);

    /** 行锁，锁顺序中位于工单之后。 */
    WorkerProfileRow selectByWorkerIdForUpdate(@Param("workerId") long workerId);

    Long selectWorkerIdByUserId(@Param("userId") long userId);

    /** 占用一个容量；capacity 已满时影响 0 行。 */
    int incrementActiveCount(@Param("workerId") long workerId,
                             @Param("now") Instant now);

    /** 释放一个容量，最低归零。 */
    int decrementActiveCount(@Param("workerId") long workerId);
}
