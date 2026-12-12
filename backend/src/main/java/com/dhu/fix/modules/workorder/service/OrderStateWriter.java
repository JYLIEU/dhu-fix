package com.dhu.fix.modules.workorder.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.sla.contracts.SlaDeadline;
import com.dhu.fix.modules.workorder.entity.OrderFlow;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.enums.OrderStatus;
import com.dhu.fix.modules.workorder.mapper.OrderFlowMapper;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

/**
 * 工单状态写入的唯一收口：条件更新主表（version 校验）+ 追加 order_flow + 阶段 SLA 快照，
 * 三者必须同一事务。WorkOrderServiceImpl 与 DispatchServiceImpl 共用本组件，避免两处各写一遍状态与流转。
 */
@Component
public class OrderStateWriter {

    private final RepairOrderMapper repairOrderMapper;
    private final OrderFlowMapper orderFlowMapper;
    private final OrderPhaseSlaWriter orderPhaseSlaWriter;
    private final Clock clock;

    public OrderStateWriter(RepairOrderMapper repairOrderMapper,
                            OrderFlowMapper orderFlowMapper,
                            OrderPhaseSlaWriter orderPhaseSlaWriter,
                            Clock clock) {
        this.repairOrderMapper = repairOrderMapper;
        this.orderFlowMapper = orderFlowMapper;
        this.orderPhaseSlaWriter = orderPhaseSlaWriter;
        this.clock = clock;
    }

    /**
     * 应用一次状态变更。调用方必须已在事务内锁行并完成状态机与权限校验。
     *
     * @param sla 新阶段的截止时间与规则版本；无 SLA 规则时为空
     * @return 变更后的工单（内存对象已同步更新，version +1）
     */
    public RepairOrder apply(RepairOrder order,
                             OrderStatus target,
                             OrderAction action,
                             Actor actor,
                             String reason,
                             Long newWorkerId,
                             Instant phaseStartedAt,
                             SlaDeadline sla,
                             int consecutiveTimeoutReassigns) {
        Instant now = Instant.now(clock);
        String fromStatus = order.getStatus();
        Long oldWorkerId = order.getWorkerId();
        long expectedVersion = order.getVersion();
        Integer repairRound = order.getRepairRound() == null ? 1 : order.getRepairRound();
        Instant deadline = sla == null ? null : sla.deadline();
        Long slaRuleVersion = sla == null ? null : (long) sla.ruleVersion();

        int affected = repairOrderMapper.updateStatus(
                order.getId(),
                expectedVersion,
                target.name(),
                newWorkerId,
                repairRound,
                slaRuleVersion,
                phaseStartedAt,
                deadline,
                consecutiveTimeoutReassigns,
                null,
                null,
                target == OrderStatus.COMPLETED ? now : null,
                now
        );
        if (affected != 1) {
            throw new BusinessException(409, "工单已被其他操作修改，请刷新后重试");
        }

        OrderFlow flow = new OrderFlow();
        flow.setOrderId(order.getId());
        flow.setVersion(expectedVersion + 1);
        flow.setRepairRound(repairRound);
        flow.setAction(action.name());
        flow.setFromStatus(fromStatus);
        flow.setToStatus(target.name());
        flow.setCampusId(order.getCampusId());
        flow.setActorUserId(actor == null ? null : actor.userId());
        flow.setOldWorkerId(oldWorkerId);
        flow.setNewWorkerId(newWorkerId);
        flow.setReason(reason);
        flow.setOccurredAt(now);
        orderFlowMapper.insert(flow);

        orderPhaseSlaWriter.record(order.getId(), repairRound, target, phaseStartedAt, sla, now);

        order.setStatus(target.name());
        order.setWorkerId(newWorkerId);
        order.setRepairRound(repairRound);
        order.setPhaseStartedAt(phaseStartedAt);
        order.setDeadline(deadline);
        order.setConsecutiveTimeoutReassigns(consecutiveTimeoutReassigns);
        order.setVersion(expectedVersion + 1);
        order.setUpdatedAt(now);
        if (target == OrderStatus.COMPLETED) {
            order.setCompletedAt(now);
        }
        return order;
    }

    public static OrderSnapshot toSnapshot(RepairOrder order) {
        return new OrderSnapshot(
                order.getId(),
                order.getReporterId(),
                order.getWorkerId(),
                order.getCategoryId() == null ? 0L : order.getCategoryId(),
                order.getLocationId() == null ? 0L : order.getLocationId(),
                order.getPriority(),
                order.getStatus(),
                order.getVersion() == null ? 0L : order.getVersion(),
                order.getRepairRound() == null ? 1 : order.getRepairRound(),
                order.getDeadline()
        );
    }
}
