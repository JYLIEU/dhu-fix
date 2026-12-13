package com.dhu.fix.modules.workorder.spi;

import com.dhu.fix.modules.sla.spi.SlaOrderCandidate;
import com.dhu.fix.modules.sla.spi.SlaOrderQueryGateway;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * M2-A 契约落地：M4 SLA 定时扫描按状态与截止时间批量拉取候选工单。
 * 只读查询，不加锁；抢占执行由 M4 触发 reassignExpired 命令完成。
 */
@Component
public class M2SlaOrderQueryAdapter implements SlaOrderQueryGateway {

    private final RepairOrderMapper repairOrderMapper;

    public M2SlaOrderQueryAdapter(RepairOrderMapper repairOrderMapper) {
        this.repairOrderMapper = repairOrderMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SlaOrderCandidate> findSlaCandidates(String status, Instant deadlineBeforeOrNull,
                                                     int page, int size) {
        if (status == null || status.isBlank() || size <= 0) {
            return List.of();
        }
        int safePage = Math.max(page, 1);
        int offset = (safePage - 1) * size;
        // deadlineBefore 非空表示按 deadline 的超时扫描；为空表示按阶段开始时间的周期提醒扫描，
        // 此时必须允许 deadline 为空的工单（如维修完成进入 TO_ACCEPT 后 deadline 被清空）。
        boolean requireDeadline = deadlineBeforeOrNull != null;
        List<RepairOrder> rows = repairOrderMapper.selectSlaCandidates(
                status, deadlineBeforeOrNull, requireDeadline, offset, size);
        List<SlaOrderCandidate> result = new ArrayList<>(rows.size());
        for (RepairOrder row : rows) {
            result.add(toCandidate(row));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Optional<SlaOrderCandidate> findByOrderId(long orderId) {
        RepairOrder row = repairOrderMapper.selectById(orderId);
        return row == null ? java.util.Optional.empty() : java.util.Optional.of(toCandidate(row));
    }

    private static SlaOrderCandidate toCandidate(RepairOrder row) {
        return new SlaOrderCandidate(
                row.getId(),
                row.getCampusId() == null ? 0L : row.getCampusId(),
                row.getReporterId(),
                row.getWorkerId(),
                row.getStatus(),
                row.getRepairRound() == null ? 1 : row.getRepairRound(),
                row.getVersion() == null ? 0L : row.getVersion(),
                row.getPhaseStartedAt(),
                row.getDeadline()
        );
    }
}
