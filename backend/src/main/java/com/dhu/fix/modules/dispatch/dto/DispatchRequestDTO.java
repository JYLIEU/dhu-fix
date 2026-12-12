package com.dhu.fix.modules.dispatch.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 自动派单/抢单请求：只要求期望版本，用于并发冲突检测。
 */
public class DispatchRequestDTO {

    @NotNull(message = "expectedVersion 不能为空")
    private Long expectedVersion;

    public Long getExpectedVersion() {
        return expectedVersion;
    }

    public void setExpectedVersion(Long expectedVersion) {
        this.expectedVersion = expectedVersion;
    }
}
