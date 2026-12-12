package com.dhu.fix.modules.dispatch.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.dispatch.contracts.DispatchResult;
import com.dhu.fix.modules.dispatch.contracts.DispatchService;
import com.dhu.fix.modules.dispatch.dto.BatchDispatchRequestDTO;
import com.dhu.fix.modules.dispatch.dto.BatchDispatchResultDTO;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 批量派单编排。DispatchService 由 Spring 代理注入，每张工单仍独立开启自己的事务；
 * 单张版本冲突只影响该条结果，不回滚同批其他工单。
 */
@Service
public class DispatchBatchService {

    private final DispatchService dispatchService;

    public DispatchBatchService(DispatchService dispatchService) {
        this.dispatchService = dispatchService;
    }

    @OperationLog(action = "ORDER_BATCH_DISPATCH", targetType = "REPAIR_ORDER")
    public List<BatchDispatchResultDTO> batchAutoAssign(BatchDispatchRequestDTO request, Actor actor) {
        RoleGuard.requireAdmin(actor);
        List<BatchDispatchResultDTO> results = new ArrayList<>(request.getItems().size());
        for (BatchDispatchRequestDTO.Item item : request.getItems()) {
            try {
                DispatchResult result = dispatchService.autoAssign(item.getOrderId(), item.getExpectedVersion(), actor);
                results.add(new BatchDispatchResultDTO(item.getOrderId(), result.assigned(), result.outcome(),
                        result.workerId(), result.orderVersion(), result.assigned() ? "派单成功" : "未成功派单"));
            } catch (BusinessException ex) {
                results.add(new BatchDispatchResultDTO(item.getOrderId(), false, "ERROR",
                        null, null, ex.getMessage()));
            }
        }
        return results;
    }
}
