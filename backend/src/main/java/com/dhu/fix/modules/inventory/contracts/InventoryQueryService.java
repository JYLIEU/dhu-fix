package com.dhu.fix.modules.inventory.contracts;

import com.dhu.fix.common.contract.Actor;

import java.math.BigDecimal;

/**
 * M3 向 M2/M4 提供的库存成本只读查询（总体方案 9.2）。
 */
public interface InventoryQueryService {

    /**
     * 工单材料净成本（元）= Σ(领用数量 − 退库数量) × 出库时点单价。
     * 未出库领用不计入；不含人工费用。
     */
    BigDecimal cost(long orderId, Actor actor);
}
