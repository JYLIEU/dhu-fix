package com.dhu.fix.modules.workorder.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 通用状态变更请求：审核、驳回、补充资料、重新提交、撤销、转派等。
 */
public class OrderActionDTO {

    @NotNull(message = "expectedVersion 不能为空")
    private Long expectedVersion;

    @Size(max = 500, message = "原因不能超过 500 字符")
    private String reason;

    /** 转派/人工派单时的目标维修人员档案ID（worker_profile.id）。 */
    private Long targetWorkerId;

    public Long getExpectedVersion() {
        return expectedVersion;
    }

    public void setExpectedVersion(Long expectedVersion) {
        this.expectedVersion = expectedVersion;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Long getTargetWorkerId() {
        return targetWorkerId;
    }

    public void setTargetWorkerId(Long targetWorkerId) {
        this.targetWorkerId = targetWorkerId;
    }
}
