package com.dhu.fix.modules.notification.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 站内通知批量标记已读请求。
 */
public record NotificationBatchReadRequest(
        @NotEmpty(message = "请选择需要标记的消息")
        @Size(max = 200, message = "单次最多标记 200 条消息")
        List<@NotNull(message = "通知 ID 不能为空") @Positive(message = "通知 ID 必须为正整数") Long> ids
) {
}
