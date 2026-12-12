package com.dhu.fix.modules.workorder.spi;

import com.dhu.fix.modules.notification.spi.OrderFlowQueryGateway;
import com.dhu.fix.modules.workorder.mapper.OrderFlowMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * M2-B 契约落地：为 M4 通知补扫提供 order_flow 单调游标。
 *
 * <p>findFlowIdWatermarkSince 只统计严格早于给定时间的最大 id，M4 在此基础上再回看 50 条，
 * 以覆盖长事务迟提交造成的空洞。</p>
 */
@Component
public class M2OrderFlowQueryAdapter implements OrderFlowQueryGateway {

    private final OrderFlowMapper orderFlowMapper;

    public M2OrderFlowQueryAdapter(OrderFlowMapper orderFlowMapper) {
        this.orderFlowMapper = orderFlowMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public long findFlowIdWatermarkSince(Instant since) {
        if (since == null) {
            return 0L;
        }
        Long watermark = orderFlowMapper.findFlowIdWatermarkSince(since);
        return watermark == null ? 0L : watermark;
    }

    @Override
    @Transactional(readOnly = true)
    public List<com.dhu.fix.modules.notification.spi.OrderFlowView> listFlowsAfter(long scanFrom, int limit) {
        if (limit <= 0) {
            return List.of();
        }
        List<com.dhu.fix.modules.workorder.vo.OrderFlowView> rows =
                orderFlowMapper.listFlowsAfter(scanFrom, limit);
        List<com.dhu.fix.modules.notification.spi.OrderFlowView> result = new ArrayList<>(rows.size());
        for (com.dhu.fix.modules.workorder.vo.OrderFlowView row : rows) {
            result.add(new com.dhu.fix.modules.notification.spi.OrderFlowView(
                    row.getId(),
                    row.getOrderId(),
                    row.getVersion() == null ? 0L : row.getVersion(),
                    row.getRepairRound() == null ? 1 : row.getRepairRound(),
                    row.getAction(),
                    row.getFromStatus(),
                    row.getToStatus(),
                    row.getActorUserId(),
                    row.getReporterId(),
                    row.getCampusId(),
                    row.getOldWorkerId(),
                    row.getNewWorkerId(),
                    row.getOccurredAt(),
                    row.getReason()
            ));
        }
        return result;
    }
}
