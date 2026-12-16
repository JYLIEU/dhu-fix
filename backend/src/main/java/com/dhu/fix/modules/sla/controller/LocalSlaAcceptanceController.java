package com.dhu.fix.modules.sla.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.sla.service.LocalSlaAcceptanceService;
import com.dhu.fix.modules.sla.vo.SlaEventVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/sla-local-acceptance/{orderId}")
public class LocalSlaAcceptanceController {
    private final ActorAccessor actorAccessor;
    private final LocalSlaAcceptanceService service;

    public LocalSlaAcceptanceController(ActorAccessor actorAccessor, LocalSlaAcceptanceService service) {
        this.actorAccessor = actorAccessor;
        this.service = service;
    }

    @GetMapping
    public ApiResponse<LocalSlaAcceptanceService.Preview> preview(@PathVariable long orderId,
                                                                @RequestParam String orderNo) {
        return ApiResponse.success(service.preview(orderId, orderNo, actorAccessor.requireActor()));
    }

    @PostMapping("/execute")
    public ApiResponse<SlaEventVO> execute(@PathVariable long orderId,
                                         @RequestBody LocalSlaAcceptanceService.Confirmation confirmation) {
        return ApiResponse.success(service.execute(orderId, confirmation, actorAccessor.requireActor()));
    }

    @PostMapping("/compensate")
    public ApiResponse<LocalSlaAcceptanceService.Compensation> compensate(@PathVariable long orderId,
                                                                         @RequestBody OrderNumber order) {
        return ApiResponse.success(service.compensate(orderId, order.orderNo(), actorAccessor.requireActor()));
    }

    public record OrderNumber(String orderNo) {}
}
