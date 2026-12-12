package com.dhu.fix.modules.workorder.service;

import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.mapper.OrderFlowMapper;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import com.dhu.fix.modules.workorder.spi.CampusResolverPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * 历史空校区工单回填服务（M4-06-D1 数据补齐）。
 *
 * <p>处理口径（与 M4 约定）：
 * <ul>
 *   <li>仅回填 campus_id 为空且 location_id 非空的工单；</li>
 *   <li>能通过 M1 resolveCampusId 可靠解析根校区的，回填 repair_order.campus_id，
 *       并同步补齐对应 order_flow.campus_id；</li>
 *   <li>无法解析的保留 campus_id = NULL，不指定默认校区；</li>
 *   <li>幂等：UPDATE 仅作用于 campus_id IS NULL 的行，重复执行不覆盖已有归属，
 *       不修改工单状态、维修轮次、业务时间及历史 SLA 快照。</li>
 * </ul>
 *
 * <p>依赖 M1 提供的 CampusResolverPort 权威实现；在 M1 接入前运行会全部计为 unresolved。</p>
 */
@Component
public class CampusBackfillService {

    private final RepairOrderMapper repairOrderMapper;
    private final OrderFlowMapper orderFlowMapper;
    private final CampusResolverPort campusResolverPort;

    public CampusBackfillService(RepairOrderMapper repairOrderMapper,
                                 OrderFlowMapper orderFlowMapper,
                                 CampusResolverPort campusResolverPort) {
        this.repairOrderMapper = repairOrderMapper;
        this.orderFlowMapper = orderFlowMapper;
        this.campusResolverPort = campusResolverPort;
    }

    @Transactional(rollbackFor = Exception.class)
    public CampusBackfillResult backfill() {
        List<RepairOrder> orders = repairOrderMapper.selectOrdersWithoutCampus();
        int resolved = 0;
        int unresolved = 0;
        for (RepairOrder order : orders) {
            if (order.getLocationId() == null) {
                unresolved++;
                continue;
            }
            Optional<Long> campusId = campusResolverPort.resolveCampusId(order.getLocationId());
            if (campusId.isPresent()) {
                repairOrderMapper.updateCampusIdIfNull(order.getId(), campusId.get());
                orderFlowMapper.updateCampusIdByOrderIdIfNull(order.getId(), campusId.get());
                resolved++;
            } else {
                unresolved++;
            }
        }
        return new CampusBackfillResult(orders.size(), resolved, unresolved);
    }
}
