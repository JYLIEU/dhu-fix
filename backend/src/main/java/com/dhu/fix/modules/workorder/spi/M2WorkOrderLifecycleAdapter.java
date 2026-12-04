package com.dhu.fix.modules.workorder.spi;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.modules.evaluation.spi.WorkOrderLifecycleGateway;
import com.dhu.fix.modules.workorder.contracts.WorkOrderQueryService;
import com.dhu.fix.modules.workorder.contracts.WorkOrderService;
import org.springframework.stereotype.Component;

/**
 * 把 M2 的工单生命周期能力适配到 M4 的 WorkOrderLifecycleGateway 端口。
 * M4 验收/返修在同一事务内先锁工单行，再写入自己的验收记录。
 */
@Component
public class M2WorkOrderLifecycleAdapter implements WorkOrderLifecycleGateway {

    private final WorkOrderService workOrderService;
    private final WorkOrderQueryService workOrderQueryService;

    public M2WorkOrderLifecycleAdapter(WorkOrderService workOrderService,
                                       WorkOrderQueryService workOrderQueryService) {
        this.workOrderService = workOrderService;
        this.workOrderQueryService = workOrderQueryService;
    }

    @Override
    public OrderSnapshot lockForBusiness(long orderId, Actor actor) {
        return workOrderService.lockForBusiness(orderId, actor);
    }

    @Override
    public OrderSnapshot requireVisible(long orderId, Actor actor) {
        return workOrderQueryService.requireVisible(orderId, actor);
    }
}
