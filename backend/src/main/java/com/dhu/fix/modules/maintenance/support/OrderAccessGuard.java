package com.dhu.fix.modules.maintenance.support;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.maintenance.mapper.MaintenanceTaskMapper;
import com.dhu.fix.modules.maintenance.vo.MaintenanceTaskView;
import org.springframework.stereotype.Component;

/**
 * 维修/成本只读查询的工单可见性校验。
 * 报修人本人、当前指派维修人员、后勤/系统管理员可见；其他身份返回 404 以避免泄漏。
 */
@Component
public class OrderAccessGuard {

    private final MaintenanceTaskMapper taskMapper;

    public OrderAccessGuard(MaintenanceTaskMapper taskMapper) {
        this.taskMapper = taskMapper;
    }

    public MaintenanceTaskView requireVisible(long orderId, Actor actor) {
        MaintenanceTaskView order = taskMapper.selectByOrderId(orderId);
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        if (RoleGuard.isAdmin(actor)) {
            return order;
        }
        if (actor.userId() != null && actor.userId().equals(order.getReporterId())) {
            return order;
        }
        Long workerId = actor.userId() == null ? null : taskMapper.selectWorkerIdByUserId(actor.userId());
        if (workerId != null && workerId.equals(order.getWorkerId())) {
            return order;
        }
        throw new BusinessException(404, "工单不存在");
    }
}
