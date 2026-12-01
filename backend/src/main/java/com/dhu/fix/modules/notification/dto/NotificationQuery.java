package com.dhu.fix.modules.notification.dto;

public record NotificationQuery(
        Boolean unreadOnly,
        String type,
        Integer page,
        Integer size
) {
}
