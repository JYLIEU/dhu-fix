package com.dhu.fix.modules.audit.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.audit.dto.OperationLogQuery;
import com.dhu.fix.modules.audit.service.OperationLogQueryService;
import com.dhu.fix.modules.audit.vo.OperationLogVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
}
