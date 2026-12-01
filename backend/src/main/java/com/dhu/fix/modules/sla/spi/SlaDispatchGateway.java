package com.dhu.fix.modules.sla.spi;

import com.dhu.fix.common.contract.Actor;

/**
 * M4 SLA 接单超时自动重派对 M2 调度服务的 SPI（对应 G1-5 / M2-C）。
 */
public interface SlaDispatchGateway {

    DispatchResult reassignExpired(long orderId, long expectedVersion, String commandId, Actor actor);
}
