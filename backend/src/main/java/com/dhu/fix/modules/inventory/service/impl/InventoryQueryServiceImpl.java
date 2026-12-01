package com.dhu.fix.modules.inventory.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.inventory.contracts.InventoryQueryService;
import com.dhu.fix.modules.inventory.mapper.MaterialRequestDetailMapper;
import com.dhu.fix.modules.maintenance.support.OrderAccessGuard;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
public class InventoryQueryServiceImpl implements InventoryQueryService {

    private final MaterialRequestDetailMapper detailMapper;
    private final OrderAccessGuard accessGuard;

    public InventoryQueryServiceImpl(MaterialRequestDetailMapper detailMapper,
                                     OrderAccessGuard accessGuard) {
        this.detailMapper = detailMapper;
        this.accessGuard = accessGuard;
    }

    @Override
    public BigDecimal cost(long orderId, Actor actor) {
        accessGuard.requireVisible(orderId, actor);
        BigDecimal cost = detailMapper.sumNetCostByOrder(orderId);
        return cost == null ? BigDecimal.ZERO : cost;
    }
}
