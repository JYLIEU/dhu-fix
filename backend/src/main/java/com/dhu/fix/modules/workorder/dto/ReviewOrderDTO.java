package com.dhu.fix.modules.workorder.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 审核请求：通过 / 驳回 / 要求补充资料。
 */
public class ReviewOrderDTO {

    @NotNull(message = "expectedVersion 不能为空")
    private Long expectedVersion;

    /** APPROVE / REJECT / REQUEST_INFO */
    @NotBlank(message = "审核结论不能为空")
    private String decision;

    @Size(max = 500, message = "原因不能超过 500 字符")
    private String reason;

    public Long getExpectedVersion() {
        return expectedVersion;
    }

    public void setExpectedVersion(Long expectedVersion) {
        this.expectedVersion = expectedVersion;
    }

    public String getDecision() {
        return decision;
    }

    public void setDecision(String decision) {
        this.decision = decision;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
