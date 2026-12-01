package com.dhu.fix.modules.notification.contracts;

public record NotificationCommand(
        String eventKey,
        long receiverId,
        Long orderId,
        String type,
        String content
) {
}
