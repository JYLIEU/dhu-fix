package com.dhu.fix.modules.system.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.system.dto.RegisterRequest;
import com.dhu.fix.modules.system.service.WorkerAccountCreationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 维修人员账号管理接口。
 * 与既有 GET /api/admin/workers/accounts 共用路径，本 Controller 只处理 POST。
 */
@RestController
@RequestMapping("/api/admin/workers/accounts")
public class WorkerAccountController {

    private final WorkerAccountCreationService service;
    private final ActorAccessor actors;

    public WorkerAccountController(WorkerAccountCreationService service, ActorAccessor actors) {
        this.service = service;
        this.actors = actors;
    }

    @PostMapping
    public ApiResponse<Long> create(@Valid @RequestBody RegisterRequest request) {
        return ApiResponse.success(service.create(request, actors.requireActor()));
    }
}
