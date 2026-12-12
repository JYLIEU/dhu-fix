package com.dhu.fix.modules.notification.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageQuery;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.contracts.NotificationService;
import com.dhu.fix.modules.notification.dto.NotificationQuery;
import com.dhu.fix.modules.notification.entity.Notification;
import com.dhu.fix.modules.notification.event.OrderNotificationDomainEvent;
import com.dhu.fix.modules.notification.mapper.NotificationMapper;
import com.dhu.fix.modules.notification.service.NotificationQueryService;
import com.dhu.fix.modules.notification.vo.NotificationVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.util.List;
import java.util.Objects;

@Service
public class NotificationServiceImpl implements NotificationService, NotificationQueryService {

    private static final Logger log = LoggerFactory.getLogger(NotificationServiceImpl.class);

    private final ApplicationEventPublisher eventPublisher;
    private final NotificationPersistenceWriter persistenceWriter;
    private final NotificationMapper notificationMapper;
    private final Clock clock;

    public NotificationServiceImpl(ApplicationEventPublisher eventPublisher,
                                   NotificationPersistenceWriter persistenceWriter,
                                   NotificationMapper notificationMapper,
                                   Clock clock) {
        this.eventPublisher = eventPublisher;
        this.persistenceWriter = persistenceWriter;
        this.notificationMapper = notificationMapper;
        this.clock = clock;
    }

    @Override
    public void publish(NotificationCommand command) {
        if (command == null) {
            throw new IllegalArgumentException("通知命令不能为空");
        }
        if (!StringUtils.hasText(command.eventKey())) {
            throw new IllegalArgumentException("通知 eventKey 不能为空");
        }
        if (!StringUtils.hasText(command.type())) {
            throw new IllegalArgumentException("通知类型不能为空");
        }
        if (!StringUtils.hasText(command.content())) {
            throw new IllegalArgumentException("通知内容不能为空");
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            eventPublisher.publishEvent(new OrderNotificationDomainEvent(command));
        } else {
            persistenceWriter.persistIdempotently(command);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAfterCommit(OrderNotificationDomainEvent event) {
        try {
            persistenceWriter.persistIdempotentlyInNewTx(event.command());
        } catch (Exception ex) {
            log.error("Failed to persist notification after commit, eventKey={}",
                    event.command().eventKey(), ex);
        }
    }

    public void persistIdempotently(NotificationCommand command) {
        persistenceWriter.persistIdempotently(command);
    }

    @Override
    public PageResult<NotificationVO> listMyNotifications(NotificationQuery query, Actor actor) {
        long userId = requireUserId(actor);
        NotificationQuery safeQuery = query == null ? new NotificationQuery(null, null, 1, 20) : query;
        PageQuery pq = PageQuery.of(safeQuery.page(), safeQuery.size());
        long total = notificationMapper.countByReceiver(userId, safeQuery);
        List<NotificationVO> records = total == 0
                ? List.of()
                : notificationMapper.selectByReceiver(userId, safeQuery, pq.offset(), pq.size())
                        .stream()
                        .map(NotificationVO::from)
                        .toList();
        return PageResult.of(records, total, pq.page(), pq.size());
    }

    @Override
    public long countMyUnread(Actor actor) {
        return notificationMapper.countUnread(requireUserId(actor));
    }

    @Override
    public NotificationVO markRead(long notificationId, Actor actor) {
        long userId = requireUserId(actor);
        Notification existing = notificationMapper.selectById(notificationId);
        if (existing == null || !Objects.equals(existing.getReceiverId(), userId)) {
            throw new BusinessException(404, "通知不存在");
        }
        if (existing.getReadAt() == null) {
            notificationMapper.markReadIfUnread(notificationId, userId, clock.instant());
            existing = notificationMapper.selectById(notificationId);
        }
        return NotificationVO.from(existing);
    }

    private long requireUserId(Actor actor) {
        if (actor == null || actor.userId() == null) {
            throw new BusinessException(401, "未登录");
        }
        return actor.userId();
    }
}
