package com.dhu.fix.modules.evaluation.spi;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;

/**
 * M4 验收/评价子模块对 M2 工单生命周期只读及行锁前置查询的 SPI 端口。
 * 真实实现由 M2 接入；未接入时通过 ObjectProvider 返回 503，不在 src/main 内放置替身。
 */
public interface WorkOrderLifecycleGateway {

    OrderSnapshot lockForBusiness(long orderId, Actor actor);

    OrderSnapshot requireVisible(long orderId, Actor actor);
}
