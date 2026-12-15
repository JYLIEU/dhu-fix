package com.dhu.fix.modules.maintenance.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.contract.TransitionCommand;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageQuery;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.inventory.mapper.MaterialRequestDetailMapper;
import com.dhu.fix.modules.maintenance.contracts.RepairRecordView;
import com.dhu.fix.modules.maintenance.dto.AcceptOrderDTO;
import com.dhu.fix.modules.maintenance.dto.CompleteRepairDTO;
import com.dhu.fix.modules.maintenance.dto.DeclineOrderDTO;
import com.dhu.fix.modules.maintenance.dto.RepairProgressDTO;
import com.dhu.fix.modules.maintenance.entity.RepairRecord;
import com.dhu.fix.modules.maintenance.enums.RepairProgress;
import com.dhu.fix.modules.maintenance.mapper.MaintenanceTaskMapper;
import com.dhu.fix.modules.maintenance.mapper.RepairRecordMapper;
import com.dhu.fix.modules.maintenance.service.MaintenanceService;
import com.dhu.fix.modules.maintenance.vo.MaintenanceTaskView;
import com.dhu.fix.modules.workorder.contracts.WorkOrderAttachmentService;
import com.dhu.fix.modules.workorder.contracts.WorkOrderService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class MaintenanceServiceImpl implements MaintenanceService {

    private final MaintenanceTaskMapper taskMapper;
    private final RepairRecordMapper repairRecordMapper;
    private final MaterialRequestDetailMapper detailMapper;
    private final ObjectProvider<WorkOrderService> workOrderServiceProvider;
    private final ObjectProvider<WorkOrderAttachmentService> attachmentServiceProvider;

    public MaintenanceServiceImpl(MaintenanceTaskMapper taskMapper,
                                  RepairRecordMapper repairRecordMapper,
                                  MaterialRequestDetailMapper detailMapper,
                                  ObjectProvider<WorkOrderService> workOrderServiceProvider,
                                  ObjectProvider<WorkOrderAttachmentService> attachmentServiceProvider) {
        this.taskMapper = taskMapper;
        this.repairRecordMapper = repairRecordMapper;
        this.detailMapper = detailMapper;
        this.workOrderServiceProvider = workOrderServiceProvider;
        this.attachmentServiceProvider = attachmentServiceProvider;
    }

    @Override
    public PageResult<MaintenanceTaskView> listMyTasks(String status, Integer page, Integer size, Actor actor) {
        RoleGuard.requireWorker(actor);
        PageQuery pq = PageQuery.of(page, size);
        long total = taskMapper.countWorkerTasks(actor.userId(), status);
        List<MaintenanceTaskView> records = total == 0
                ? List.of()
                : taskMapper.selectWorkerTasks(actor.userId(), status, pq.offset(), pq.size());
        return PageResult.of(records, total, pq.page(), pq.size());
    }

    @Override
    public MaintenanceTaskView getMyTask(long orderId, Actor actor) {
        RoleGuard.requireWorker(actor);
        MaintenanceTaskView order = taskMapper.selectByOrderId(orderId);
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        long workerId = currentWorkerId(actor);
        if (!Long.valueOf(workerId).equals(order.getWorkerId())) {
            throw new BusinessException(404, "工单不存在或未分配给当前维修人员");
        }
        return order;
    }

    @Override
    @OperationLog(action = "REPAIR_ACCEPT", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    @Transactional(rollbackFor = Exception.class)
    public OrderSnapshot accept(long orderId, AcceptOrderDTO dto, Actor actor) {
        RoleGuard.requireWorker(actor);
        MaintenanceTaskView order = lockAssignedOrder(orderId, actor);
        long workerId = currentWorkerId(actor);

        if (!"ASSIGNED".equals(order.getStatus())) {
            if ("PROCESSING".equals(order.getStatus())) {
                RepairRecord existing = repairRecordMapper.selectByOrderAndRound(orderId, order.getRepairRound());
                if (existing != null) {
                    // 重复接单：返回当前快照，不重复创建维修记录。
                    requireRecordOwnership(existing, workerId);
                    return toSnapshot(order);
                }
            }
            throw new BusinessException(409, "当前工单状态不能接单");
        }
        requireVersion(order, dto.expectedVersion());

        OrderSnapshot snapshot = requireWorkOrderService().transition(
                new TransitionCommand(orderId, dto.expectedVersion(), OrderAction.ACCEPT, null, null), actor);
        int round = snapshot.repairRound();
        RepairRecord existing = repairRecordMapper.selectByOrderAndRound(orderId, round);
        if (existing != null) {
            // 与 M2 约定：转派/返修重派均递增 repair_round，新维修员在新轮次建立自己的记录。
            // 若旧轮次记录仍属于其他维修人员，说明轮次未按契约递增，直接拒绝以免脏归属落库。
            requireRecordOwnership(existing, workerId);
            return snapshot;
        }

        RepairRecord record = new RepairRecord();
        record.setOrderId(orderId);
        record.setRepairRound(round);
        record.setWorkerId(workerId);
        record.setProgress(RepairProgress.INSPECTING.name());
        record.setStartedAt(Instant.now());
        repairRecordMapper.insert(record);
        return snapshot;
    }

    @Override
    @OperationLog(action = "REPAIR_DECLINE", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    @Transactional(rollbackFor = Exception.class)
    public OrderSnapshot decline(long orderId, DeclineOrderDTO dto, Actor actor) {
        RoleGuard.requireWorker(actor);
        MaintenanceTaskView order = lockAssignedOrder(orderId, actor);
        if (!"ASSIGNED".equals(order.getStatus())) {
            throw new BusinessException(409, "当前工单状态不能拒单");
        }
        requireVersion(order, dto.expectedVersion());
        return requireWorkOrderService().transition(
                new TransitionCommand(orderId, dto.expectedVersion(), OrderAction.DECLINE, null, dto.reason()), actor);
    }

    @Override
    @OperationLog(action = "REPAIR_PROGRESS", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    @Transactional(rollbackFor = Exception.class)
    public RepairRecordView saveProgress(long orderId, RepairProgressDTO dto, Actor actor) {
        RoleGuard.requireWorker(actor);
        MaintenanceTaskView order = lockAssignedOrder(orderId, actor);
        long workerId = currentWorkerId(actor);
        if (!"PROCESSING".equals(order.getStatus())) {
            throw new BusinessException(409, "仅维修处理中的工单可以登记过程");
        }
        requireVersion(order, dto.expectedVersion());

        RepairRecord record = repairRecordMapper.selectByOrderAndRoundForUpdate(orderId, order.getRepairRound());
        if (record == null) {
            throw new BusinessException(409, "请先接单后再登记维修过程");
        }
        requireRecordOwnership(record, workerId);
        if (record.getFinishedAt() != null) {
            throw new BusinessException(409, "维修结果已提交，不能继续登记");
        }
        if (dto.progress() == null && dto.diagnosis() == null && dto.measures() == null) {
            throw new BusinessException(400, "至少填写一项维修过程信息");
        }
        String progress = null;
        if (dto.progress() != null && !dto.progress().isBlank()) {
            try {
                progress = RepairProgress.valueOf(dto.progress()).name();
            } catch (IllegalArgumentException ex) {
                throw new BusinessException(400, "不支持的维修子状态");
            }
        }

        RepairRecord patch = new RepairRecord();
        patch.setId(record.getId());
        patch.setProgress(progress);
        patch.setDiagnosis(dto.diagnosis());
        patch.setMeasures(dto.measures());
        int updated = repairRecordMapper.updateProgress(patch);
        if (updated != 1) {
            throw new BusinessException(409, "维修记录已变化，请刷新后重试");
        }
        attachFiles(orderId, order.getRepairRound(), dto.fileIds(), "REPAIR_BEFORE", actor);

        return new RepairRecordView(record.getId(), record.getRepairRound(), record.getWorkerId(),
                progress != null ? progress : record.getProgress(),
                dto.diagnosis() != null ? dto.diagnosis() : record.getDiagnosis(),
                dto.measures() != null ? dto.measures() : record.getMeasures(),
                record.getStartedAt(), null);
    }

    @Override
    @OperationLog(action = "REPAIR_COMPLETE", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    @Transactional(rollbackFor = Exception.class)
    public OrderSnapshot complete(long orderId, CompleteRepairDTO dto, Actor actor) {
        RoleGuard.requireWorker(actor);
        MaintenanceTaskView order = lockAssignedOrder(orderId, actor);
        long workerId = currentWorkerId(actor);
        if (!"PROCESSING".equals(order.getStatus())) {
            throw new BusinessException(409, "仅维修处理中的工单可以提交完成");
        }
        requireVersion(order, dto.expectedVersion());

        RepairRecord record = repairRecordMapper.selectByOrderAndRoundForUpdate(orderId, order.getRepairRound());
        if (record == null) {
            throw new BusinessException(409, "维修记录不存在，请先接单");
        }
        requireRecordOwnership(record, workerId);
        if (record.getFinishedAt() != null) {
            throw new BusinessException(409, "维修结果已提交，请勿重复提交");
        }
        // 完工提交时一并落库维修过程内容，维修员无需先单独保存过程
        if (!isBlank(dto.diagnosis()) || !isBlank(dto.measures())) {
            RepairRecord patch = new RepairRecord();
            patch.setId(record.getId());
            patch.setDiagnosis(dto.diagnosis());
            patch.setMeasures(dto.measures());
            repairRecordMapper.updateProgress(patch);
            record = repairRecordMapper.selectByOrderAndRoundForUpdate(orderId, order.getRepairRound());
        }
        if (isBlank(record.getDiagnosis()) || isBlank(record.getMeasures())) {
            throw new BusinessException(409, "提交完成前必须填写维修原因和维修措施");
        }
        long unsettled = detailMapper.countUnsettledByOrderAndRound(orderId, order.getRepairRound());
        if (unsettled > 0) {
            throw new BusinessException(409, "存在未结算的物料领用，不能提交完成");
        }

        attachFiles(orderId, order.getRepairRound(), dto.fileIds(), "REPAIR_AFTER", actor);

        int finished = repairRecordMapper.markFinished(record.getId(), Instant.now());
        if (finished != 1) {
            throw new BusinessException(409, "维修记录已变化，请刷新后重试");
        }
        return requireWorkOrderService().transition(
                new TransitionCommand(orderId, dto.expectedVersion(), OrderAction.COMPLETE_REPAIR, null, null), actor);
    }

    private MaintenanceTaskView lockAssignedOrder(long orderId, Actor actor) {
        MaintenanceTaskView order = taskMapper.selectByOrderIdForUpdate(orderId);
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        long currentWorkerId = currentWorkerId(actor);
        if (!Long.valueOf(currentWorkerId).equals(order.getWorkerId())) {
            throw new BusinessException(404, "工单不存在或未分配给当前维修人员");
        }
        return order;
    }

    private long currentWorkerId(Actor actor) {
        Long workerId = taskMapper.selectWorkerIdByUserId(actor.userId());
        if (workerId == null) {
            throw new BusinessException(403, "当前账号未绑定维修人员档案");
        }
        return workerId;
    }

    /**
     * 维修记录归属校验：工单已分配给当前维修人员（lockAssignedOrder 保证），
     * 但记录仍可能归属旧人员（例如转派未按契约递增 repair_round）。此时拒绝操作，
     * 避免新维修人员在旧人员记录上施工导致归属错乱。
     */
    private void requireRecordOwnership(RepairRecord record, long workerId) {
        if (!Long.valueOf(workerId).equals(record.getWorkerId())) {
            throw new BusinessException(409, "当前轮次维修记录归属其他维修人员，请确认转派是否开启新轮次");
        }
    }

    private void requireVersion(MaintenanceTaskView order, Long expectedVersion) {
        if (expectedVersion == null || order.getVersion() == null
                || order.getVersion().longValue() != expectedVersion) {
            throw new BusinessException(409, "工单已被更新，请刷新后重试");
        }
    }

    private WorkOrderService requireWorkOrderService() {
        WorkOrderService service = workOrderServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BusinessException(503, "M2 工单状态服务尚未接入，暂时无法接单或提交维修完成");
        }
        return service;
    }

    private void attachFiles(long orderId, int round, List<Long> fileIds, String type, Actor actor) {
        if (fileIds == null || fileIds.isEmpty()) {
            return;
        }
        WorkOrderAttachmentService service = attachmentServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BusinessException(503, "M2 工单附件服务尚未接入，暂时无法绑定维修照片");
        }
        for (Long fileId : fileIds) {
            if (fileId != null) {
                service.attach(orderId, fileId, round, type, actor);
            }
        }
    }

    private OrderSnapshot toSnapshot(MaintenanceTaskView order) {
        return new OrderSnapshot(order.getOrderId(), order.getReporterId(), order.getWorkerId(),
                order.getCategoryId() == null ? 0 : order.getCategoryId(),
                order.getLocationId() == null ? 0 : order.getLocationId(),
                order.getPriority(), order.getStatus(),
                order.getVersion() == null ? 0 : order.getVersion(),
                order.getRepairRound() == null ? 0 : order.getRepairRound(),
                order.getDeadline());
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
