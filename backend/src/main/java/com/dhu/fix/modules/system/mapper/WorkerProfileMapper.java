package com.dhu.fix.modules.system.mapper;

import com.dhu.fix.modules.system.contracts.WorkerCandidate;
import com.dhu.fix.modules.system.entity.WorkerProfile;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface WorkerProfileMapper {

    Long selectUserIdByWorkerId(@Param("workerId") long workerId);

    Long selectWorkerIdForAccount(@Param("userId") long userId, @Param("roleCode") String roleCode);

    List<WorkerCandidate> selectEligible(@Param("categoryId") long categoryId,
                                         @Param("locationId") long locationId,
                                         @Param("roleCode") String roleCode,
                                         @Param("qualityScore") int qualityScore);

    WorkerProfile selectForUpdate(@Param("workerId") long workerId);

    // 锁定读取用于获取当前资格，避免 MySQL REPEATABLE READ 下使用旧候选快照。
    Long selectEligibleIdForUpdate(@Param("workerId") long workerId,
                                  @Param("categoryId") long categoryId,
                                  @Param("locationId") long locationId,
                                  @Param("roleCode") String roleCode);

    int incrementActiveCount(@Param("workerId") long workerId,
                             @Param("assignedAt") Instant assignedAt);

    int decrementActiveCount(@Param("workerId") long workerId,
                             @Param("updatedAt") Instant updatedAt);
}
