package com.dhu.fix.modules.inventory.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.inventory.dto.MaterialRequestCreateDTO;
import com.dhu.fix.modules.inventory.dto.MaterialRequestReviewDTO;
import com.dhu.fix.modules.inventory.dto.MaterialReturnDTO;
import com.dhu.fix.modules.inventory.service.MaterialRequestService;
import com.dhu.fix.modules.inventory.vo.MaterialRequestView;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/material-requests")
public class MaterialRequestController {

    private final MaterialRequestService requestService;
    private final ActorAccessor actorAccessor;

    public MaterialRequestController(MaterialRequestService requestService,
                                     ActorAccessor actorAccessor) {
        this.requestService = requestService;
        this.actorAccessor = actorAccessor;
    }

    @PostMapping
    public ApiResponse<MaterialRequestView> create(@Valid @RequestBody MaterialRequestCreateDTO dto) {
        return ApiResponse.success(requestService.create(dto, actorAccessor.requireActor()));
    }

    @GetMapping
    public ApiResponse<PageResult<MaterialRequestView>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long repairRecordId,
            @RequestParam(required = false) Long orderId,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return ApiResponse.success(requestService.list(status, repairRecordId, orderId,
                page, size, actorAccessor.requireActor()));
    }

    @PostMapping("/{id}/review")
    public ApiResponse<MaterialRequestView> review(@PathVariable long id,
                                                   @Valid @RequestBody MaterialRequestReviewDTO dto) {
        return ApiResponse.success(requestService.review(id, dto, actorAccessor.requireActor()));
    }

    @PostMapping("/{id}/outbound")
    public ApiResponse<MaterialRequestView> outbound(@PathVariable long id) {
        return ApiResponse.success(requestService.confirmOutbound(id, actorAccessor.requireActor()));
    }

    @PostMapping("/{id}/return")
    public ApiResponse<MaterialRequestView> returnMaterial(@PathVariable long id,
                                                           @Valid @RequestBody MaterialReturnDTO dto) {
        return ApiResponse.success(requestService.returnMaterial(id, dto, actorAccessor.requireActor()));
    }
}
