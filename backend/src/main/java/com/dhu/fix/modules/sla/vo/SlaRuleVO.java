package com.dhu.fix.modules.sla.vo;

import com.dhu.fix.modules.sla.entity.SlaRule;

import java.time.Instant;

public record SlaRuleVO(
        long id,
        String priority,
        int version,
        int acceptMinutes,
        int repairMinutes,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt
) {
    public static SlaRuleVO from(SlaRule r) {
        return new SlaRuleVO(
                r.getId(),
                r.getPriority(),
                r.getVersion(),
                r.getAcceptMinutes(),
                r.getRepairMinutes(),
                Boolean.TRUE.equals(r.getEnabled()),
                r.getCreatedAt(),
                r.getUpdatedAt()
        );
    }
}
