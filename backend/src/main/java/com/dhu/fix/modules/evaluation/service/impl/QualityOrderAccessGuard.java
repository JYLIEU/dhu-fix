package com.dhu.fix.modules.evaluation.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.evaluation.spi.WorkOrderLifecycleGateway;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.sla.spi.SlaOrderCandidate;
import com.dhu.fix.modules.sla.spi.SlaOrderQueryGateway;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * M4 工单质量只读接口统一 Fail-Closed 权限守卫：
 * <ul>
 *     <li>严格校验登录态与 M2 工单基础可见性；</li>
 *     <li>SYS_ADMIN / 系统任务全局放行；</li>
 *     <li>多角色下按本人报修或当前派工个人关系放行，不扩大单一角色权限；</li>
 *     <li>LOGISTICS_ADMIN 严格基于持久化 repair_order.campus_id 快照执行校区隔离与 Fail-Closed。</li>
 * </ul>
 */
@Component
public class QualityOrderAccessGuard {

    private final ObjectProvider<WorkOrderLifecycleGateway> lifecycleGatewayProvider;
    private final ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider;
    private final ObjectProvider<SlaOrderQueryGateway> slaOrderQueryGatewayProvider;

    public QualityOrderAccessGuard(ObjectProvider<WorkOrderLifecycleGateway> lifecycleGatewayProvider,
                                   ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider,
                                   ObjectProvider<SlaOrderQueryGateway> slaOrderQueryGatewayProvider) {
        this.lifecycleGatewayProvider = lifecycleGatewayProvider;
        this.directoryGatewayProvider = directoryGatewayProvider;
        this.slaOrderQueryGatewayProvider = slaOrderQueryGatewayProvider;
    }

    public OrderSnapshot requireAccess(long orderId, Actor actor) {
        if (actor == null || actor.userId() == null) {
            throw new BusinessException(401, "未登录");
        }
        WorkOrderLifecycleGateway lifecycle = lifecycleGatewayProvider == null
                ? null
                : lifecycleGatewayProvider.getIfAvailable();
        if (lifecycle == null) {
            throw new BusinessException(503, "M2 工单查询服务尚未接入");
        }
        OrderSnapshot snapshot = lifecycle.requireVisible(orderId, actor);

        if (actor.system() || RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            return snapshot;
        }

        if (actor.roles().contains(RoleCodes.REPORTER)
                && snapshot != null
                && Objects.equals(snapshot.reporterId(), actor.userId())) {
            return snapshot;
        }

        if (actor.roles().contains(RoleCodes.WORKER)
                && snapshot != null
                && snapshot.workerId() != null) {
            IdentityDirectoryGateway directory = requireDirectoryGateway("M1 人员目录服务暂不可用，拒绝放行");
            OptionalLong workerUserId;
            try {
                workerUserId = directory.findUserIdByWorkerId(snapshot.workerId());
            } catch (RuntimeException ex) {
                throw new BusinessException(503, "M1 人员目录服务暂不可用，拒绝放行");
            }
            if (workerUserId != null && workerUserId.isPresent() && workerUserId.getAsLong() == actor.userId()) {
                return snapshot;
            }
        }

        if (actor.roles().contains(RoleCodes.LOGISTICS_ADMIN)) {
            SlaOrderQueryGateway slaOrderQuery = slaOrderQueryGatewayProvider == null
                    ? null
                    : slaOrderQueryGatewayProvider.getIfAvailable();
            if (slaOrderQuery == null) {
                throw new BusinessException(503, "M2 工单校区查询服务暂不可用，拒绝放行");
            }
            Optional<SlaOrderCandidate> candidateOpt;
            try {
                candidateOpt = slaOrderQuery.findByOrderId(orderId);
            } catch (RuntimeException ex) {
                throw new BusinessException(503, "M2 工单校区查询服务暂不可用，拒绝放行");
            }
            if (candidateOpt == null || candidateOpt.isEmpty() || candidateOpt.get().campusId() <= 0) {
                throw new BusinessException(403, "无法确认工单所属校区，拒绝访问");
            }

            IdentityDirectoryGateway directory = requireDirectoryGateway("M1 校区权限服务暂不可用，拒绝放行");
            List<Long> allowedCampusIds;
            try {
                allowedCampusIds = directory.listCampusIds(actor.userId());
            } catch (RuntimeException ex) {
                throw new BusinessException(503, "M1 校区权限服务暂不可用，拒绝放行");
            }
            if (allowedCampusIds == null || allowedCampusIds.isEmpty()) {
                throw new BusinessException(403, "当前后勤管理员未配置有效管辖校区，拒绝访问");
            }
            if (!allowedCampusIds.contains(candidateOpt.get().campusId())) {
                throw new BusinessException(403, "无权访问跨校区工单质量信息");
            }
            return snapshot;
        }

        throw new BusinessException(403, "无权访问该工单质量信息");
    }

    private IdentityDirectoryGateway requireDirectoryGateway(String unavailableMessage) {
        IdentityDirectoryGateway directory = directoryGatewayProvider == null
                ? null
                : directoryGatewayProvider.getIfAvailable();
        if (directory == null) {
            throw new BusinessException(503, unavailableMessage);
        }
        return directory;
    }
}
