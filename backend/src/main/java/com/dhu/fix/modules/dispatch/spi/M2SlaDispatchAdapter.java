package com.dhu.fix.modules.dispatch.spi;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.dispatch.contracts.DispatchService;
import com.dhu.fix.modules.sla.spi.DispatchResult;
import com.dhu.fix.modules.sla.spi.SlaDispatchGateway;
import org.springframework.stereotype.Component;

/**
 * M2-C 契约落地：M4 SLA 超时重派命令。commandId 幂等重放由 DispatchService 保证。
 */
@Component
public class M2SlaDispatchAdapter implements SlaDispatchGateway {

    private final DispatchService dispatchService;

    public M2SlaDispatchAdapter(DispatchService dispatchService) {
        this.dispatchService = dispatchService;
    }

    @Override
    public DispatchResult reassignExpired(long orderId, long expectedVersion, String commandId, Actor actor) {
        com.dhu.fix.modules.dispatch.contracts.DispatchResult result =
                dispatchService.reassignExpired(orderId, expectedVersion, commandId, actor);
        return new DispatchResult(result.assigned(), result.workerId(),
                result.orderVersion(), result.outcome());
    }
}
