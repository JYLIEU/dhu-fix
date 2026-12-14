package com.dhu.fix.modules.audit.mapper;

import com.dhu.fix.modules.audit.dto.OperationLogQuery;
import com.dhu.fix.modules.audit.entity.OperationLogEntity;
import com.dhu.fix.modules.audit.vo.ActionPerformanceStatVO;
import com.dhu.fix.modules.audit.vo.PerformanceSummaryVO;
import com.dhu.fix.modules.audit.vo.PerformanceTrendPointVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface OperationLogMapper {

    int insert(OperationLogEntity entity);

    long countByQuery(@Param("q") OperationLogQuery query);

    List<OperationLogEntity> selectByQuery(@Param("q") OperationLogQuery query,
                                           @Param("offset") int offset,
                                           @Param("limit") int limit);

    PerformanceSummaryVO selectPerformanceSummary(@Param("startTime") Instant startTime,
                                                  @Param("endTime") Instant endTime,
                                                  @Param("slowThresholdMs") long slowThresholdMs);

    List<ActionPerformanceStatVO> selectActionPerformanceStats(@Param("startTime") Instant startTime,
                                                               @Param("endTime") Instant endTime,
                                                               @Param("slowThresholdMs") long slowThresholdMs);

    List<PerformanceTrendPointVO> selectPerformanceTrends(@Param("startTime") Instant startTime,
                                                          @Param("endTime") Instant endTime,
                                                          @Param("slowThresholdMs") long slowThresholdMs);

    List<OperationLogEntity> selectSlowOperations(@Param("startTime") Instant startTime,
                                                  @Param("endTime") Instant endTime,
                                                  @Param("slowThresholdMs") long slowThresholdMs,
                                                  @Param("limit") int limit);
}
