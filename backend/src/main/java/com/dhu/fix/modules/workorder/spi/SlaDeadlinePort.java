package com.dhu.fix.modules.workorder.spi;

import com.dhu.fix.modules.sla.contracts.SlaDeadline;

import java.time.Instant;

/**
 * M2 依赖 M4 的 SLA 时限快照端口。
 * M4 的 SlaRuleService 未接入时返回 null，deadline 保持为空（SLA 监控不生效），
 * 绝不伪造时限数据。
 */
public interface SlaDeadlinePort {

    /**
     * @param priority 工单优先级
     * @param phase    阶段，仅支持 M4 已定义的 ACCEPT（接单时限）与 REPAIR（维修时限）
     * @param start    阶段开始时间（UTC）
     * @return 截止时间与计算所用规则版本；无规则时返回 null
     */
    SlaDeadline resolveDeadline(String priority, String phase, Instant start);
}
