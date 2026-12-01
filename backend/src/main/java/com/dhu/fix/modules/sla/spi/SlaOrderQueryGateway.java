package com.dhu.fix.modules.sla.spi;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * M4 SLA 定时扫描对 M2 候选工单的只读查询 SPI（对应 G1-3 / M2-A）。
 */
public interface SlaOrderQueryGateway {

    List<SlaOrderCandidate> findSlaCandidates(String status, Instant deadlineBeforeOrNull, int page, int size);

    Optional<SlaOrderCandidate> findByOrderId(long orderId);
}
