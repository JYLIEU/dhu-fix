package com.dhu.fix.modules.notification.vo;

/**
 * 站内通知批量标记已读或全部已读结果。
 */
public record NotificationBatchReadVO(
        int updatedCount,
        long unreadCount
) {
}
