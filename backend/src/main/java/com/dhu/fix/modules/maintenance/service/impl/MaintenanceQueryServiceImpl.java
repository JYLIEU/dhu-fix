package com.dhu.fix.modules.maintenance.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.inventory.mapper.MaterialRequestDetailMapper;
import com.dhu.fix.modules.maintenance.contracts.MaintenanceQueryService;
import com.dhu.fix.modules.maintenance.contracts.RepairRecordView;
import com.dhu.fix.modules.maintenance.entity.RepairRecord;
import com.dhu.fix.modules.maintenance.enums.RepairProgress;
import com.dhu.fix.modules.maintenance.mapper.RepairRecordMapper;
import com.dhu.fix.modules.maintenance.support.OrderAccessGuard;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class MaintenanceQueryServiceImpl implements MaintenanceQueryService {

    private final RepairRecordMapper repairRecordMapper;
    private final MaterialRequestDetailMapper detailMapper;
    private final OrderAccessGuard accessGuard;

    public MaintenanceQueryServiceImpl(RepairRecordMapper repairRecordMapper,
                                       MaterialRequestDetailMapper detailMapper,
                                       OrderAccessGuard accessGuard) {
        this.repairRecordMapper = repairRecordMapper;
        this.detailMapper = detailMapper;
        this.accessGuard = accessGuard;
    }

    @Override
    public boolean isSettled(long orderId, int round) {
        return detailMapper.countUnsettledByOrderAndRound(orderId, round) == 0;
    }

    @Override
    public List<RepairRecordView> listRecords(long orderId, Actor actor) {
        accessGuard.requireVisible(orderId, actor);
        List<RepairRecord> records = repairRecordMapper.selectByOrderId(orderId);
        List<RepairRecordView> views = new ArrayList<>(records.size());
        for (RepairRecord record : records) {
            // 已写完工时间的记录一律按已完工返回，避免历史数据里残留的子状态（如 PROCESSING）让验收方看到"维修施工中"。
            String progress = record.getFinishedAt() != null ? RepairProgress.COMPLETED.name() : record.getProgress();
            views.add(new RepairRecordView(record.getId(), record.getRepairRound(), record.getWorkerId(),
                    progress, record.getDiagnosis(), record.getMeasures(),
                    record.getStartedAt(), record.getFinishedAt()));
        }
        return views;
    }
}
