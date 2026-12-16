package com.dhu.fix.modules.system.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.system.dto.RegisterRequest;
import com.dhu.fix.modules.system.service.AccountManagementService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/admin/users")
public class AccountManagementController {
    private final AccountManagementService service;
    private final ActorAccessor actors;

    public AccountManagementController(AccountManagementService service, ActorAccessor actors) {
        this.service = service;
        this.actors = actors;
    }

    public record Create(@NotNull @Valid RegisterRequest account, @NotBlank String role,
                         @NotNull Set<@NotNull @Positive Long> campusIds,
                         @Min(0) @com.fasterxml.jackson.databind.annotation.JsonDeserialize(
                             using=com.dhu.fix.modules.system.dto.WorkerProfileCreate.StrictCapacity.class) Integer capacity,
                         @Positive Long baseLocationId) {}
    public record Scope(@NotNull Boolean logistics, @NotNull Set<@NotNull @Positive Long> campusIds) {}

    public record Roles(@NotNull Set<@NotNull String> roles, @NotNull Set<@NotNull @Positive Long> campusIds,
                        @NotNull Set<@NotNull String> previousRoles, @NotNull Set<@NotNull Long> previousCampusIds,
                        @Min(0) @com.fasterxml.jackson.databind.annotation.JsonDeserialize(
                            using=com.dhu.fix.modules.system.dto.WorkerProfileCreate.StrictCapacity.class) Integer capacity,
                        @Positive Long baseLocationId) {}

    @PutMapping("/{id}/roles")
    public ApiResponse<Void> roles(@PathVariable long id, @Valid @RequestBody Roles request) {
        service.updateRoles(id, request.roles(), request.campusIds(), request.previousRoles(),
                request.previousCampusIds(), request.capacity(), request.baseLocationId(), actors.requireActor());
        return ApiResponse.success();
    }

    @GetMapping
    public ApiResponse<List<AccountManagementService.Account>> list() {
        return ApiResponse.success(service.list(actors.requireActor()));
    }

    @PostMapping
    public ApiResponse<Long> create(@Valid @RequestBody Create request) {
        return ApiResponse.success(service.create(request.account(), request.role(), request.campusIds(),
                request.capacity(), request.baseLocationId(), actors.requireActor()));
    }

    @PutMapping("/{id}/logistics")
    public ApiResponse<Void> update(@PathVariable long id, @Valid @RequestBody Scope request) {
        service.update(id,request.logistics(),request.campusIds(),actors.requireActor());
        return ApiResponse.success();
    }

    @PutMapping("/{id}/disable")
    public ApiResponse<Void> disable(@PathVariable long id) {
        service.disable(id,actors.requireActor());
        return ApiResponse.success();
    }

    @PutMapping("/{id}/enable")
    public ApiResponse<Void> enable(@PathVariable long id) {
        service.enable(id, actors.requireActor());
        return ApiResponse.success();
    }
}
