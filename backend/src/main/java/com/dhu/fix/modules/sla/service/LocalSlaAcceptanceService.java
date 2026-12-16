package com.dhu.fix.modules.sla.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.notification.task.OrderFlowNotificationCompensator;
import com.dhu.fix.modules.sla.enums.SlaEventType;
import com.dhu.fix.modules.sla.service.impl.SlaEventServiceImpl;
import com.dhu.fix.modules.sla.spi.SlaOrderCandidate;
import com.dhu.fix.modules.sla.vo.SlaEventVO;
import com.dhu.fix.modules.workorder.contracts.WorkOrderQueryService;
import com.dhu.fix.modules.workorder.vo.OrderFlowView;
import com.dhu.fix.modules.workorder.vo.OrderView;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class LocalSlaAcceptanceService {
    private static final Map<Long, String> ALLOWED_ORDERS = Map.of(
            34L, "M4-TEST-TIMEOUT", 35L, "M4-TEST-REPAIR-TIMEOUT");
    private static final int FLOW_PAGE_SIZE = 100;
    // M2-C caps consecutive timeout reassignments at two.
    private static final int MAX_TIMEOUT_REASSIGNS = 2;

    private final Environment environment;
    private final ObjectProvider<WorkOrderQueryService> orders;
    private final SlaEventServiceImpl events;
    private final OrderFlowNotificationCompensator compensator;
    private final Clock clock;

    public LocalSlaAcceptanceService(Environment environment, ObjectProvider<WorkOrderQueryService> orders,
                                     SlaEventServiceImpl events, OrderFlowNotificationCompensator compensator,
                                     Clock clock) {
        this.environment = environment;
        this.orders = orders;
        this.events = events;
        this.compensator = compensator;
        this.clock = clock;
    }

    public boolean available(Actor actor) {
        return environment.acceptsProfiles(Profiles.of("local & !prod & !production"))
                && "127.0.0.1".equals(environment.getProperty("server.address"))
                && environment.getProperty("dhu-fix.m4.local-acceptance.enabled", Boolean.class, false)
                && !environment.getProperty("dhu-fix.m4.scheduling.enabled", Boolean.class, true)
                && RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)
                && !actor.system();
    }

    public Preview preview(long orderId, String orderNo, Actor actor) {
        OrderView order = checkedOrder(orderId, orderNo, actor);
        return preview(order, clock.instant(), consecutiveTimeoutReassigns(order, actor));
    }

    @OperationLog(action = "SLA_LOCAL_EXECUTE", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    public SlaEventVO execute(long orderId, Confirmation confirmation, Actor actor) {
        OrderView order = checkedOrder(orderId, confirmation.orderNo(), actor);
        Instant now = clock.instant();
        if (!Objects.equals(order.getVersion(), confirmation.version())
                || !Objects.equals(order.getRepairRound(), confirmation.repairRound())
                || !Objects.equals(order.getStatus(), confirmation.status())
                || !Objects.equals(order.getDeadline(), confirmation.deadline())) {
            throw new BusinessException(409, "工单阶段或截止时间已变化，请重新预览");
        }
        Preview preview = preview(order, now, null);
        if (!preview.eligible()) {
            throw new BusinessException(409, "当前工单不符合超时处置条件，请重新预览");
        }
        return events.processDeadlineEvent(candidate(order), preview.eventType(), now);
    }

    @OperationLog(action = "NOTIFICATION_LOCAL_COMPENSATE", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    public Compensation compensate(long orderId, String orderNo, Actor actor) {
        OrderView order = checkedOrder(orderId, orderNo, actor);
        WorkOrderQueryService query = orders.getObject();
        List<Long> failedFlowIds = new ArrayList<>();
        int checked = 0;
        int pageNumber = 1;
        long initialTotal = 0;
        do {
            var page = query.listFlows(orderId, pageNumber, FLOW_PAGE_SIZE, actor);
            if (pageNumber == 1) {
                initialTotal = page.total();
            }
            for (var flow : page.records()) {
                if (flow.getVersion() == null || flow.getVersion() > order.getVersion()) {
                    continue;
                }
                checked++;
                if (!compensator.compensateCommittedFlow(flow)) {
                    failedFlowIds.add(flow.getId());
                }
            }
            pageNumber++;
        } while ((long) (pageNumber - 1) * FLOW_PAGE_SIZE < initialTotal);
        return new Compensation(checked, List.copyOf(failedFlowIds));
    }

    private OrderView checkedOrder(long orderId, String orderNo, Actor actor) {
        if (!available(actor)) {
            throw new BusinessException(403, "仅本地验收模式下的系统管理员可操作");
        }
        String expected = ALLOWED_ORDERS.get(orderId);
        if (expected == null || !expected.equals(orderNo)) {
            throw new BusinessException(403, "工单 ID 与业务编号不在验收白名单内");
        }
        WorkOrderQueryService query = orders.getIfAvailable();
        if (query == null) {
            throw new BusinessException(503, "工单查询服务不可用");
        }
        OrderView order = query.getDetail(orderId, actor);
        if (!Objects.equals(order.getId(), orderId) || !expected.equals(order.getOrderNo())) {
            throw new BusinessException(403, "实际工单与验收白名单不匹配");
        }
        return order;
    }

    private int consecutiveTimeoutReassigns(OrderView order, Actor actor) {
        WorkOrderQueryService query = orders.getIfAvailable();
        int consecutive = 0;
        for (int page = 1; ; page++) {
            var flows = query.listFlows(order.getId(), page, FLOW_PAGE_SIZE, actor);
            for (OrderFlowView flow : flows.records()) {
                if (flow.getVersion() == null || flow.getVersion() > order.getVersion()) {
                    continue;
                }
                switch (flow.getAction()) {
                    case "ACCEPT", "REQUEST_REWORK" -> consecutive = 0;
                    case "REQUEUE_TIMEOUT" -> consecutive++;
                    default -> { }
                }
            }
            if ((long) page * FLOW_PAGE_SIZE >= flows.total()) {
                return consecutive;
            }
        }
    }

    private Preview preview(OrderView order, Instant now, Integer consecutiveTimeoutReassigns) {
        SlaEventType type = switch (order.getStatus()) {
            case "ASSIGNED" -> SlaEventType.ACCEPT_TIMEOUT;
            case "PROCESSING" -> SlaEventType.REPAIR_TIMEOUT;
            default -> null;
        };
        boolean eligible = type != null && order.getDeadline() != null && !order.getDeadline().isAfter(now);
        SlaEventVO event = type == null ? null : events.deadlineEvent(candidate(order), type);
        String action = type == null ? "当前工单阶段不支持超时处置"
                : order.getDeadline() == null ? "当前阶段没有截止时间"
                : !eligible ? "尚未超时，截止后可预览并执行"
                : type == SlaEventType.REPAIR_TIMEOUT ? "发送维修超时提醒，继续维修"
                : consecutiveTimeoutReassigns != null && consecutiveTimeoutReassigns >= MAX_TIMEOUT_REASSIGNS
                        ? "已达连续改派上限，升级给校区后勤管理员"
                        : "尝试自动改派，候选人不足时转待派单并通知校区后勤管理员";
        return new Preview(order.getId(), order.getOrderNo(), order.getStatus(), order.getWorkerId(),
                order.getRepairRound(), order.getVersion(), order.getDeadline(), eligible, type, action,
                event, consecutiveTimeoutReassigns);
    }

    private SlaOrderCandidate candidate(OrderView order) {
        return new SlaOrderCandidate(order.getId(), order.getCampusId(), order.getReporterId(),
                order.getWorkerId(), order.getStatus(), order.getRepairRound(), order.getVersion(),
                order.getPhaseStartedAt(), order.getDeadline());
    }

    public record Confirmation(String orderNo, long version, int repairRound, String status, Instant deadline) {}

    public record Preview(long orderId, String orderNo, String status, Long workerId, int repairRound, long version,
                          Instant deadline, boolean eligible, SlaEventType eventType, String action, SlaEventVO event,
                          Integer consecutiveTimeoutReassigns) {}

    public record Compensation(int checkedFlows, List<Long> failedFlowIds) {}
}
