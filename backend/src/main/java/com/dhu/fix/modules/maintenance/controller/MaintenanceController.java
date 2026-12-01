package com.dhu.fix.modules.maintenance.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.maintenance.contracts.RepairRecordView;
import com.dhu.fix.modules.maintenance.dto.AcceptOrderDTO;
import com.dhu.fix.modules.maintenance.dto.CompleteRepairDTO;
import com.dhu.fix.modules.maintenance.dto.DeclineOrderDTO;
import com.dhu.fix.modules.maintenance.dto.RepairProgressDTO;
import com.dhu.fix.modules.maintenance.service.MaintenanceService;
import com.dhu.fix.modules.maintenance.vo.MaintenanceTaskView;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class MaintenanceController {

    private final MaintenanceService maintenanceService;
    private final ActorAccessor actorAccessor;

    public MaintenanceController(MaintenanceService maintenanceService,
                                 ActorAccessor actorAccessor) {
        this.maintenanceService = maintenanceService;
        this.actorAccessor = actorAccessor;
    }

    @GetMapping("/maintenance/tasks")
    public ApiResponse<PageResult<MaintenanceTaskView>> myTasks(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return ApiResponse.success(maintenanceService.listMyTasks(status, page, size,
                actorAccessor.requireActor()));
    }

    @GetMapping("/maintenance/tasks/{orderId}")
    public ApiResponse<MaintenanceTaskView> myTask(@PathVariable long orderId) {
        return ApiResponse.success(maintenanceService.getMyTask(orderId, actorAccessor.requireActor()));
    }

    @PostMapping("/orders/{id}/accept")
    public ApiResponse<OrderSnapshot> accept(@PathVariable long id,
                                             @Valid @RequestBody AcceptOrderDTO dto) {
        return ApiResponse.success(maintenanceService.accept(id, dto, actorAccessor.requireActor()));
    }

    @PostMapping("/orders/{id}/decline")
    public ApiResponse<OrderSnapshot> decline(@PathVariable long id,
                                              @Valid @RequestBody DeclineOrderDTO dto) {
        return ApiResponse.success(maintenanceService.decline(id, dto, actorAccessor.requireActor()));
    }

    @PostMapping("/orders/{id}/repair-progress")
    public ApiResponse<RepairRecordView> saveProgress(@PathVariable long id,
                                                      @Valid @RequestBody RepairProgressDTO dto) {
        return ApiResponse.success(maintenanceService.saveProgress(id, dto, actorAccessor.requireActor()));
    }

    @PostMapping("/orders/{id}/complete")
    public ApiResponse<OrderSnapshot> complete(@PathVariable long id,
                                               @Valid @RequestBody CompleteRepairDTO dto) {
        return ApiResponse.success(maintenanceService.complete(id, dto, actorAccessor.requireActor()));
    }
}
