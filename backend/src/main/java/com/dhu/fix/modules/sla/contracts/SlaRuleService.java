package com.dhu.fix.modules.sla.contracts;

import java.time.Instant;

/**
 * M4 对外暴露的 SLA 时限快照计算接口（供 M2 状态流转时计算 deadline）。
 */
public interface SlaRuleService {

    SlaDeadline resolve(String priority, String phase, Instant start);
}
