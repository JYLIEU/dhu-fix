package com.dhu.fix.modules.notification.task;

import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.service.impl.NotificationServiceImpl;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.notification.spi.OrderFlowQueryGateway;
import com.dhu.fix.modules.notification.spi.OrderFlowView;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 基于单调递增 flow_id 水位线 + 30 秒安全滞后窗口 + 50 ID 重叠回看的 order_flow 通知补扫器。
 * 实时 AFTER_COMMIT 与本补偿器共用统一 event_key = order:{orderId}:v{version}:{action}，确保 0 漏发、0 重复。
 */
@Component
public class OrderFlowNotificationCompensator {

    private static final int BATCH_SIZE = 200;
    private static final long OVERLAP_LOOKBACK = 50L;
    private static final long SAFE_COMMIT_LAG_SECONDS = 30L;

    private final ObjectProvider<OrderFlowQueryGateway> flowQueryGatewayProvider;
    private final ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider;
    private final NotificationServiceImpl notificationService;
    private final Clock clock;
    private final AtomicLong stableFlowWatermark = new AtomicLong(-1L);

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
    }

    public long getStableFlowWatermark() {
        return stableFlowWatermark.get();
    }

    @Scheduled(fixedDelay = 120_000L)
    public void compensateMissedNotifications() {
        OrderFlowQueryGateway flowGateway = flowQueryGatewayProvider.getIfAvailable();
        IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
        if (flowGateway == null || directory == null) {
            return;
        }

        Instant now = clock.instant();
        long watermark = stableFlowWatermark.get();
        if (watermark < 0) {
            watermark = flowGateway.findFlowIdWatermarkSince(now.minus(7, ChronoUnit.DAYS));
        }

        long scanFrom = Math.max(0L, watermark - OVERLAP_LOOKBACK);
        Instant safeAdvanceBefore = now.minusSeconds(SAFE_COMMIT_LAG_SECONDS);

        long nextStableWatermark = watermark;
        while (true) {
            List<OrderFlowView> batch = flowGateway.listFlowsAfter(scanFrom, BATCH_SIZE);
            if (batch == null || batch.isEmpty()) {
                break;
            }
            for (OrderFlowView flow : batch) {
                String unifiedKey = "order:" + flow.orderId() + ":v" + flow.version() + ":" + flow.action();
                for (Long receiverUserId : resolveReceiversForFlow(flow, directory)) {
                    notificationService.persistIdempotently(new NotificationCommand(
                            unifiedKey, receiverUserId, flow.orderId(), "ORDER_PROGRESS", buildFlowMessage(flow)
                    ));
                }
                if (flow.occurredAt() != null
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
        stableFlowWatermark.set(nextStableWatermark);
    }

    private Set<Long> resolveReceiversForFlow(OrderFlowView flow, IdentityDirectoryGateway directory) {
        Set<Long> receivers = new LinkedHashSet<>();
        switch (flow.action()) {
            case "ACCEPT_RESULT", "REQUEST_REWORK", "ASSIGN" -> {
                Long targetWorkerId = flow.newWorkerId() != null ? flow.newWorkerId() : flow.oldWorkerId();
                if (targetWorkerId != null) {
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
                if (flow.campusId() != null) {
                    receivers.addAll(directory.listAdminUserIdsByCampus(flow.campusId()));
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

    private String buildFlowMessage(OrderFlowView flow) {
        return switch (flow.action()) {
            case "ACCEPT_RESULT" -> "工单 #" + flow.orderId() + " 第 " + flow.repairRound() + " 轮维修已验收通过。";
            case "REQUEST_REWORK" -> "工单 #" + flow.orderId() + " 第 " + flow.repairRound() + " 轮验收未通过，原因："
                    + (flow.reason() == null ? "见详情" : flow.reason());
            case "COMPLETE_REPAIR" -> "工单 #" + flow.orderId() + " 已完成维修，请及时验收。";
            default -> "工单 #" + flow.orderId() + " 状态已更新为 " + flow.toStatus() + "（动作：" + flow.action() + "）。";
        };
    }
}
