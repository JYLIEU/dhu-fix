package com.dhu.fix.modules.maintenance.support;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.maintenance.mapper.MaintenanceTaskMapper;
import com.dhu.fix.modules.maintenance.vo.MaintenanceTaskView;
import com.dhu.fix.modules.system.contracts.AdminScopeService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 维修/成本只读查询的工单可见性校验。
 * 报修人本人、当前指派维修人员、管理员可见；其他身份返回 404 以避免泄漏。
 * 管理员按校区隔离：SYS_ADMIN 全局可见，LOGISTICS_ADMIN 仅可见授权校区内的工单，
 * 校区归属取工单持久化的 campus_id（不随地点树变化改变），无授权或跨校区一律拒绝。
 */
@Component
public class OrderAccessGuard {

    private final MaintenanceTaskMapper taskMapper;
    private final ObjectProvider<AdminScopeService> adminScopeProvider;

    public OrderAccessGuard(MaintenanceTaskMapper taskMapper,
                            ObjectProvider<AdminScopeService> adminScopeProvider) {
        this.taskMapper = taskMapper;
        this.adminScopeProvider = adminScopeProvider;
    }

    public MaintenanceTaskView requireVisible(long orderId, Actor actor) {
        MaintenanceTaskView order = taskMapper.selectByOrderId(orderId);
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        if (RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            return order;
        }
        if (RoleGuard.hasAny(actor, RoleCodes.LOGISTICS_ADMIN)) {
            requireCampusInScope(order, actor);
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

    private void requireCampusInScope(MaintenanceTaskView order, Actor actor) {
        Long campusId = order.getCampusId();
        AdminScopeService scopes = adminScopeProvider.getIfAvailable();
        List<Long> allowed = (scopes == null || actor.userId() == null)
                ? List.of() : scopes.listCampusIds(actor.userId());
        // 未持久化校区（历史遗留或地点无法解析）的工单对后勤管理员不可见，避免跨校区泄漏
        if (campusId == null || !allowed.contains(campusId)) {
            throw new BusinessException(404, "工单不存在");
        }
    }
}
