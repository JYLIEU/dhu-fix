package com.dhu.fix.modules.dispatch.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 自动派单/抢单请求：只要求期望版本，用于并发冲突检测。
 * commandId 可选，用于返修重新派单等命令型入口的幂等重放。
 */
public class DispatchRequestDTO {

    @NotNull(message = "expectedVersion 不能为空")
    private Long expectedVersion;

    @Size(max = 128, message = "commandId 长度不能超过 128")
    private String commandId;

    public Long getExpectedVersion() {
        return expectedVersion;
    }

    public void setExpectedVersion(Long expectedVersion) {
        this.expectedVersion = expectedVersion;
    }

    public String getCommandId() {
        return commandId;
    }

    public void setCommandId(String commandId) {
        this.commandId = commandId;
    }
}
