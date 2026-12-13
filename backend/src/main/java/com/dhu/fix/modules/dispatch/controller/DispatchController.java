package com.dhu.fix.modules.dispatch.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.dispatch.contracts.DispatchResult;
import com.dhu.fix.modules.dispatch.contracts.DispatchService;
import com.dhu.fix.modules.dispatch.contracts.WorkerCandidate;
import com.dhu.fix.modules.dispatch.dto.BatchDispatchRequestDTO;
import com.dhu.fix.modules.dispatch.dto.BatchDispatchResultDTO;
import com.dhu.fix.modules.dispatch.dto.DispatchRequestDTO;
import com.dhu.fix.modules.dispatch.dto.DispatchStrategyDTO;
import com.dhu.fix.modules.dispatch.service.DispatchBatchService;
import com.dhu.fix.modules.dispatch.entity.DispatchConfig;
import com.dhu.fix.modules.dispatch.mapper.DispatchConfigMapper;
import com.dhu.fix.modules.dispatch.vo.ClaimableOrderView;
import com.dhu.fix.modules.dispatch.vo.DispatchRecordView;
import com.dhu.fix.modules.workorder.dto.OrderActionDTO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 调度接口（M2）：自动派单、人工派单、抢单、转派与策略配置。
 */
@RestController
@RequestMapping("/api")
public class DispatchController {

    private final DispatchService dispatchService;
    private final DispatchBatchService dispatchBatchService;
    private final DispatchConfigMapper dispatchConfigMapper;
    private final ActorAccessor actorAccessor;

    public DispatchController(DispatchService dispatchService,
                              DispatchBatchService dispatchBatchService,
                              DispatchConfigMapper dispatchConfigMapper,
                              ActorAccessor actorAccessor) {
        this.dispatchService = dispatchService;
        this.dispatchBatchService = dispatchBatchService;
        this.dispatchConfigMapper = dispatchConfigMapper;
        this.actorAccessor = actorAccessor;
    }

    @PostMapping("/orders/{id}/dispatch")
    public ApiResponse<DispatchResult> autoAssign(@PathVariable long id,
                                                  @Valid @RequestBody DispatchRequestDTO dto) {
        return ApiResponse.success(dispatchService.autoAssign(id, dto.getExpectedVersion(),
                actorAccessor.requireActor()));
    }

    @GetMapping("/dispatch/claimable")
    public ApiResponse<List<ClaimableOrderView>> claimable() {
        return ApiResponse.success(dispatchService.listClaimable(actorAccessor.requireActor()));
    }

    @GetMapping("/dispatch/records/{orderId}")
    public ApiResponse<List<DispatchRecordView>> records(@PathVariable long orderId) {
        return ApiResponse.success(dispatchService.listRecords(orderId, actorAccessor.requireActor()));
    }

    @PostMapping("/dispatch/batch")
    public ApiResponse<List<BatchDispatchResultDTO>> batchAutoAssign(
            @Valid @RequestBody BatchDispatchRequestDTO dto) {
        return ApiResponse.success(dispatchBatchService.batchAutoAssign(dto, actorAccessor.requireActor()));
    }

    @PostMapping("/orders/{id}/manual-dispatch")
    public ApiResponse<DispatchResult> manualAssign(@PathVariable long id,
                                                    @Valid @RequestBody OrderActionDTO dto) {
        if (dto.getTargetWorkerId() == null) {
            throw new BusinessException(400, "人工派单必须指定 targetWorkerId");
        }
        return ApiResponse.success(dispatchService.manualAssign(id, dto.getExpectedVersion(),
                dto.getTargetWorkerId(), actorAccessor.requireActor()));
    }

    @PostMapping("/orders/{id}/claim")
    public ApiResponse<DispatchResult> claim(@PathVariable long id,
                                             @Valid @RequestBody DispatchRequestDTO dto) {
        return ApiResponse.success(dispatchService.claim(id, dto.getExpectedVersion(),
                actorAccessor.requireActor()));
    }

    /**
     * 返修重新派单：验收不通过后 REWORK 工单的正式重新入队/分配入口（M2-A）。
     */
    @PostMapping("/orders/{id}/redispatch")
    public ApiResponse<DispatchResult> redispatchAfterRework(@PathVariable long id,
                                                             @Valid @RequestBody DispatchRequestDTO dto) {
        return ApiResponse.success(dispatchService.redispatchAfterRework(id, dto.getExpectedVersion(),
                dto.getCommandId(), actorAccessor.requireActor()));
    }

    @PostMapping("/orders/{id}/transfer")
    public ApiResponse<DispatchResult> transfer(@PathVariable long id,
                                                @Valid @RequestBody OrderActionDTO dto) {
        if (dto.getTargetWorkerId() == null) {
            throw new BusinessException(400, "转派必须指定 targetWorkerId");
        }
        return ApiResponse.success(dispatchService.transfer(id, dto.getExpectedVersion(),
                dto.getTargetWorkerId(), actorAccessor.requireActor()));
    }

    @GetMapping("/dispatch/candidates")
    public ApiResponse<List<WorkerCandidate>> candidates(@RequestParam long categoryId,
                                                         @RequestParam long locationId) {
        return ApiResponse.success(dispatchService.listCandidates(categoryId, locationId,
                actorAccessor.requireActor()));
    }

    @GetMapping("/admin/dispatch-config")
    public ApiResponse<DispatchConfig> getConfig() {
        RoleGuard.requireAdmin(actorAccessor.requireActor());
        return ApiResponse.success(dispatchConfigMapper.selectCurrent());
    }

    @PutMapping("/admin/dispatch-config")
    public ApiResponse<DispatchConfig> updateConfig(@Valid @RequestBody DispatchStrategyDTO dto) {
        Actor actor = actorAccessor.requireActor();
        RoleGuard.requireAdmin(actor);
        String strategy = dto.getStrategy().trim().toUpperCase();
        if (!"ROUND_ROBIN".equals(strategy) && !"LEAST_LOAD".equals(strategy) && !"WEIGHTED".equals(strategy)) {
            throw new BusinessException(400, "派单策略必须为 ROUND_ROBIN / LEAST_LOAD / WEIGHTED");
        }
        DispatchConfig current = dispatchConfigMapper.selectCurrent();
        if (current == null) {
            throw new BusinessException(404, "调度配置不存在");
        }
        dispatchConfigMapper.updateStrategy(current.getId(), strategy);
        return ApiResponse.success(dispatchConfigMapper.selectById(current.getId()));
    }
}
