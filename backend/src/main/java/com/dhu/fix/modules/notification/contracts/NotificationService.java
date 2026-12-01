package com.dhu.fix.modules.notification.contracts;

/**
 * M4 对外暴露的站内消息发布接口。
 */
public interface NotificationService {

    void publish(NotificationCommand command);
}
