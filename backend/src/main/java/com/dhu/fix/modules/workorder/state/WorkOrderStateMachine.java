package com.dhu.fix.modules.workorder.state;

import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.workorder.enums.OrderStatus;

import java.util.Map;
import java.util.Set;

/**
 * 工单状态机（M2 唯一所有者）。
 *
 * <p>所有非法转换统一抛出 409，避免调用方靠字符串判断状态而绕过规则。
 * 分配类动作（ASSIGN / CLAIM / TRANSFER）必须经 DispatchService 公共命令进入，
 * 本类只负责状态合法性，不负责锁与容量。</p>
 */
public final class WorkOrderStateMachine {

    private static final Map<OrderStatus, Map<OrderAction, OrderStatus>> TRANSITIONS = Map.of(
            OrderStatus.PENDING_REVIEW, Map.of(
                    OrderAction.REQUEST_INFO, OrderStatus.NEED_INFO,
                    OrderAction.REVIEW_REJECT, OrderStatus.REJECTED,
                    OrderAction.REVIEW_APPROVE, OrderStatus.TO_ASSIGN,
                    OrderAction.CANCEL, OrderStatus.CANCELLED
            ),
            OrderStatus.NEED_INFO, Map.of(
                    OrderAction.RESUBMIT, OrderStatus.PENDING_REVIEW,
                    OrderAction.CANCEL, OrderStatus.CANCELLED
            ),
            OrderStatus.TO_ASSIGN, Map.of(
                    OrderAction.CANCEL, OrderStatus.CANCELLED,
                    OrderAction.ASSIGN, OrderStatus.ASSIGNED,
                    OrderAction.CLAIM, OrderStatus.ASSIGNED
            ),
            OrderStatus.ASSIGNED, Map.of(
                    OrderAction.DECLINE, OrderStatus.TO_ASSIGN,
                    OrderAction.REQUEUE_TIMEOUT, OrderStatus.TO_ASSIGN,
                    OrderAction.ACCEPT, OrderStatus.PROCESSING
            ),
            OrderStatus.PROCESSING, Map.of(
                    OrderAction.TRANSFER, OrderStatus.TO_ASSIGN,
                    OrderAction.COMPLETE_REPAIR, OrderStatus.TO_ACCEPT
            ),
            OrderStatus.TO_ACCEPT, Map.of(
                    OrderAction.ACCEPT_RESULT, OrderStatus.COMPLETED,
                    OrderAction.REQUEST_REWORK, OrderStatus.REWORK
            ),
            OrderStatus.REWORK, Map.of(
                    OrderAction.REQUEUE_REWORK, OrderStatus.TO_ASSIGN
            )
    );

    private static final Set<OrderAction> REJECTED_FROM_RECEIVE = Set.of(OrderAction.DECLINE, OrderAction.REQUEUE_TIMEOUT);

    private static final Set<OrderAction> ROUND_INCREMENT = Set.of(OrderAction.REQUEST_REWORK, OrderAction.REQUEUE_REWORK);

    private WorkOrderStateMachine() {
    }

    /**
     * 计算目标状态；非法转换抛 409。
     */
    public static OrderStatus target(OrderStatus current, OrderAction action) {
        Map<OrderAction, OrderStatus> byAction = TRANSITIONS.get(current);
        if (byAction == null) {
            throw new BusinessException(409, "工单已处于终态，不能执行[" + action + "]");
        }
        OrderStatus target = byAction.get(action);
        if (target == null) {
            throw new BusinessException(409, "状态[" + current + "]不允许执行操作[" + action + "]");
        }
        return target;
    }

    /**
     * 该动作是否会清空当前维修人员并释放容量（拒单、超时重派、转派）。
     */
    public static boolean releasesWorker(OrderAction action) {
        return action == OrderAction.DECLINE
                || action == OrderAction.REQUEUE_TIMEOUT
                || action == OrderAction.TRANSFER;
    }

    /**
     * 该动作是否进入返修轮次并递增 repair_round。
     */
    public static boolean incrementsRound(OrderAction action) {
        return ROUND_INCREMENT.contains(action);
    }

    /**
     * 拒单/超时重派是否记入“跨轮连续超时重派”计数（返修后清零）。
     */
    public static boolean countsTimeoutReassign(OrderAction action) {
        return REJECTED_FROM_RECEIVE.contains(action);
    }

    public static void requireNotTerminal(OrderStatus current) {
        if (current.isTerminal()) {
            throw new BusinessException(409, "工单已结束，不能继续操作");
        }
    }
}
