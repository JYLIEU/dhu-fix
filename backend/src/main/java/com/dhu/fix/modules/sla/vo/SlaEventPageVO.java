package com.dhu.fix.modules.sla.vo;

import com.dhu.fix.common.result.PageResult;

import java.util.List;

public record SlaEventPageVO(
        List<SlaEventVO> records,
        long total,
        long page,
        long size,
        boolean schedulingEnabled,
        boolean localAcceptanceEnabled
) {
    public static SlaEventPageVO from(PageResult<SlaEventVO> page, boolean schedulingEnabled, boolean localAcceptanceEnabled) {
        return new SlaEventPageVO(page.records(), page.total(), page.page(), page.size(), schedulingEnabled, localAcceptanceEnabled);
    }
}
