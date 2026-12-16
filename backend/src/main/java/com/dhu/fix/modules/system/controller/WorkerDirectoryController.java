package com.dhu.fix.modules.system.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.*;
import com.dhu.fix.modules.system.dto.CatalogModels.*;
import com.dhu.fix.modules.system.dto.WorkerBaseLocationChange;
import com.dhu.fix.modules.system.dto.WorkerSkillRequests;
import com.dhu.fix.modules.system.dto.WorkerAreaAdd;
import com.dhu.fix.modules.system.service.WorkerManagementService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/workers")
public class WorkerDirectoryController {
    private final WorkerManagementService service;
    private final ActorAccessor actors;
    public WorkerDirectoryController(WorkerManagementService service,ActorAccessor actors) {this.service=service;this.actors=actors;}
    @GetMapping
    public ApiResponse<PageResult<Worker>> list(@RequestParam(required=false) Long workerId,@RequestParam(required=false) String keyword,
            @RequestParam(required=false) String status,@RequestParam(required=false) Boolean onDuty,
            @RequestParam(required=false) Long baseLocationId,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size) {
        return ApiResponse.success(service.list(workerId,keyword,status,onDuty,baseLocationId,page,size,actors.requireActor()));
    }
    @PutMapping
    public ApiResponse<Void> update(@Valid @RequestBody WorkerChange change) {service.update(change,actors.requireActor());return ApiResponse.success();}
    @GetMapping("/base-locations")
    public ApiResponse<PageResult<BaseLocation>> baseLocations(@RequestParam(required=false) String keyword,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size) {
        return ApiResponse.success(service.baseLocations(keyword,page,size,actors.requireActor()));
    }
    @PutMapping("/{workerId}/base-location")
    public ApiResponse<Void> baseLocation(@PathVariable long workerId,@Valid @RequestBody WorkerBaseLocationChange change) {
        service.changeBaseLocation(workerId,change,actors.requireActor());return ApiResponse.success();
    }
    @GetMapping("/{workerId}/skills")
    public ApiResponse<java.util.List<Skill>> skills(@PathVariable long workerId) {
        return ApiResponse.success(service.skills(workerId,actors.requireActor()));
    }
    @PostMapping("/{workerId}/skills")
    public ApiResponse<Void> addSkill(@PathVariable long workerId,@Valid @RequestBody WorkerSkillRequests.Add request) {
        service.addSkill(workerId,request.categoryId(),request.proficiency(),actors.requireActor());return ApiResponse.success();
    }
    @PutMapping("/{workerId}/skills/{categoryId}")
    public ApiResponse<Void> changeSkill(@PathVariable long workerId,@PathVariable long categoryId,@Valid @RequestBody WorkerSkillRequests.Change request) {
        service.changeSkill(workerId,categoryId,request.proficiency(),actors.requireActor());return ApiResponse.success();
    }
    @DeleteMapping("/{workerId}/skills/{categoryId}")
    public ApiResponse<Void> deleteSkill(@PathVariable long workerId,@PathVariable long categoryId) {
        service.deleteSkill(workerId,categoryId,actors.requireActor());return ApiResponse.success();
    }
    @GetMapping("/{workerId}/areas")
    public ApiResponse<java.util.List<Area>> areas(@PathVariable long workerId) {
        return ApiResponse.success(service.areas(workerId,actors.requireActor()));
    }
    @PostMapping("/{workerId}/areas/preview")
    public ApiResponse<WorkerManagementService.AreaPlan> preview(@PathVariable long workerId,@Valid @RequestBody WorkerAreaAdd request) {
        return ApiResponse.success(service.previewArea(workerId,request.locationId(),actors.requireActor()));
    }
    @PostMapping("/{workerId}/areas")
    public ApiResponse<Void> addArea(@PathVariable long workerId,@Valid @RequestBody WorkerAreaAdd request) {
        service.adjustArea(workerId,request.locationId(),
                request.confirmedLocationIds()==null ? java.util.Set.of() : request.confirmedLocationIds(),actors.requireActor());
        return ApiResponse.success();
    }
    @DeleteMapping("/{workerId}/areas/{locationId}")
    public ApiResponse<Void> deleteArea(@PathVariable long workerId,@PathVariable long locationId) {
        service.deleteArea(workerId,locationId,actors.requireActor());return ApiResponse.success();
    }
}
