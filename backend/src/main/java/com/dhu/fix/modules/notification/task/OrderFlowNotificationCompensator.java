package com.dhu.fix.modules.notification.task;

import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.service.impl.NotificationServiceImpl;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.notification.spi.OrderFlowQueryGateway;
import com.dhu.fix.modules.notification.spi.OrderFlowView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 基于单调递增 flow_id 水位线 + 30 秒安全滞后窗口 + 50 ID 重叠回看 + 定期全窗口复核的 order_flow 通知补扫器。
 * 实时 AFTER_COMMIT 与本补偿器共用统一 event_key = order:{orderId}:v{version}:{action}，确保 0 漏发、0 重复。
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
    private final NotificationServiceImpl notificationService;
    private final Clock clock;
    private final AtomicLong stableFlowWatermark = new AtomicLong(-1L);
    private volatile Instant lastFullReconcileAt;

    public OrderFlowNotificationCompensator(ObjectProvider<OrderFlowQueryGateway> flowQueryGatewayProvider,
                                            ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider,
                                            NotificationServiceImpl notificationService,
                                            Clock clock) {
        this.flowQueryGatewayProvider = flowQueryGatewayProvider;
        this.directoryGatewayProvider = directoryGatewayProvider;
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
        scanAndPersist(flowGateway, directory, scanFrom, safeAdvanceBefore, true, watermark);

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
        scanAndPersist(flowGateway, directory, scanFrom, now.minusSeconds(SAFE_COMMIT_LAG_SECONDS), false, stableFlowWatermark.get());
        lastFullReconcileAt = now;
    }

    private void scanAndPersist(OrderFlowQueryGateway flowGateway,
                                IdentityDirectoryGateway directory,
                                long initialScanFrom,
                                Instant safeAdvanceBefore,
                                boolean updateWatermark,
                                long initialWatermark) {
        long scanFrom = initialScanFrom;
        long nextStableWatermark = initialWatermark;
        boolean watermarkBlocked = false;
        while (true) {
            List<OrderFlowView> batch = flowGateway.listFlowsAfter(scanFrom, BATCH_SIZE);
            if (batch == null || batch.isEmpty()) {
                break;
            }
            for (OrderFlowView flow : batch) {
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
    }

    public boolean compensateCommittedFlow(com.dhu.fix.modules.workorder.vo.OrderFlowView row) {
        OrderFlowView flow = new OrderFlowView(row.getId(), row.getOrderId(), row.getVersion(),
                row.getRepairRound() == null ? 1 : row.getRepairRound(), row.getAction(), row.getFromStatus(),
                row.getToStatus(), row.getActorUserId(), row.getReporterId(), row.getCampusId(),
                row.getOldWorkerId(), row.getNewWorkerId(), row.getOccurredAt(), row.getReason());
        return processSingleFlow(flow, directoryGatewayProvider.getIfAvailable(), true);
    }

    private boolean processSingleFlow(OrderFlowView flow, IdentityDirectoryGateway directory, boolean requireReceiver) {
        if (requiresDirectory(flow) && directory == null) {
            return false;
        }
        String unifiedKey = "order:" + flow.orderId() + ":v" + flow.version() + ":" + flow.action();
        String message = buildFlowMessage(flow);
        boolean allSucceeded = true;
        for (Long receiverUserId : resolveReceiversForFlow(flow, directory)) {
            try {
                notificationService.persistIdempotently(new NotificationCommand(
                        unifiedKey, receiverUserId, flow.orderId(), "ORDER_PROGRESS", message
                ));
            } catch (Exception ex) {
                allSucceeded = false;
                log.warn("Failed to compensate notification for flowId={}, eventKey={}, receiverId={}",
                        flow.id(), unifiedKey, receiverUserId, ex);
            }
        }
        return allSucceeded;
    }

    private boolean requiresDirectory(OrderFlowView flow) {
        return switch (flow.action()) {
            case "ACCEPT_RESULT", "REQUEST_REWORK", "ASSIGN", "CLAIM", "TRANSFER" ->
                    notificationWorkerId(flow) != null;
            case "DECLINE", "REQUEUE_REWORK", "REQUEUE_TIMEOUT" -> flow.campusId() != null;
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
            case "DECLINE", "REQUEUE_REWORK", "REQUEUE_TIMEOUT" -> {
                if (flow.campusId() != null && directory != null) {
                    List<Long> admins = directory.listAdminUserIdsByCampus(flow.campusId());
                    if (admins != null) {
                        for (Long adminId : admins) {
                            if (adminId != null) {
                                receivers.add(adminId);
                            }
                        }
                    }
                }
            }
            default -> {
                if (flow.reporterId() != null) {
                    receivers.add(flow.reporterId());
                }
            }
        }
        return receivers;
    }

    private Long notificationWorkerId(OrderFlowView flow) {
        if ("TRANSFER".equals(flow.action())) {
            return flow.oldWorkerId();
        }
        return flow.newWorkerId() != null ? flow.newWorkerId() : flow.oldWorkerId();
    }

    private String buildFlowMessage(OrderFlowView flow) {
        return switch (flow.action()) {
            case "ACCEPT_RESULT" -> "工单 #" + flow.orderId() + " 第 " + flow.repairRound() + " 轮维修已验收通过。";
            // 流转保存返修后的新轮次，验收结论属于刚结束的上一轮。
            case "REQUEST_REWORK" -> "工单 #" + flow.orderId() + " 第 " + Math.max(1, flow.repairRound() - 1) + " 轮验收未通过，原因："
                    + (flow.reason() == null ? "见详情" : flow.reason());
            case "COMPLETE_REPAIR" -> "工单 #" + flow.orderId() + " 已完成维修，请及时验收。";
            case "REVIEW_REJECT" -> "工单 #" + flow.orderId() + " 未通过审核，原因："
                    + (flow.reason() == null ? "请查看工单详情" : flow.reason());
            case "REQUEST_INFO" -> "工单 #" + flow.orderId() + " 需要补充报修资料，说明："
                    + (flow.reason() == null ? "请查看工单详情" : flow.reason());
            case "ASSIGN", "CLAIM" -> "工单 #" + flow.orderId() + " 已分派维修人员处理，请及时关注。";
            case "TRANSFER" -> "工单 #" + flow.orderId() + " 已转派，您无需继续处理。";
            case "DECLINE" -> "工单 #" + flow.orderId() + " 已被维修人员退回，请及时重新派单。";
            case "REQUEUE_REWORK" -> "工单 #" + flow.orderId() + " 已进入返修重新派单流程，请及时协调分配。";
            case "REQUEUE_TIMEOUT" -> "工单 #" + flow.orderId() + " 因超时已重新回到待派单队列，请及时处理。";
            default -> "工单 #" + flow.orderId() + " 处理进度已更新，请查看工单详情。";
        };
    }
}
