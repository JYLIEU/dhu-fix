package com.dhu.fix.modules.notification.service.impl;

import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.entity.Notification;
import com.dhu.fix.modules.notification.mapper.NotificationMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * 独立通知持久化 Bean：确保 AFTER_COMMIT 阶段通过代理正确开启 REQUIRES_NEW 事务写入。
 */
@Service
public class NotificationPersistenceWriter {

    private final NotificationMapper notificationMapper;
    private final Clock clock;

    public NotificationPersistenceWriter(NotificationMapper notificationMapper, Clock clock) {
        this.notificationMapper = notificationMapper;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void persistIdempotentlyInNewTx(NotificationCommand cmd) {
        persistIdempotently(cmd);
    }

    public void persistIdempotently(NotificationCommand cmd) {
        Instant now = clock.instant();
        Notification entity = new Notification();
        entity.setReceiverId(cmd.receiverId());
        entity.setOrderId(cmd.orderId());
        entity.setEventKey(cmd.eventKey());
        entity.setType(cmd.type());
        entity.setContent(cmd.content());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            notificationMapper.insert(entity);
        } catch (DuplicateKeyException ignored) {
            // 联合唯一键 (event_key, receiver_id) 命中：幂等成功
        }
    }
}
