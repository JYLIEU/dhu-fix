package com.dhu.fix.modules.sla.service.impl;

import com.dhu.fix.modules.notification.task.OrderFlowNotificationCompensator;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageQuery;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.contracts.NotificationService;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.sla.dto.SlaEventQuery;
import com.dhu.fix.modules.sla.dto.SlaRuleUpdateRequest;
import com.dhu.fix.modules.sla.entity.SlaEvent;
import com.dhu.fix.modules.sla.enums.SlaEventStatus;
import com.dhu.fix.modules.sla.enums.SlaEventType;
import com.dhu.fix.modules.sla.mapper.SlaEventMapper;
import com.dhu.fix.modules.sla.service.SlaAdminService;
import com.dhu.fix.modules.sla.service.SlaEventService;
import com.dhu.fix.modules.sla.spi.DispatchResult;
import com.dhu.fix.modules.sla.spi.SlaDispatchGateway;
import com.dhu.fix.modules.sla.spi.SlaOrderCandidate;
import com.dhu.fix.modules.sla.spi.SlaOrderQueryGateway;
import com.dhu.fix.modules.sla.vo.SlaEventVO;
import com.dhu.fix.modules.sla.vo.SlaRuleVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class SlaEventServiceImpl implements SlaEventService, SlaAdminService {

    private static final Logger log = LoggerFactory.getLogger(SlaEventServiceImpl.class);
    private static final int SCAN_PAGE_SIZE = 100;
    private static final int MAX_TRANSIENT_RETRIES = 3;
    private static final Duration TO_ASSIGN_INTERVAL = Duration.ofHours(4);
    private static final Duration TO_ACCEPT_INTERVAL = Duration.ofHours(24);
    private static final Actor SYSTEM_ACTOR = new Actor(null, Set.of(), true);
    private static final Pattern PERIODIC_VERSION_PATTERN = Pattern.compile(":v(\\d+):w\\d+:");

    private final SlaEventMapper slaEventMapper;
    private final SlaRuleServiceImpl slaRuleService;
    private final ObjectProvider<SlaOrderQueryGateway> orderQueryGatewayProvider;
    private final ObjectProvider<SlaDispatchGateway> dispatchGatewayProvider;
    private final ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider;
    private final NotificationService notificationService;
    private final OrderFlowNotificationCompensator flowNotifications;

    public SlaEventServiceImpl(SlaEventMapper slaEventMapper,
                               SlaRuleServiceImpl slaRuleService,
                               ObjectProvider<SlaOrderQueryGateway> orderQueryGatewayProvider,
                               ObjectProvider<SlaDispatchGateway> dispatchGatewayProvider,
                               ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider,
                               NotificationService notificationService,
                               OrderFlowNotificationCompensator flowNotifications) {
        this.slaEventMapper = slaEventMapper;
        this.slaRuleService = slaRuleService;
        this.orderQueryGatewayProvider = orderQueryGatewayProvider;
        this.dispatchGatewayProvider = dispatchGatewayProvider;
        this.directoryGatewayProvider = directoryGatewayProvider;
        this.notificationService = notificationService;
        this.flowNotifications = flowNotifications;
    }

    @Override
    public void scanAcceptTimeouts(Instant now) {
        scanDeadlineCandidates("ASSIGNED", SlaEventType.ACCEPT_TIMEOUT, now);
    }

    @Override
    public void scanRepairTimeouts(Instant now) {
        scanDeadlineCandidates("PROCESSING", SlaEventType.REPAIR_TIMEOUT, now);
    }

    @Override
    public void scanToAssignReminders(Instant now) {
        scanPeriodicReminders("TO_ASSIGN", SlaEventType.TO_ASSIGN_REMIND, TO_ASSIGN_INTERVAL, now);
    }

    @Override
    public void scanToAcceptReminders(Instant now) {
        scanPeriodicReminders("TO_ACCEPT", SlaEventType.TO_ACCEPT_REMIND, TO_ACCEPT_INTERVAL, now);
    }

    @Override
    public void processDueEvents(Instant now) {
        Instant queryNow = now.truncatedTo(ChronoUnit.MILLIS);
        List<SlaEvent> dueEvents = slaEventMapper.selectDueOrStuckEvents(
                queryNow, queryNow.minus(5, ChronoUnit.MINUTES), 100);
        for (SlaEvent event : dueEvents) {
            executeClaimedEvent(event, queryNow);
        }
        if (!dueEvents.isEmpty()) {
            log.info("SLA due events processed: tickUtc={}, candidateCount={}", queryNow, dueEvents.size());
        }
    }

    public void executeClaimedEvent(SlaEvent event, Instant now) {
        Instant safeNow = now.truncatedTo(ChronoUnit.MILLIS);
        int claimed = slaEventMapper.claimForProcessing(
                event.getId(), safeNow, safeNow.minus(5, ChronoUnit.MINUTES));
        if (claimed != 1) {
            return;
        }
        long campusId = 0L;
        try {
            SlaOrderQueryGateway gateway = orderQueryGatewayProvider.getIfAvailable();
            if (gateway == null) {
                throw new BusinessException(503, "M2 工单查询服务尚未接入");
            }
            Optional<SlaOrderCandidate> orderOpt = gateway.findByOrderId(event.getOrderId());
            if (orderOpt.isEmpty()) {
                markTerminalWithLease(event, SlaEventStatus.SKIPPED_CONFLICT.name(), safeNow);
                return;
            }
            SlaOrderCandidate order = orderOpt.get();
            campusId = order.campusId();
            if (SlaEventType.ACCEPT_TIMEOUT.name().equals(event.getEventType())) {
                handleAcceptTimeoutExecution(event, order, safeNow);
            } else {
                handleNotificationOnlyEvent(event, order, campusId, safeNow);
            }
        } catch (Exception ex) {
            int nextRetry = (event.getRetryCount() == null ? 0 : event.getRetryCount()) + 1;
            String errMsg = truncateError(ex);
            if (nextRetry < MAX_TRANSIENT_RETRIES) {
                Instant backoffUntil = safeNow.plus(1L << nextRetry, ChronoUnit.MINUTES);
                if (slaEventMapper.markRetryWait(event.getId(), nextRetry, backoffUntil, errMsg, safeNow, safeNow) != 1) {
                    log.warn("SLA event lease lost before markRetryWait, eventKey={}, claimedAt={}",
                            event.getEventKey(), safeNow);
                }
            } else {
                if (slaEventMapper.markFailed(event.getId(), nextRetry, errMsg, safeNow, safeNow) != 1) {
                    log.warn("SLA event lease lost before markFailed; skipping failure alert, eventKey={}, claimedAt={}",
                            event.getEventKey(), safeNow);
                    return;
                }
                try {
                    notifyLogisticsAdmins(campusId, event.getOrderId(),
                            "sla:failed:" + event.getEventKey(),
                            "工单 #" + event.getOrderId() + " 超时处置记录(" + event.getEventType() + ")连续执行失败 3 次，请人工排查。");
                } catch (Exception notifyEx) {
                    log.warn("Failed to notify admins after SLA event exhausted retries, eventKey={}",
                            event.getEventKey(), notifyEx);
                }
            }
        }
    }

    @Override
    public List<SlaRuleVO> listRules(String priority, Boolean enabledOnly, Actor actor) {
        return slaRuleService.listRules(priority, enabledOnly, actor);
    }

    @Override
    public SlaRuleVO publishNewVersion(SlaRuleUpdateRequest req, Actor actor) {
        return slaRuleService.publishNewVersion(req, actor);
    }

    @Override
    public PageResult<SlaEventVO> listEvents(SlaEventQuery query, Actor actor) {
        RoleGuard.requireAdmin(actor);
        SlaEventQuery safeQuery = query == null ? new SlaEventQuery(null, null, null, null, 1, 20, null) : query;
        boolean allCampusAccess = RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN);
        List<Long> allowedCampuses = List.of();
        if (!allCampusAccess) {
            IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
            allowedCampuses = directory == null ? List.of() : directory.listCampusIds(actor.userId());
            if (allowedCampuses == null) {
                allowedCampuses = List.of();
            }
            if (safeQuery.campusId() != null && !allowedCampuses.contains(safeQuery.campusId())) {
                throw new BusinessException(403, "无权查看非管辖校区的超时处置记录");
            }
            if (allowedCampuses.isEmpty()) {
                PageQuery pq = PageQuery.of(safeQuery.page(), safeQuery.size());
                return PageResult.of(List.of(), 0L, pq.page(), pq.size());
            }
        }
        PageQuery pq = PageQuery.of(safeQuery.page(), safeQuery.size());
        long total = slaEventMapper.countByQuery(safeQuery, allCampusAccess, allowedCampuses);
        List<SlaEventVO> records = total == 0
                ? List.of()
                : slaEventMapper.selectByQuery(safeQuery, allCampusAccess, allowedCampuses, pq.offset(), pq.size())
                        .stream()
                        .map(SlaEventVO::from)
                        .toList();
        return PageResult.of(records, total, pq.page(), pq.size());
    }

    private void scanDeadlineCandidates(String status, SlaEventType eventType, Instant now) {
        SlaOrderQueryGateway gateway = orderQueryGatewayProvider.getIfAvailable();
        if (gateway == null) {
            return;
        }
        int page = 1;
        while (true) {
            List<SlaOrderCandidate> batch = gateway.findSlaCandidates(status, now, page, SCAN_PAGE_SIZE);
            if (batch == null || batch.isEmpty()) {
                break;
            }
            for (SlaOrderCandidate order : batch) {
                if (order.deadline() == null || order.deadline().isAfter(now)) {
                    continue;
                }
                registerDeadlineEvent(order, eventType, now);
            }
            if (batch.size() < SCAN_PAGE_SIZE) {
                break;
            }
            page++;
        }
    }

    public SlaEventVO deadlineEvent(SlaOrderCandidate order, SlaEventType type) {
        SlaEvent event = slaEventMapper.findByEventKey(deadlineEventKey(order, type));
        return event == null ? null : SlaEventVO.from(event);
    }

    public SlaEventVO processDeadlineEvent(SlaOrderCandidate order, SlaEventType type, Instant now) {
        registerDeadlineEvent(order, type, now);
        String key = deadlineEventKey(order, type);
        executeClaimedEvent(slaEventMapper.findByEventKey(key), now);
        return SlaEventVO.from(slaEventMapper.findByEventKey(key));
    }

    private void registerDeadlineEvent(SlaOrderCandidate order, SlaEventType type, Instant now) {
        registerEventIdempotently(order.orderId(), Math.max(1, order.repairRound()),
                deadlineEventKey(order, type), order.version(), type, order.deadline(), now);
    }

    private String deadlineEventKey(SlaOrderCandidate order, SlaEventType type) {
        return order.orderId() + ":" + Math.max(1, order.repairRound()) + ":" + order.version() + ":" + type.name();
    }

    private void scanPeriodicReminders(String status, SlaEventType eventType, Duration interval, Instant now) {
        SlaOrderQueryGateway gateway = orderQueryGatewayProvider.getIfAvailable();
        if (gateway == null) {
            return;
        }
        int page = 1;
        while (true) {
            List<SlaOrderCandidate> batch = gateway.findSlaCandidates(status, null, page, SCAN_PAGE_SIZE);
            if (batch == null || batch.isEmpty()) {
                break;
            }
            for (SlaOrderCandidate order : batch) {
                if (order.phaseStartedAt() == null) {
                    continue;
                }
                long elapsedSeconds = Duration.between(order.phaseStartedAt(), now).getSeconds();
                long window = elapsedSeconds / interval.getSeconds();
                if (window < 1) {
                    continue;
                }
                int round = Math.max(1, order.repairRound());
                Instant thresholdDeadline = order.phaseStartedAt().plus(interval.multipliedBy(window));
                String key = order.orderId() + ":" + round + ":v" + order.version() + ":w" + window + ":" + eventType.name();
                registerEventIdempotently(order.orderId(), round, key, window, eventType, thresholdDeadline, now);
            }
            if (batch.size() < SCAN_PAGE_SIZE) {
                break;
            }
            page++;
        }
    }

    private void registerEventIdempotently(long orderId, int round, String eventKey, long phaseVersion,
                                           SlaEventType type, Instant deadline, Instant now) {
        Instant dbNow = now.truncatedTo(ChronoUnit.MILLIS);
        SlaEvent event = new SlaEvent();
        event.setOrderId(orderId);
        event.setRepairRound(round);
        event.setEventKey(eventKey);
        event.setPhaseVersion(phaseVersion);
        event.setEventType(type.name());
        event.setStatus(SlaEventStatus.PENDING.name());
        event.setRetryCount(0);
        event.setNextRetryAt(dbNow);
        event.setDeadline(deadline == null ? dbNow : deadline.truncatedTo(ChronoUnit.MILLIS));
        event.setDetectedAt(dbNow);
        event.setCreatedAt(dbNow);
        event.setUpdatedAt(dbNow);
        try {
            slaEventMapper.insert(event);
        } catch (DuplicateKeyException ignored) {
            // 同一阶段版本/窗口已登记，幂等跳过
        }
    }

    private void handleAcceptTimeoutExecution(SlaEvent event, SlaOrderCandidate order, Instant now) {
        SlaDispatchGateway dispatchGateway = dispatchGatewayProvider.getIfAvailable();
        if (dispatchGateway == null) {
            throw new BusinessException(503, "M2 超时重派服务尚未接入");
        }
        if (order.version() == event.getPhaseVersion()
                && (!"ASSIGNED".equals(order.status()) || !matchesDeadline(event, order, now))) {
            markTerminalWithLease(event, SlaEventStatus.SKIPPED_CONFLICT.name(), now);
            return;
        }
        DispatchResult result = dispatchGateway.reassignExpired(
                event.getOrderId(), event.getPhaseVersion(), event.getEventKey(), SYSTEM_ACTOR);

        if (order.version() == event.getPhaseVersion()
                && (result.assigned() || "NO_CANDIDATE".equals(result.outcome()))) {
            deliverRequeueNotifications(event, order);
        }
        if (result.assigned()) {
            // 重试复用原调度命令。若接单等动作已推进工单，无需再催原接收人接单。
            if (result.orderVersion() == null || order.version() <= result.orderVersion()) {
                IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
                OptionalLong workerUserId = directory == null || result.workerId() == null
                        ? OptionalLong.empty() : directory.findUserIdByWorkerId(result.workerId());
                if (workerUserId.isEmpty()) {
                    throw new BusinessException(503, "未解析到有效的超时重派接收人");
                }
                notificationService.publish(OrderFlowNotificationCompensator.timeoutAssignment(
                        event.getOrderId(), event.getEventKey(), workerUserId.getAsLong()));
            }
            markTerminalWithLease(event, SlaEventStatus.REASSIGNED.name(), now);
        } else if ("MAX_RETRY_EXCEEDED".equals(result.outcome())) {
            int delivered;
            try {
                delivered = notifyLogisticsAdmins(order.campusId(), event.getOrderId(),
                        "sla:escalate:" + event.getEventKey(),
                        "工单 #" + event.getOrderId() + " 已达重派上限，请人工介入调度。");
            } catch (Exception ex) {
                if (event.getRetryCount() != null && event.getRetryCount() + 1 >= MAX_TRANSIENT_RETRIES) {
                    log.warn("SLA escalation notification incomplete, eventKey={}", event.getEventKey(), ex);
                    markEscalatedWithLease(event, "通知投递重试已耗尽，请核对站内消息", now);
                    return;
                }
                throw ex;
            }
            if (delivered == 0) {
                markEscalatedWithLease(event, "通知未投递：该校区无有效后勤管理员", now);
            } else {
                markTerminalWithLease(event, SlaEventStatus.ESCALATED.name(), now);
            }
        } else if ("CONFLICT".equals(result.outcome()) || "ALREADY_ACCEPTED".equals(result.outcome())) {
            markTerminalWithLease(event, SlaEventStatus.SKIPPED_CONFLICT.name(), now);
        } else if ("NO_CANDIDATE".equals(result.outcome())) {
            int delivered = notifyLogisticsAdmins(order.campusId(), event.getOrderId(),
                    "sla:no_candidate:" + event.getEventKey(),
                    "工单 #" + event.getOrderId() + " 接单超时且自动重派未匹配到候选人，请人工处理。");
            markTerminalWithLease(event,
                    delivered > 0 ? SlaEventStatus.NOTIFIED.name() : SlaEventStatus.ESCALATED.name(),
                    now);
        } else {
            throw new IllegalStateException("未知超时重派结果：" + result.outcome());
        }
    }

    private void deliverRequeueNotifications(SlaEvent event, SlaOrderCandidate order) {
        // M2 validated this version and wrote the release at the following version.
        // For a replay after the version advanced, compensation uses the committed old_worker_id.
        try {
            if (!flowNotifications.deliverTimeoutRequeue(
                    event.getOrderId(), event.getPhaseVersion() + 1, order.campusId(), order.workerId())) {
                log.warn("SLA requeue notifications incomplete; order-flow compensation can retry, eventKey={}",
                        event.getEventKey());
            }
        } catch (Exception ex) {
            log.warn("SLA requeue notifications deferred to order-flow compensation, eventKey={}", event.getEventKey(), ex);
        }
    }

    private void handleNotificationOnlyEvent(SlaEvent event, SlaOrderCandidate order, long campusId, Instant now) {
        String type = event.getEventType();
        if (!isOrderStillInTargetPhase(event, order, type)
                || (SlaEventType.REPAIR_TIMEOUT.name().equals(type) && !matchesDeadline(event, order, now))) {
            markTerminalWithLease(event, SlaEventStatus.SKIPPED_CONFLICT.name(), now);
            return;
        }
        int delivered = 0;
        if (SlaEventType.REPAIR_TIMEOUT.name().equals(type)) {
            if (order.workerId() != null) {
                IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
                if (directory != null) {
                    OptionalLong workerUid = directory.findUserIdByWorkerId(order.workerId());
                    if (workerUid.isPresent()) {
                        notificationService.publish(new NotificationCommand(
                                "sla:remind:" + event.getEventKey(),
                                workerUid.getAsLong(),
                                event.getOrderId(),
                                "SLA_ALERT",
                                "工单 #" + event.getOrderId() + " 维修已超时，请尽快推进或说明进展。"
                        ));
                        delivered++;
                    }
                }
            }
            delivered += notifyLogisticsAdmins(campusId, event.getOrderId(),
                    "sla:remind:" + event.getEventKey(),
                    "工单 #" + event.getOrderId() + " 维修阶段已超时，请关注处理进度。");
            if (delivered == 0) {
                throw new BusinessException(503, "未解析到有效的维修超时提醒接收人");
            }
        } else if (SlaEventType.TO_ASSIGN_REMIND.name().equals(type)) {
            delivered += notifyLogisticsAdmins(campusId, event.getOrderId(),
                    "sla:remind:" + event.getEventKey(),
                    "工单 #" + event.getOrderId() + " 待派单已超过 " + (event.getPhaseVersion() * 4) + " 小时，请及时调度。");
            if (delivered == 0) {
                throw new BusinessException(503, "未解析到有效的待派单提醒接收人");
            }
        } else if (SlaEventType.TO_ACCEPT_REMIND.name().equals(type)) {
            if (order.reporterId() == null) {
                throw new IllegalStateException("工单缺少报修人，无法发送待验收提醒");
            }
            notificationService.publish(new NotificationCommand(
                    "sla:remind:" + event.getEventKey(),
                    order.reporterId(),
                    event.getOrderId(),
                    "SLA_ALERT",
                    "工单 #" + event.getOrderId() + " 已维修完成等待您验收超过 " + (event.getPhaseVersion() * 24) + " 小时，请及时验收。"
            ));
            delivered++;
        } else {
            throw new IllegalStateException("未知 SLA 事件类型：" + type);
        }
        markTerminalWithLease(event, SlaEventStatus.NOTIFIED.name(), now);
    }

    private void markTerminalWithLease(SlaEvent event, String status, Instant claimedAt) {
        if (slaEventMapper.markTerminal(event.getId(), status, claimedAt, claimedAt) != 1) {
            log.warn("SLA event lease lost before markTerminal, eventKey={}, targetStatus={}, claimedAt={}",
                    event.getEventKey(), status, claimedAt);
        }
    }

    private void markEscalatedWithLease(SlaEvent event, String lastError, Instant claimedAt) {
        if (slaEventMapper.markEscalated(event.getId(), lastError, claimedAt, claimedAt) != 1) {
            log.warn("SLA event lease lost before markEscalated, eventKey={}, claimedAt={}",
                    event.getEventKey(), claimedAt);
        }
    }

    private boolean matchesDeadline(SlaEvent event, SlaOrderCandidate order, Instant now) {
        return Math.max(1, order.repairRound()) == event.getRepairRound()
                && order.deadline() != null && !order.deadline().isAfter(now)
                && order.deadline().truncatedTo(ChronoUnit.MILLIS).equals(event.getDeadline());
    }

    private boolean isOrderStillInTargetPhase(SlaEvent event, SlaOrderCandidate order, String type) {
        if (SlaEventType.REPAIR_TIMEOUT.name().equals(type)) {
            return "PROCESSING".equals(order.status()) && order.version() == event.getPhaseVersion();
        }
        if (SlaEventType.TO_ASSIGN_REMIND.name().equals(type)) {
            return "TO_ASSIGN".equals(order.status())
                    && matchesPeriodicOrderVersion(event.getEventKey(), order.version());
        }
        if (SlaEventType.TO_ACCEPT_REMIND.name().equals(type)) {
            return "TO_ACCEPT".equals(order.status())
                    && matchesPeriodicOrderVersion(event.getEventKey(), order.version());
        }
        return true;
    }

    private boolean matchesPeriodicOrderVersion(String eventKey, long currentOrderVersion) {
        if (eventKey == null) {
            return true;
        }
        Matcher matcher = PERIODIC_VERSION_PATTERN.matcher(eventKey);
        if (!matcher.find()) {
            return true;
        }
        return Long.parseLong(matcher.group(1)) == currentOrderVersion;
    }

    private int notifyLogisticsAdmins(long campusId, long orderId, String eventKey, String msg) {
        IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
        if (directory == null || campusId <= 0) {
            return 0;
        }
        List<Long> admins = directory.listAdminUserIdsByCampus(campusId);
        if (admins == null || admins.isEmpty()) {
            return 0;
        }
        int sent = 0;
        for (Long adminId : admins) {
            if (adminId != null && adminId > 0) {
                notificationService.publish(new NotificationCommand(eventKey, adminId, orderId, "SLA_ALERT", msg));
                sent++;
            }
        }
        return sent;
    }

    private String truncateError(Exception ex) {
        String msg = ex.getClass().getSimpleName() + ": " + ex.getMessage();
        return msg.length() > 250 ? msg.substring(0, 250) : msg;
    }
}
