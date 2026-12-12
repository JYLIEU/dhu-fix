package com.dhu.fix.modules.system.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.*;
import com.dhu.fix.modules.system.dto.CatalogModels.WorkerAccount;
import com.dhu.fix.modules.system.dto.WorkerProfileCreate;
import com.dhu.fix.modules.system.service.WorkerProfileCreationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/workers")
public class WorkerProfileCreationController {
    private final WorkerProfileCreationService service;
    private final ActorAccessor actors;
    public WorkerProfileCreationController(WorkerProfileCreationService service,ActorAccessor actors){this.service=service;this.actors=actors;}
    @GetMapping("/accounts")
    public ApiResponse<PageResult<WorkerAccount>> accounts(@RequestParam(required=false) String keyword,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size) {
        return ApiResponse.success(service.accounts(keyword,page,size,actors.requireActor()));
    }
    @PostMapping
    public ApiResponse<Long> create(@Valid @RequestBody WorkerProfileCreate request) {
        return ApiResponse.success(service.create(request,actors.requireActor()));
    }
}
