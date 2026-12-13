package com.dhu.fix.modules.system.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.system.dto.CampusGrant;
import com.dhu.fix.modules.system.service.AdminScopeManagementService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/campus-grants")
public class AdminScopeController {
    private final AdminScopeManagementService service;
    private final ActorAccessor actors;

    public AdminScopeController(AdminScopeManagementService service, ActorAccessor actors) {
        this.service = service;
        this.actors = actors;
    }

    @GetMapping
    public ApiResponse<List<CampusGrant>> list(@RequestParam(required = false) Long userId,
                                               @RequestParam(required = false) Long campusId) {
        return ApiResponse.success(service.list(userId, campusId, actors.requireActor()));
    }

    @PutMapping("/{userId}/{campusId}")
    public ApiResponse<Void> grant(@PathVariable long userId, @PathVariable long campusId) {
        service.grant(userId, campusId, actors.requireActor());
        return ApiResponse.success();
    }

    @DeleteMapping("/{userId}/{campusId}")
    public ApiResponse<Void> revoke(@PathVariable long userId, @PathVariable long campusId) {
        service.revoke(userId, campusId, actors.requireActor());
        return ApiResponse.success();
    }
}
