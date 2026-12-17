package com.dhu.fix.modules.notification.task;

import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.service.impl.NotificationServiceImpl;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.notification.spi.OrderFlowQueryGateway;
import com.dhu.fix.modules.notification.spi.OrderFlowView;
import com.dhu.fix.modules.sla.spi.SlaOrderCandidate;
import com.dhu.fix.modules.sla.spi.SlaOrderQueryGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 基于单调递增 flow_id 水位线 + 30 秒安全滞后窗口 + 50 ID 重叠回看 + 定期全窗口复核的 order_flow 通知补扫器。
 * 实时投递与补偿复用通知事件键及接收人去重。
 */
@Component
public class OrderFlowNotificationCompensator {

    private static final Logger log = LoggerFactory.getLogger(OrderFlowNotificationCompensator.class);
    private static final int BATCH_SIZE = 200;
    private static final long OVERLAP_LOOKBACK = 50L;
    private static final long SAFE_COMMIT_LAG_SECONDS = 30L;
    private static final Duration DEFAULT_LOOKBACK = Duration.ofDays(7);
    private static final Duration FULL_RECONCILE_INTERVAL = Duration.ofMinutes(10);

    private final ObjectProvider<OrderFlowQueryGateway> flowQueryGatewayProvider;
    private final ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider;
    private final ObjectProvider<SlaOrderQueryGateway> orderQueryGatewayProvider;
    private final NotificationServiceImpl notificationService;
    private final Clock clock;
    private final AtomicLong stableFlowWatermark = new AtomicLong(-1L);
    private volatile Instant lastFullReconcileAt;

    public OrderFlowNotificationCompensator(ObjectProvider<OrderFlowQueryGateway> flowQueryGatewayProvider,
                                            ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider,
                                            NotificationServiceImpl notificationService,
                                            Clock clock) {
        this(flowQueryGatewayProvider, directoryGatewayProvider, null, notificationService, clock);
    }

    @Autowired
    public OrderFlowNotificationCompensator(ObjectProvider<OrderFlowQueryGateway> flowQueryGatewayProvider,
                                            ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider,
                                            ObjectProvider<SlaOrderQueryGateway> orderQueryGatewayProvider,
                                            NotificationServiceImpl notificationService,
                                            Clock clock) {
        this.flowQueryGatewayProvider = flowQueryGatewayProvider;
        this.directoryGatewayProvider = directoryGatewayProvider;
        this.orderQueryGatewayProvider = orderQueryGatewayProvider;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    public void resetWatermarkForColdStart() {
        stableFlowWatermark.set(-1L);
        lastFullReconcileAt = null;
    }

    public long getStableFlowWatermark() {
        return stableFlowWatermark.get();
    }

    @Scheduled(fixedDelay = 120_000L)
    public void compensateMissedNotifications() {
        OrderFlowQueryGateway flowGateway = flowQueryGatewayProvider.getIfAvailable();
        if (flowGateway == null) {
            return;
        }
        IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();

        Instant now = clock.instant();
        boolean coldStart = stableFlowWatermark.get() < 0;
        long watermark = coldStart
                ? flowGateway.findFlowIdWatermarkSince(now.minus(DEFAULT_LOOKBACK))
                : stableFlowWatermark.get();
        if (coldStart) {
            lastFullReconcileAt = now;
        }

        long scanFrom = Math.max(0L, watermark - OVERLAP_LOOKBACK);
        Instant safeAdvanceBefore = now.minusSeconds(SAFE_COMMIT_LAG_SECONDS);
        int scannedFlows = scanAndPersist(flowGateway, directory, scanFrom, safeAdvanceBefore, true, watermark);
        log.info("Order-flow notification compensation completed: mode={}, scanFrom={}, watermark={}, scannedFlows={}",
                coldStart ? "COLD_START" : "INCREMENTAL", scanFrom, stableFlowWatermark.get(), scannedFlows);

        if (!coldStart && (lastFullReconcileAt == null
                || !now.isBefore(lastFullReconcileAt.plus(FULL_RECONCILE_INTERVAL)))) {
            reconcileRecentFlows(DEFAULT_LOOKBACK);
        }
    }

    /**
     * 全窗口复核近一段时间的已提交流转，防止超过 50 个后续 ID 的长事务迟提交遗漏。
     */
    public void reconcileRecentFlows(Duration lookback) {
        OrderFlowQueryGateway flowGateway = flowQueryGatewayProvider.getIfAvailable();
        if (flowGateway == null) {
            return;
        }
        IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
        Instant now = clock.instant();
        Duration effectiveLookback = lookback == null ? DEFAULT_LOOKBACK : lookback;
        long scanFrom = flowGateway.findFlowIdWatermarkSince(now.minus(effectiveLookback));
        int scannedFlows = scanAndPersist(
                flowGateway, directory, scanFrom, now.minusSeconds(SAFE_COMMIT_LAG_SECONDS), false, stableFlowWatermark.get());
        lastFullReconcileAt = now;
        log.info("Order-flow notification full reconcile completed: scanFrom={}, lookbackDays={}, scannedFlows={}",
                scanFrom, effectiveLookback.toDays(), scannedFlows);
    }

    private int scanAndPersist(OrderFlowQueryGateway flowGateway,
                               IdentityDirectoryGateway directory,
                               long initialScanFrom,
                               Instant safeAdvanceBefore,
                               boolean updateWatermark,
                               long initialWatermark) {
        long scanFrom = initialScanFrom;
        long nextStableWatermark = initialWatermark;
        boolean watermarkBlocked = false;
        int scannedFlows = 0;
        while (true) {
            List<OrderFlowView> batch = flowGateway.listFlowsAfter(scanFrom, BATCH_SIZE);
            if (batch == null || batch.isEmpty()) {
                break;
            }
            for (OrderFlowView flow : batch) {
                scannedFlows++;
                boolean flowCompleted = processSingleFlow(flow, directory, false);
                if (!flowCompleted) {
                    watermarkBlocked = true;
                }
                if (updateWatermark && !watermarkBlocked
                        && flow.occurredAt() != null
                        && !flow.occurredAt().isAfter(safeAdvanceBefore)
                        && flow.id() > nextStableWatermark) {
                    nextStableWatermark = flow.id();
                }
                if (flow.id() > scanFrom) {
                    scanFrom = flow.id();
                }
            }
            if (batch.size() < BATCH_SIZE) {
                break;
            }
        }
        if (updateWatermark) {
            stableFlowWatermark.set(nextStableWatermark);
        }
        return scannedFlows;
    }

    public boolean compensateCommittedFlow(com.dhu.fix.modules.workorder.vo.OrderFlowView row) {
        OrderFlowView flow = new OrderFlowView(row.getId(), row.getOrderId(), row.getVersion(),
                row.getRepairRound() == null ? 1 : row.getRepairRound(), row.getAction(), row.getFromStatus(),
                row.getToStatus(), row.getActorUserId(), row.getReporterId(), row.getCampusId(),
                row.getOldWorkerId(), row.getNewWorkerId(), row.getOccurredAt(), row.getReason());
        return processSingleFlow(flow, directoryGatewayProvider.getIfAvailable(), true);
    }

    public boolean deliverTimeoutRequeue(long orderId, long releasedVersion, Long campusId, Long oldWorkerId) {
        return persistTimeoutRequeue(orderId, releasedVersion, campusId, oldWorkerId,
                directoryGatewayProvider.getIfAvailable(), true);
    }

    public static NotificationCommand timeoutAssignment(long orderId, String slaEventKey, long receiverUserId) {
        return new NotificationCommand("sla:reassigned:" + slaEventKey, receiverUserId, orderId, "SLA_ALERT",
                "工单#" + orderId + "因接单超时已自动改派给您，请及时接单。");
    }

    private boolean processSingleFlow(OrderFlowView flow, IdentityDirectoryGateway directory, boolean requireReceiver) {
        if ("REQUEUE_TIMEOUT".equals(flow.action())) {
            return persistTimeoutRequeue(flow.orderId(), flow.version(), flow.campusId(),
                    flow.oldWorkerId(), directory, requireReceiver);
        }
        if ("ASSIGN".equals(flow.action()) || "CLAIM".equals(flow.action())) {
            DispatchValidity validity = checkDispatchValidity(flow);
            if (validity == DispatchValidity.OBSOLETE) {
                log.debug("Skipping obsolete historical dispatch notification, orderId={}, flowId={}, version={}, round={}",
                        flow.orderId(), flow.id(), flow.version(), flow.repairRound());
                return true;
            }
            if (validity == DispatchValidity.UNAVAILABLE) {
                return false;
            }
        }
        if (requiresDirectory(flow) && directory == null) {
            return false;
        }
        Set<Long> receivers = resolveReceiversForFlow(flow, directory);
        if (requireReceiver && receivers.isEmpty()) {
            return false;
        }
        String unifiedKey = "order:" + flow.orderId() + ":v" + flow.version() + ":" + flow.action();
        String message = buildFlowMessage(flow);
        // M2 writes the timeout release followed by the new assignment in the same transaction.
        // Only that assignment has the system actor and the dedicated reason below.
        boolean timeoutAssignment = "ASSIGN".equals(flow.action()) && flow.actorUserId() == null
                && "超时重派".equals(flow.reason()) && flow.repairRound() > 1 && flow.version() > 2;
        String slaEventKey = flow.orderId() + ":" + (flow.repairRound() - 1) + ":"
                + (flow.version() - 2) + ":ACCEPT_TIMEOUT";
        boolean allSucceeded = true;
        for (Long receiverUserId : receivers) {
            NotificationCommand command = timeoutAssignment
                    ? timeoutAssignment(flow.orderId(), slaEventKey, receiverUserId)
                    : new NotificationCommand(unifiedKey, receiverUserId, flow.orderId(), "ORDER_PROGRESS", message);
            allSucceeded &= persist(command);
        }
        return allSucceeded;
    }

    private enum DispatchValidity {
        ACTIVE, OBSOLETE, UNAVAILABLE
    }

    private DispatchValidity checkDispatchValidity(OrderFlowView flow) {
        if (flow.newWorkerId() == null) {
            return DispatchValidity.OBSOLETE;
        }
        SlaOrderQueryGateway orderGateway = orderQueryGatewayProvider == null
                ? null
                : orderQueryGatewayProvider.getIfAvailable();
        if (orderGateway == null) {
            return DispatchValidity.UNAVAILABLE;
        }
        Optional<SlaOrderCandidate> orderOpt;
        try {
            orderOpt = orderGateway.findByOrderId(flow.orderId());
        } catch (Exception ex) {
            log.warn("Failed to inspect order state before compensating dispatch notification, orderId={}, flowId={}",
                    flow.orderId(), flow.id(), ex);
            return DispatchValidity.UNAVAILABLE;
        }
        if (orderOpt.isEmpty()) {
            return DispatchValidity.OBSOLETE;
        }
        SlaOrderCandidate order = orderOpt.get();
        int flowRound = Math.max(1, flow.repairRound());
        int orderRound = Math.max(1, order.repairRound());
        boolean active = "ASSIGNED".equals(order.status())
                && orderRound == flowRound
                && order.version() == flow.version()
                && Objects.equals(order.workerId(), flow.newWorkerId());
        return active ? DispatchValidity.ACTIVE : DispatchValidity.OBSOLETE;
    }

    private boolean persistTimeoutRequeue(long orderId, long releasedVersion, Long campusId, Long oldWorkerId,
                                          IdentityDirectoryGateway directory, boolean requireReceiver) {
        if (directory == null) {
            return !requireReceiver && campusId == null && oldWorkerId == null;
        }
        Set<Long> receivers = new LinkedHashSet<>();
        addCampusAdmins(campusId, directory, receivers);
        OptionalLong releasedUser = oldWorkerId == null ? OptionalLong.empty() : directory.findUserIdByWorkerId(oldWorkerId);
        releasedUser.ifPresent(receivers::add);
        boolean allSucceeded = (!requireReceiver || !receivers.isEmpty()) && (oldWorkerId == null || releasedUser.isPresent());
        String key = "order:" + orderId + ":v" + releasedVersion + ":REQUEUE_TIMEOUT";
        for (long receiver : receivers) {
            String message = releasedUser.isPresent() && releasedUser.getAsLong() == receiver
                    ? "工单#" + orderId + "因接单超时已改派给其他维修人员，该维修任务已解除。"
                    : "工单#" + orderId + "因接单超时已退回待派单，请及时处理。";
            allSucceeded &= persist(new NotificationCommand(key, receiver, orderId, "ORDER_PROGRESS", message));
        }
        return allSucceeded;
    }

    private boolean persist(NotificationCommand command) {
        try {
            notificationService.persistIdempotently(command);
            return true;
        } catch (Exception ex) {
            log.warn("Failed to persist order-flow notification, eventKey={}, receiverId={}",
                    command.eventKey(), command.receiverId(), ex);
            return false;
        }
    }

    private boolean requiresDirectory(OrderFlowView flow) {
        return switch (flow.action()) {
            case "ACCEPT_RESULT", "REQUEST_REWORK", "ASSIGN", "CLAIM", "TRANSFER" ->
                    notificationWorkerId(flow) != null;
            case "DECLINE", "REQUEUE_REWORK" -> flow.campusId() != null;
            default -> false;
        };
    }

    private Set<Long> resolveReceiversForFlow(OrderFlowView flow, IdentityDirectoryGateway directory) {
        Set<Long> receivers = new LinkedHashSet<>();
        switch (flow.action()) {
            case "ACCEPT_RESULT", "REQUEST_REWORK", "ASSIGN", "CLAIM", "TRANSFER" -> {
                Long targetWorkerId = notificationWorkerId(flow);
                if (targetWorkerId != null && directory != null) {
                    OptionalLong uid = directory.findUserIdByWorkerId(targetWorkerId);
                    uid.ifPresent(receivers::add);
                }
            }
            case "COMPLETE_REPAIR", "REVIEW_REJECT", "REQUEST_INFO" -> {
                if (flow.reporterId() != null) {
                    receivers.add(flow.reporterId());
                }
            }
            case "DECLINE", "REQUEUE_REWORK" -> addCampusAdmins(flow.campusId(), directory, receivers);
            default -> {
                if (flow.reporterId() != null) {
                    receivers.add(flow.reporterId());
                }
            }
        }
        return receivers;
    }

    private void addCampusAdmins(Long campusId, IdentityDirectoryGateway directory, Set<Long> receivers) {
        if (campusId == null || campusId <= 0 || directory == null) {
            return;
        }
        List<Long> admins = directory.listAdminUserIdsByCampus(campusId);
        if (admins != null) {
            admins.stream().filter(id -> id != null && id > 0).forEach(receivers::add);
        }
    }

    private Long notificationWorkerId(OrderFlowView flow) {
        if ("TRANSFER".equals(flow.action())) {
            return flow.oldWorkerId();
        }
        return flow.newWorkerId() != null ? flow.newWorkerId() : flow.oldWorkerId();
    }

    private String buildFlowMessage(OrderFlowView flow) {
        return switch (flow.action()) {
            case "ACCEPT_RESULT" -> "工单#" + flow.orderId() + "已验收通过。";
            case "REQUEST_REWORK" -> "工单#" + flow.orderId() + "验收未通过，需要重新维修。";
            case "COMPLETE_REPAIR" -> "工单#" + flow.orderId() + "已维修完成，请及时验收。";
            case "REVIEW_REJECT" -> "工单#" + flow.orderId() + "审核未通过，请查看详情。";
            case "REQUEST_INFO" -> "工单#" + flow.orderId() + "需要补充报修资料，请及时完善。";
            case "ASSIGN", "CLAIM" -> "工单#" + flow.orderId() + "已分派给您，请前往维修工作台确认是否接单。";
            case "TRANSFER" -> "工单#" + flow.orderId() + "已转派给其他维修人员，该维修任务已解除。";
            case "DECLINE" -> "工单#" + flow.orderId() + "已被维修人员退回，请及时重新派单。";
            case "REQUEUE_REWORK" -> "工单#" + flow.orderId() + "需要返修重新派单，请及时处理。";
            default -> "工单#" + flow.orderId() + "进度已更新，请查看详情。";
        };
    }
}
