package com.dhu.fix.modules.notification.spi;

import java.time.Instant;
import java.util.List;

/**
 * M4 对 M2 order_flow 水位线补扫的 SPI 端口（对应 G1-4 / M2-B）。
 */
public interface OrderFlowQueryGateway {

    long findFlowIdWatermarkSince(Instant since);

    List<OrderFlowView> listFlowsAfter(long scanFrom, int limit);
}
