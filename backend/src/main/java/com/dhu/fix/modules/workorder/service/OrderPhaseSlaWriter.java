package com.dhu.fix.modules.workorder.service;

import com.dhu.fix.modules.sla.contracts.SlaDeadline;
import com.dhu.fix.modules.workorder.entity.OrderPhaseSla;
import com.dhu.fix.modules.workorder.enums.OrderStatus;
import com.dhu.fix.modules.workorder.mapper.OrderPhaseSlaMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

/**
 * 阶段 SLA 快照写入（M2-D）：每次主状态变更在同一事务内关闭上一阶段并开启新阶段，
 * 完整保留工单、维修轮次、阶段起止时间、阶段 deadline 与规则版本。
 * 终态只关闭不新开，保证历史阶段数据不被后续规则或轮次覆盖。
 */
@Component
public class OrderPhaseSlaWriter {

    private static final Map<OrderStatus, String> PHASES = Map.of(
            OrderStatus.PENDING_REVIEW, "REVIEW",
            OrderStatus.NEED_INFO, "REVIEW",
            OrderStatus.TO_ASSIGN, "DISPATCH",
            OrderStatus.ASSIGNED, "ACCEPT",
            OrderStatus.PROCESSING, "REPAIR",
            OrderStatus.TO_ACCEPT, "ACCEPTANCE",
            OrderStatus.REWORK, "REWORK");

    private final OrderPhaseSlaMapper orderPhaseSlaMapper;

    public OrderPhaseSlaWriter(OrderPhaseSlaMapper orderPhaseSlaMapper) {
        this.orderPhaseSlaMapper = orderPhaseSlaMapper;
    }

    /**
     * @param phaseStartedAt 新阶段开始时间
     * @param sla            新阶段 deadline 与规则版本；无规则时为空，如实留空而不是伪造时限
     * @param now            本次状态变更时间，同时作为上一阶段结束时间
     */
    public void record(long orderId, int repairRound, OrderStatus target, Instant phaseStartedAt,
                       SlaDeadline sla, Instant now) {
        orderPhaseSlaMapper.closeOpenPhase(orderId, now);
        String phase = PHASES.get(target);
        if (phase == null) {
            return;
        }
        OrderPhaseSla snapshot = new OrderPhaseSla();
        snapshot.setOrderId(orderId);
        snapshot.setRepairRound(repairRound);
        snapshot.setPhase(phase);
        snapshot.setPhaseStartedAt(phaseStartedAt == null ? now : phaseStartedAt);
        snapshot.setDeadline(sla == null ? null : sla.deadline());
        snapshot.setRuleVersion(sla == null ? null : (long) sla.ruleVersion());
        snapshot.setCreatedAt(now);
        orderPhaseSlaMapper.insert(snapshot);
    }
}
