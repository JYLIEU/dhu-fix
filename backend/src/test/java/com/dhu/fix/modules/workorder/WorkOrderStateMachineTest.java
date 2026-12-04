package com.dhu.fix.modules.workorder;

import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.workorder.enums.OrderStatus;
import com.dhu.fix.modules.workorder.state.WorkOrderStateMachine;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 状态机单元测试：覆盖主流程、非法转换与终态保护。
 */
class WorkOrderStateMachineTest {

    @Test
    void shouldFollowHappyPathFromReviewToCompleted() {
        assertEquals(OrderStatus.TO_ASSIGN,
                WorkOrderStateMachine.target(OrderStatus.PENDING_REVIEW, OrderAction.REVIEW_APPROVE));
        assertEquals(OrderStatus.ASSIGNED,
                WorkOrderStateMachine.target(OrderStatus.TO_ASSIGN, OrderAction.ASSIGN));
        assertEquals(OrderStatus.PROCESSING,
                WorkOrderStateMachine.target(OrderStatus.ASSIGNED, OrderAction.ACCEPT));
        assertEquals(OrderStatus.TO_ACCEPT,
                WorkOrderStateMachine.target(OrderStatus.PROCESSING, OrderAction.COMPLETE_REPAIR));
        assertEquals(OrderStatus.COMPLETED,
                WorkOrderStateMachine.target(OrderStatus.TO_ACCEPT, OrderAction.ACCEPT_RESULT));
    }

    @Test
    void shouldSupportReviewLoopAndCancel() {
        assertEquals(OrderStatus.NEED_INFO,
                WorkOrderStateMachine.target(OrderStatus.PENDING_REVIEW, OrderAction.REQUEST_INFO));
        assertEquals(OrderStatus.PENDING_REVIEW,
                WorkOrderStateMachine.target(OrderStatus.NEED_INFO, OrderAction.RESUBMIT));
        assertEquals(OrderStatus.CANCELLED,
                WorkOrderStateMachine.target(OrderStatus.NEED_INFO, OrderAction.CANCEL));
        assertEquals(OrderStatus.REJECTED,
                WorkOrderStateMachine.target(OrderStatus.PENDING_REVIEW, OrderAction.REVIEW_REJECT));
    }

    @Test
    void shouldSupportReworkRound() {
        assertEquals(OrderStatus.REWORK,
                WorkOrderStateMachine.target(OrderStatus.TO_ACCEPT, OrderAction.REQUEST_REWORK));
        assertEquals(OrderStatus.TO_ASSIGN,
                WorkOrderStateMachine.target(OrderStatus.REWORK, OrderAction.REQUEUE_REWORK));
        assertTrue(WorkOrderStateMachine.incrementsRound(OrderAction.REQUEST_REWORK));
        assertFalse(WorkOrderStateMachine.incrementsRound(OrderAction.ACCEPT_RESULT));
    }

    @Test
    void shouldRejectIllegalTransitionsWith409() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> WorkOrderStateMachine.target(OrderStatus.PENDING_REVIEW, OrderAction.ACCEPT));
        assertEquals(409, ex.getCode());

        BusinessException terminal = assertThrows(BusinessException.class,
                () -> WorkOrderStateMachine.target(OrderStatus.COMPLETED, OrderAction.CANCEL));
        assertEquals(409, terminal.getCode());
    }

    @Test
    void shouldOnlyCancelBeforeAssignment() {
        assertTrue(OrderStatus.PENDING_REVIEW.isCancellable());
        assertTrue(OrderStatus.TO_ASSIGN.isCancellable());
        assertFalse(OrderStatus.PROCESSING.isCancellable());
        assertTrue(OrderStatus.COMPLETED.isTerminal());
        assertFalse(OrderStatus.REWORK.isTerminal());
    }
}
