package com.dhu.fix.modules.notification.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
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
import com.dhu.fix.modules.notification.vo.NotificationBatchReadVO;
import com.dhu.fix.modules.notification.vo.NotificationVO;
import com.dhu.fix.modules.workorder.contracts.WorkOrderQueryService;
import com.dhu.fix.modules.workorder.vo.OrderView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class NotificationServiceImpl implements NotificationService, NotificationQueryService {

    private static final Logger log = LoggerFactory.getLogger(NotificationServiceImpl.class);
    private static final int MAX_BATCH_READ_SIZE = 200;
    private static final Set<String> WORKER_ACTIVE_STATUSES = Set.of("ASSIGNED", "PROCESSING", "TO_ACCEPT");

    private final ApplicationEventPublisher eventPublisher;
    private final NotificationPersistenceWriter persistenceWriter;
    private final NotificationMapper notificationMapper;
    private final Clock clock;
    private final ObjectProvider<WorkOrderQueryService> workOrderQueryServiceProvider;

    public NotificationServiceImpl(ApplicationEventPublisher eventPublisher,
                                   NotificationPersistenceWriter persistenceWriter,
                                   NotificationMapper notificationMapper,
                                   Clock clock) {
        this(eventPublisher, persistenceWriter, notificationMapper, clock, null);
    }

    @Autowired
    public NotificationServiceImpl(ApplicationEventPublisher eventPublisher,
                                   NotificationPersistenceWriter persistenceWriter,
                                   NotificationMapper notificationMapper,
                                   Clock clock,
                                   ObjectProvider<WorkOrderQueryService> workOrderQueryServiceProvider) {
        this.eventPublisher = eventPublisher;
        this.persistenceWriter = persistenceWriter;
        this.notificationMapper = notificationMapper;
        this.clock = clock;
        this.workOrderQueryServiceProvider = workOrderQueryServiceProvider;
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
        if (total == 0) {
            return PageResult.of(List.of(), 0L, pq.page(), pq.size());
        }
        List<Notification> rows = notificationMapper.selectByReceiver(userId, safeQuery, pq.offset(), pq.size());
        Map<Long, OrderAccessSummary> accessMap = resolveOrderAccessMap(rows, actor);
        List<NotificationVO> records = rows.stream()
                .map(row -> toVO(row, accessMap.get(row.getOrderId())))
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
        OrderAccessSummary summary = existing.getOrderId() == null
                ? null
                : resolveOrderAccessMap(List.of(existing), actor).get(existing.getOrderId());
        return toVO(existing, summary);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public NotificationBatchReadVO markBatchRead(List<Long> notificationIds, Actor actor) {
        long userId = requireUserId(actor);
        if (notificationIds == null || notificationIds.isEmpty()) {
            throw new BusinessException(400, "请选择需要标记的消息");
        }
        if (notificationIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new BusinessException(400, "通知 ID 必须为有效的正整数");
        }
        List<Long> distinctIds = notificationIds.stream().distinct().toList();
        if (distinctIds.size() > MAX_BATCH_READ_SIZE) {
            throw new BusinessException(400, "单次最多标记 " + MAX_BATCH_READ_SIZE + " 条消息");
        }
        long ownedCount = notificationMapper.countOwnedByIds(userId, distinctIds);
        if (ownedCount != distinctIds.size()) {
            throw new BusinessException(404, "存在无权操作或不存在的通知");
        }
        int updated = notificationMapper.markBatchRead(userId, distinctIds, clock.instant());
        long unreadCount = notificationMapper.countUnread(userId);
        return new NotificationBatchReadVO(updated, unreadCount);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public NotificationBatchReadVO markAllRead(Actor actor) {
        long userId = requireUserId(actor);
        int updated = notificationMapper.markAllRead(userId, clock.instant());
        long unreadCount = notificationMapper.countUnread(userId);
        return new NotificationBatchReadVO(updated, unreadCount);
    }

    private NotificationVO toVO(Notification row, OrderAccessSummary summary) {
        if (summary == null) {
            return NotificationVO.from(row);
        }
        return NotificationVO.from(row, summary.orderAccessible(), summary.orderStatus(), summary.workerTaskAccessible());
    }

    private Map<Long, OrderAccessSummary> resolveOrderAccessMap(List<Notification> rows, Actor actor) {
        WorkOrderQueryService queryService = workOrderQueryServiceProvider == null
                ? null
                : workOrderQueryServiceProvider.getIfAvailable();
        if (queryService == null || rows.isEmpty()) {
            return Map.of();
        }
        boolean workerOnly = RoleGuard.hasAny(actor, RoleCodes.WORKER)
                && !RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN, RoleCodes.LOGISTICS_ADMIN);
        Map<Long, OrderAccessSummary> result = new LinkedHashMap<>();
        for (Notification row : rows) {
            Long orderId = row.getOrderId();
            if (orderId == null || result.containsKey(orderId)) {
                continue;
            }
            try {
                OrderView view = queryService.getDetail(orderId, actor);
                boolean workerTaskAccessible = workerOnly
                        && view.getWorker() != null
                        && Objects.equals(view.getWorker().getUserId(), actor.userId())
                        && WORKER_ACTIVE_STATUSES.contains(view.getStatus());
                result.put(orderId, new OrderAccessSummary(true, view.getStatus(), workerTaskAccessible));
            } catch (BusinessException ex) {
                if (ex.getCode() == 403 || ex.getCode() == 404) {
                    result.put(orderId, new OrderAccessSummary(false, null, false));
                } else {
                    log.debug("Unexpected business error checking notification order access, orderId={}", orderId, ex);
                }
            } catch (Exception ex) {
                log.debug("Failed to resolve notification order access, orderId={}", orderId, ex);
            }
        }
        return result;
    }

    private long requireUserId(Actor actor) {
        if (actor == null || actor.userId() == null) {
            throw new BusinessException(401, "未登录");
        }
        return actor.userId();
    }

    private record OrderAccessSummary(Boolean orderAccessible, String orderStatus, Boolean workerTaskAccessible) {
    }
}
