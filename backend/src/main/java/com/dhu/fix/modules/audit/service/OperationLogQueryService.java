package com.dhu.fix.modules.audit.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.audit.dto.OperationLogQuery;
import com.dhu.fix.modules.audit.vo.OperationLogVO;
import com.dhu.fix.modules.audit.vo.PerformanceDashboardVO;

import java.time.Instant;

public interface OperationLogQueryService {

    PageResult<OperationLogVO> query(OperationLogQuery query, Actor actor);

    PerformanceDashboardVO getPerformanceDashboard(Instant startTime, Instant endTime, Long slowThresholdMs, Actor actor);
}
