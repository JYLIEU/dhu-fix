package com.dhu.fix.modules.audit.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.audit.dto.OperationLogQuery;
import com.dhu.fix.modules.audit.service.OperationLogQueryService;
import com.dhu.fix.modules.audit.vo.OperationLogVO;
import com.dhu.fix.modules.audit.vo.PerformanceDashboardVO;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/admin/operation-logs")
public class OperationLogController {

    private final ActorAccessor actorAccessor;
    private final OperationLogQueryService queryService;

    public OperationLogController(ActorAccessor actorAccessor, OperationLogQueryService queryService) {
        this.actorAccessor = actorAccessor;
        this.queryService = queryService;
    }

    @GetMapping
    public ApiResponse<PageResult<OperationLogVO>> list(OperationLogQuery query) {
        return ApiResponse.success(queryService.query(query, actorAccessor.requireActor()));
    }

    @GetMapping("/performance")
    public ApiResponse<PerformanceDashboardVO> performance(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endTime,
            @RequestParam(required = false) Long slowThresholdMs) {
        return ApiResponse.success(queryService.getPerformanceDashboard(
                startTime, endTime, slowThresholdMs, actorAccessor.requireActor()));
    }
}
