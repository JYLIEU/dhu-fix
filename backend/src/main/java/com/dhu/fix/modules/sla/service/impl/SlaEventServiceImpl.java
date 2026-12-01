package com.dhu.fix.modules.sla.service.impl;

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

@Service
public class SlaEventServiceImpl implements SlaEventService, SlaAdminService {

    private static final Logger log = LoggerFactory.getLogger(SlaEventServiceImpl.class);
    private static final int SCAN_PAGE_SIZE = 100;
    private static final int MAX_AUTO_REASSIGN_PER_CYCLE = 2;
    private static final int MAX_TRANSIENT_RETRIES = 3;
    private static final Duration TO_ASSIGN_INTERVAL = Duration.ofHours(4);
    private static final Duration TO_ACCEPT_INTERVAL = Duration.ofHours(24);
    private static final Actor SYSTEM_ACTOR = new Actor(null, Set.of(), true);

    private final SlaEventMapper slaEventMapper;
    private final SlaRuleServiceImpl slaRuleService;
    private final ObjectProvider<SlaOrderQueryGateway> orderQueryGatewayProvider;
    private final ObjectProvider<SlaDispatchGateway> dispatchGatewayProvider;
    private final ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider;
    private final NotificationService notificationService;

    public SlaEventServiceImpl(SlaEventMapper slaEventMapper,
                               SlaRuleServiceImpl slaRuleService,
                               ObjectProvider<SlaOrderQueryGateway> orderQueryGatewayProvider,
                               ObjectProvider<SlaDispatchGateway> dispatchGatewayProvider,
                               ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider,
                               NotificationService notificationService) {
        this.slaEventMapper = slaEventMapper;
        this.slaRuleService = slaRuleService;
        this.orderQueryGatewayProvider = orderQueryGatewayProvider;
        this.dispatchGatewayProvider = dispatchGatewayProvider;
        this.directoryGatewayProvider = directoryGatewayProvider;
        this.notificationService = notificationService;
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
        List<SlaEvent> dueEvents = slaEventMapper.selectDueOrStuckEvents(
                now, now.minus(5, ChronoUnit.MINUTES), 100);
        for (SlaEvent event : dueEvents) {
            executeClaimedEvent(event, now);
        }
    }

    public void executeClaimedEvent(SlaEvent event, Instant now) {
        int claimed = slaEventMapper.claimForProcessing(
                event.getId(), now, now.minus(5, ChronoUnit.MINUTES));
        if (claimed != 1) {
            return;
        }
        Optional<SlaOrderCandidate> orderOpt = resolveCandidateSafely(event.getOrderId());
        long campusId = orderOpt.map(SlaOrderCandidate::campusId).orElse(0L);
        try {
            if (SlaEventType.ACCEPT_TIMEOUT.name().equals(event.getEventType())) {
                handleAcceptTimeoutExecution(event, campusId, now);
            } else {
                handleNotificationOnlyEvent(event, orderOpt.orElse(null), campusId, now);
            }
        } catch (Exception ex) {
            int nextRetry = (event.getRetryCount() == null ? 0 : event.getRetryCount()) + 1;
            String errMsg = truncateError(ex);
            if (nextRetry < MAX_TRANSIENT_RETRIES) {
                Instant backoffUntil = now.plus(1L << nextRetry, ChronoUnit.MINUTES);
                slaEventMapper.markRetryWait(event.getId(), nextRetry, backoffUntil, errMsg, now);
            } else {
                slaEventMapper.markFailed(event.getId(), nextRetry, errMsg, now);
                notifyLogisticsAdmins(campusId, event.getOrderId(),
                        "sla:failed:" + event.getEventKey(),
                        "工单 #" + event.getOrderId() + " SLA 事件(" + event.getEventType() + ")连续执行失败 3 次，请人工排查。");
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
        SlaEventQuery safeQuery = query == null ? new SlaEventQuery(null, null, null, null, 1, 20) : query;
        boolean allCampusAccess = RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN);
        List<Long> allowedCampuses = List.of();
        if (!allCampusAccess) {
            IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
            allowedCampuses = directory == null ? List.of() : directory.listCampusIds(actor.userId());
            if (allowedCampuses == null) {
                allowedCampuses = List.of();
            }
            if (safeQuery.campusId() != null && !allowedCampuses.contains(safeQuery.campusId())) {
                throw new BusinessException(403, "无权查看非管辖校区的 SLA 事件");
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
                int round = Math.max(1, order.repairRound());
                String key = order.orderId() + ":" + round + ":" + order.version() + ":" + eventType.name();
                registerEventIdempotently(order.orderId(), round, key, order.version(), eventType, order.deadline(), now);
            }
            if (batch.size() < SCAN_PAGE_SIZE) {
                break;
            }
            page++;
        }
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
                String key = order.orderId() + ":" + round + ":" + window + ":" + eventType.name();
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
        SlaEvent event = new SlaEvent();
        event.setOrderId(orderId);
        event.setRepairRound(round);
        event.setEventKey(eventKey);
        event.setPhaseVersion(phaseVersion);
        event.setEventType(type.name());
        event.setStatus(SlaEventStatus.PENDING.name());
        event.setRetryCount(0);
        event.setNextRetryAt(now);
        event.setDeadline(deadline);
        event.setDetectedAt(now);
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        try {
            slaEventMapper.insert(event);
        } catch (DuplicateKeyException ignored) {
            // 同一阶段版本/窗口已登记，幂等跳过
        }
    }

    private void handleAcceptTimeoutExecution(SlaEvent event, long campusId, Instant now) {
        int cycleReassigns = slaEventMapper.countConsecutiveAcceptReassignsSinceLastCycle(event.getOrderId());
        if (cycleReassigns >= MAX_AUTO_REASSIGN_PER_CYCLE) {
            slaEventMapper.markTerminal(event.getId(), SlaEventStatus.ESCALATED.name(), now);
            notifyLogisticsAdmins(campusId, event.getOrderId(),
                    "sla:escalate:" + event.getEventKey(),
                    "工单 #" + event.getOrderId() + " 接单超时自动重派已达连续 2 次上限，请人工介入调度。");
            return;
        }

        SlaDispatchGateway dispatchGateway = dispatchGatewayProvider.getIfAvailable();
        if (dispatchGateway == null) {
            throw new BusinessException(503, "M2 超时重派服务尚未接入");
        }
        DispatchResult result = dispatchGateway.reassignExpired(
                event.getOrderId(), event.getPhaseVersion(), event.getEventKey(), SYSTEM_ACTOR);

        if (result.assigned()) {
            slaEventMapper.markTerminal(event.getId(), SlaEventStatus.REASSIGNED.name(), now);
            if (result.workerId() != null) {
                IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
                if (directory != null) {
                    OptionalLong workerUserId = directory.findUserIdByWorkerId(result.workerId());
                    workerUserId.ifPresent(uid -> notificationService.publish(new NotificationCommand(
                            "sla:reassigned:" + event.getEventKey(),
                            uid,
                            event.getOrderId(),
                            "SLA_ALERT",
                            "工单 #" + event.getOrderId() + " 因前序接单超时已自动改派给您，请及时接单。"
                    )));
                }
            }
        } else if ("MAX_RETRY_EXCEEDED".equals(result.outcome())) {
            slaEventMapper.markTerminal(event.getId(), SlaEventStatus.ESCALATED.name(), now);
            notifyLogisticsAdmins(campusId, event.getOrderId(),
                    "sla:escalate:" + event.getEventKey(),
                    "工单 #" + event.getOrderId() + " 已达重派上限，请人工介入调度。");
        } else if ("CONFLICT".equals(result.outcome()) || "ALREADY_ACCEPTED".equals(result.outcome())) {
            slaEventMapper.markTerminal(event.getId(), SlaEventStatus.SKIPPED_CONFLICT.name(), now);
        } else {
            slaEventMapper.markTerminal(event.getId(), SlaEventStatus.NOTIFIED.name(), now);
            notifyLogisticsAdmins(campusId, event.getOrderId(),
                    "sla:no_candidate:" + event.getEventKey(),
                    "工单 #" + event.getOrderId() + " 接单超时且自动重派未匹配到候选人，请人工处理。");
        }
    }

    private void handleNotificationOnlyEvent(SlaEvent event, SlaOrderCandidate order, long campusId, Instant now) {
        String type = event.getEventType();
        if (order != null && !isOrderStillInTargetPhase(event, order, type)) {
            slaEventMapper.markTerminal(event.getId(), SlaEventStatus.SKIPPED_CONFLICT.name(), now);
            return;
        }
        if (SlaEventType.REPAIR_TIMEOUT.name().equals(type)) {
            if (order != null && order.workerId() != null) {
                IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
                if (directory != null) {
                    directory.findUserIdByWorkerId(order.workerId()).ifPresent(uid ->
                            notificationService.publish(new NotificationCommand(
                                    "sla:remind:" + event.getEventKey(),
                                    uid,
                                    event.getOrderId(),
                                    "SLA_ALERT",
                                    "工单 #" + event.getOrderId() + " 维修已超时，请尽快推进或说明进展。"
                            )));
                }
            }
            notifyLogisticsAdmins(campusId, event.getOrderId(),
                    "sla:remind:" + event.getEventKey(),
                    "工单 #" + event.getOrderId() + " 维修阶段已超时，请关注处理进度。");
        } else if (SlaEventType.TO_ASSIGN_REMIND.name().equals(type)) {
            notifyLogisticsAdmins(campusId, event.getOrderId(),
                    "sla:remind:" + event.getEventKey(),
                    "工单 #" + event.getOrderId() + " 待派单已超过 " + (event.getPhaseVersion() * 4) + " 小时，请及时调度。");
        } else if (SlaEventType.TO_ACCEPT_REMIND.name().equals(type)) {
            if (order != null && order.reporterId() != null) {
                notificationService.publish(new NotificationCommand(
                        "sla:remind:" + event.getEventKey(),
                        order.reporterId(),
                        event.getOrderId(),
                        "SLA_ALERT",
                        "工单 #" + event.getOrderId() + " 已维修完成等待您验收超过 " + (event.getPhaseVersion() * 24) + " 小时，请及时验收。"
                ));
            }
        }
        slaEventMapper.markTerminal(event.getId(), SlaEventStatus.NOTIFIED.name(), now);
    }

    private boolean isOrderStillInTargetPhase(SlaEvent event, SlaOrderCandidate order, String type) {
        if (SlaEventType.REPAIR_TIMEOUT.name().equals(type)) {
            return "PROCESSING".equals(order.status()) && order.version() == event.getPhaseVersion();
        }
        if (SlaEventType.TO_ASSIGN_REMIND.name().equals(type)) {
            return "TO_ASSIGN".equals(order.status());
        }
        if (SlaEventType.TO_ACCEPT_REMIND.name().equals(type)) {
            return "TO_ACCEPT".equals(order.status());
        }
        return true;
    }

    private Optional<SlaOrderCandidate> resolveCandidateSafely(long orderId) {
        SlaOrderQueryGateway gateway = orderQueryGatewayProvider.getIfAvailable();
        if (gateway == null) {
            return Optional.empty();
        }
        try {
            return gateway.findByOrderId(orderId);
        } catch (Exception ex) {
            log.warn("Failed to resolve order candidate for orderId={}", orderId, ex);
            return Optional.empty();
        }
    }

    private void notifyLogisticsAdmins(long campusId, long orderId, String eventKey, String msg) {
        IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
        if (directory == null || campusId <= 0) {
            return;
        }
        List<Long> admins = directory.listAdminUserIdsByCampus(campusId);
        if (admins == null) {
            return;
        }
        for (Long adminId : admins) {
            if (adminId != null) {
                notificationService.publish(new NotificationCommand(eventKey, adminId, orderId, "SLA_ALERT", msg));
            }
        }
    }

    private String truncateError(Exception ex) {
        String msg = ex.getClass().getSimpleName() + ": " + ex.getMessage();
        return msg.length() > 250 ? msg.substring(0, 250) : msg;
    }
}
