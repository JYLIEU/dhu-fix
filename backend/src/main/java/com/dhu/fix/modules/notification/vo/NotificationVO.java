package com.dhu.fix.modules.notification.vo;

import com.dhu.fix.modules.notification.entity.Notification;

import java.time.Instant;

public record NotificationVO(
        long id,
        long receiverId,
        Long orderId,
        String eventKey,
        String type,
        String content,
        boolean read,
        Instant readAt,
        Instant createdAt
) {
    public static NotificationVO from(Notification n) {
        return new NotificationVO(
                n.getId(),
                n.getReceiverId(),
                n.getOrderId(),
                n.getEventKey(),
                n.getType(),
                n.getContent(),
                n.getReadAt() != null,
                n.getReadAt(),
                n.getCreatedAt()
        );
    }
}
