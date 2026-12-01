package com.dhu.fix.modules.notification.event;

import com.dhu.fix.modules.notification.contracts.NotificationCommand;

public record OrderNotificationDomainEvent(NotificationCommand command) {
}
