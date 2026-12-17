package com.dhu.fix.modules.notification.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.evaluation.spi.WorkOrderLifecycleGateway;
import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.contracts.NotificationService;
import com.dhu.fix.modules.notification.service.UrgeService;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.notification.spi.UrgeRateLimitGateway;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;

@Service
public class UrgeServiceImpl implements UrgeService {

    private static final long URGE_WINDOW_SECONDS = 1800L;
    private static final Set<String> URGEABLE_STATUSES = Set.of(
            "PENDING_REVIEW", "TO_ASSIGN", "ASSIGNED", "PROCESSING", "REWORK"
    );

    private final ObjectProvider<WorkOrderLifecycleGateway> lifecycleGatewayProvider;
    private final ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider;
    private final ObjectProvider<UrgeRateLimitGateway> rateLimitGatewayProvider;
    private final NotificationService notificationService;
    private final Clock clock;

    public UrgeServiceImpl(ObjectProvider<WorkOrderLifecycleGateway> lifecycleGatewayProvider,
                           ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider,
                           ObjectProvider<UrgeRateLimitGateway> rateLimitGatewayProvider,
                           NotificationService notificationService,
                           Clock clock) {
        this.lifecycleGatewayProvider = lifecycleGatewayProvider;
        this.directoryGatewayProvider = directoryGatewayProvider;
        this.rateLimitGatewayProvider = rateLimitGatewayProvider;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    private OrderSnapshot requireOwnedOrder(long orderId, Actor actor) {
        if (actor == null || actor.userId() == null) {
            throw new BusinessException(401, "未登录");
        }
        WorkOrderLifecycleGateway lifecycle = lifecycleGatewayProvider.getIfAvailable();
        if (lifecycle == null) {
            throw new BusinessException(503, "依赖服务尚未接入，暂时无法催办");
        }
        OrderSnapshot snapshot = lifecycle.requireVisible(orderId, actor);
        if (!Objects.equals(snapshot.reporterId(), actor.userId())) {
            throw new BusinessException(403, "仅原报修人可对该工单发起催办");
        }
        return snapshot;
    }

    private IdentityDirectoryGateway requireDirectory() {
        IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
        if (directory == null) {
            throw new BusinessException(503, "依赖服务尚未接入，暂时无法催办");
        }
        return directory;
    }

    @Override
    public boolean canNotify(long orderId, Actor actor) {
        OrderSnapshot snapshot = requireOwnedOrder(orderId, actor);
        return URGEABLE_STATUSES.contains(snapshot.status()) && !resolveReceivers(snapshot, requireDirectory()).isEmpty();
    }

    @Override
    @OperationLog(action = "ORDER_URGE", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    public void urge(long orderId, Actor actor) {
        OrderSnapshot snapshot = requireOwnedOrder(orderId, actor);
        if (!URGEABLE_STATUSES.contains(snapshot.status())) {
            throw new BusinessException(409, "当前工单状态不允许催办：" + snapshot.status());
        }

        UrgeRateLimitGateway rateLimiter = rateLimitGatewayProvider.getIfAvailable();
        if (rateLimiter == null) {
            throw new BusinessException(503, "依赖服务尚未接入，暂时无法催办");
        }
        Set<Long> receivers = resolveReceivers(snapshot, requireDirectory());
        if (receivers.isEmpty()) {
            throw new BusinessException(409, "当前工单暂无可通知的处理人");
        }

        // 严禁绕过限流：先确认存在可通知处理人，再消费 30 分钟限流配额（Redis/限流不可用抛 503）
        rateLimiter.checkAndConsume(actor.userId(), orderId, URGE_WINDOW_SECONDS, 1);

        long windowBucket = clock.instant().getEpochSecond() / URGE_WINDOW_SECONDS;
        String eventKey = "urge:" + orderId + ":" + windowBucket;
        String content = ("ASSIGNED".equals(snapshot.status()) || "PROCESSING".equals(snapshot.status()))
                ? "工单#" + orderId + "收到催办请求，请及时处理并更新维修进度。"
                : "工单#" + orderId + "收到催办请求，请及时处理。";

        for (Long receiverId : receivers) {
            notificationService.publish(new NotificationCommand(
                    eventKey, receiverId, orderId, "URGE", content
            ));
        }
    }

    private Set<Long> resolveReceivers(OrderSnapshot snapshot, IdentityDirectoryGateway directory) {
        Set<Long> receivers = new LinkedHashSet<>();
        if ("ASSIGNED".equals(snapshot.status()) || "PROCESSING".equals(snapshot.status())) {
            if (snapshot.workerId() != null) {
                OptionalLong workerUserId = directory.findUserIdByWorkerId(snapshot.workerId());
                workerUserId.ifPresent(receivers::add);
            }
        } else {
            long campusId = directory.resolveCampusIdByLocationId(snapshot.locationId());
            if (campusId > 0) {
                List<Long> admins = directory.listAdminUserIdsByCampus(campusId);
                if (admins != null) {
                    receivers.addAll(admins);
                }
            }
        }
        return receivers;
    }
}
