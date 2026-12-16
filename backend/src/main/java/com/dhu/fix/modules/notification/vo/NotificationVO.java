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
        Instant createdAt,
        Boolean orderAccessible,
        String orderStatus,
        Boolean workerTaskAccessible
) {
    public NotificationVO(long id,
                          long receiverId,
                          Long orderId,
                          String eventKey,
                          String type,
                          String content,
                          boolean read,
                          Instant readAt,
                          Instant createdAt) {
        this(id, receiverId, orderId, eventKey, type, content, read, readAt, createdAt, null, null, null);
    }

    public static NotificationVO from(Notification n) {
        return from(n, null, null, null);
    }

    public static NotificationVO from(Notification n,
                                      Boolean orderAccessible,
                                      String orderStatus,
                                      Boolean workerTaskAccessible) {
        return new NotificationVO(
                n.getId(),
                n.getReceiverId(),
                n.getOrderId(),
                n.getEventKey(),
                n.getType(),
                n.getContent(),
                n.getReadAt() != null,
                n.getReadAt(),
                n.getCreatedAt(),
                orderAccessible,
                orderStatus,
                workerTaskAccessible
        );
    }
}
