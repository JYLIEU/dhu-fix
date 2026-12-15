package com.dhu.fix.modules.inventory.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageQuery;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.inventory.dto.MaterialRequestCreateDTO;
import com.dhu.fix.modules.inventory.dto.MaterialRequestReviewDTO;
import com.dhu.fix.modules.inventory.dto.MaterialReturnDTO;
import com.dhu.fix.modules.inventory.entity.Material;
import com.dhu.fix.modules.inventory.entity.MaterialRequest;
import com.dhu.fix.modules.inventory.entity.MaterialRequestDetail;
import com.dhu.fix.modules.inventory.entity.StockRecord;
import com.dhu.fix.modules.inventory.enums.MaterialRequestStatus;
import com.dhu.fix.modules.inventory.enums.MovementType;
import com.dhu.fix.modules.inventory.mapper.MaterialMapper;
import com.dhu.fix.modules.inventory.mapper.MaterialRequestDetailMapper;
import com.dhu.fix.modules.inventory.mapper.MaterialRequestMapper;
import com.dhu.fix.modules.inventory.mapper.StockRecordMapper;
import com.dhu.fix.modules.inventory.service.MaterialRequestService;
import com.dhu.fix.modules.inventory.vo.MaterialRequestView;
import com.dhu.fix.modules.maintenance.entity.RepairRecord;
import com.dhu.fix.modules.maintenance.enums.RepairProgress;
import com.dhu.fix.modules.maintenance.mapper.MaintenanceTaskMapper;
import com.dhu.fix.modules.maintenance.mapper.RepairRecordMapper;
import com.dhu.fix.modules.maintenance.vo.MaintenanceTaskView;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class MaterialRequestServiceImpl implements MaterialRequestService {

    private final MaterialRequestMapper requestMapper;
    private final MaterialRequestDetailMapper detailMapper;
    private final MaterialMapper materialMapper;
    private final StockRecordMapper stockRecordMapper;
    private final RepairRecordMapper repairRecordMapper;
    private final MaintenanceTaskMapper taskMapper;

    public MaterialRequestServiceImpl(MaterialRequestMapper requestMapper,
                                      MaterialRequestDetailMapper detailMapper,
                                      MaterialMapper materialMapper,
                                      StockRecordMapper stockRecordMapper,
                                      RepairRecordMapper repairRecordMapper,
                                      MaintenanceTaskMapper taskMapper) {
        this.requestMapper = requestMapper;
        this.detailMapper = detailMapper;
        this.materialMapper = materialMapper;
        this.stockRecordMapper = stockRecordMapper;
        this.repairRecordMapper = repairRecordMapper;
        this.taskMapper = taskMapper;
    }

    @Override
    @OperationLog(action = "MATERIAL_REQUEST_CREATE", targetType = "MATERIAL_REQUEST")
    @Transactional(rollbackFor = Exception.class)
    public MaterialRequestView create(MaterialRequestCreateDTO dto, Actor actor) {
        RoleGuard.requireWorker(actor);

        RepairRecord record = repairRecordMapper.selectById(dto.repairRecordId());
        if (record == null) {
            throw new BusinessException(404, "维修记录不存在");
        }
        if (record.getFinishedAt() != null) {
            throw new BusinessException(409, "维修记录已完成，不能再申请物料");
        }
        MaintenanceTaskView order = taskMapper.selectByOrderId(record.getOrderId());
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        if (!"PROCESSING".equals(order.getStatus())) {
            throw new BusinessException(409, "当前工单不在维修处理中，不能申请物料");
        }
        Long currentWorkerId = taskMapper.selectWorkerIdByUserId(actor.userId());
        if (currentWorkerId == null || !currentWorkerId.equals(record.getWorkerId())) {
            throw new BusinessException(403, "只能为本人负责的维修记录申请物料");
        }

        Map<Long, BigDecimal> merged = new LinkedHashMap<>();
        for (MaterialRequestCreateDTO.Detail detail : dto.details()) {
            if (detail.quantity() == null || detail.quantity().signum() <= 0) {
                throw new BusinessException(400, "领用数量必须大于 0");
            }
            merged.merge(detail.materialId(), detail.quantity(), BigDecimal::add);
        }
        if (merged.isEmpty()) {
            throw new BusinessException(400, "领用明细不能为空");
        }

        List<Material> materials = materialMapper.selectBatchIds(merged.keySet());
        Map<Long, Material> materialById = new LinkedHashMap<>();
        for (Material material : materials) {
            materialById.put(material.getId(), material);
        }
        for (Long materialId : merged.keySet()) {
            Material material = materialById.get(materialId);
            if (material == null) {
                throw new BusinessException(404, "物料不存在：" + materialId);
            }
            if (material.getStatus() == null || material.getStatus() != 1) {
                throw new BusinessException(409, "物料已停用：" + material.getName());
            }
        }

        MaterialRequest request = new MaterialRequest();
        request.setRepairRecordId(record.getId());
        request.setRequesterId(actor.userId());
        request.setStatus(MaterialRequestStatus.PENDING.name());
        requestMapper.insert(request);

        List<MaterialRequestDetail> details = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal> entry : merged.entrySet()) {
            MaterialRequestDetail detail = new MaterialRequestDetail();
            detail.setRequestId(request.getId());
            detail.setMaterialId(entry.getKey());
            detail.setQuantity(entry.getValue());
            details.add(detail);
        }
        detailMapper.batchInsert(details);
        // 申请物料即进入"等待材料"，维修子状态由业务动作自动登记，无需维修员手工选择。
        updateRecordProgress(record, RepairProgress.WAITING_MATERIAL);
        return requestMapper.selectViewById(request.getId());
    }

    @Override
    public PageResult<MaterialRequestView> list(String status, Long repairRecordId, Long orderId,
                                                Integer page, Integer size, Actor actor) {
        RoleGuard.requireInventoryReader(actor);
        Long requesterId = RoleGuard.isAdmin(actor) ? null : actor.userId();
        PageQuery pq = PageQuery.of(page, size);
        long total = requestMapper.countView(requesterId, status, repairRecordId, orderId);
        List<MaterialRequestView> records = total == 0
                ? List.of()
                : requestMapper.selectPageView(requesterId, status, repairRecordId, orderId,
                        pq.offset(), pq.size());
        return PageResult.of(records, total, pq.page(), pq.size());
    }

    @Override
    @OperationLog(action = "MATERIAL_REQUEST_REVIEW", targetType = "MATERIAL_REQUEST", targetIdSpel = "#id")
    @Transactional(rollbackFor = Exception.class)
    public MaterialRequestView review(long id, MaterialRequestReviewDTO dto, Actor actor) {
        RoleGuard.requireAdmin(actor);
        MaterialRequest request = requestMapper.selectByIdForUpdate(id);
        if (request == null) {
            throw new BusinessException(404, "领用单不存在");
        }
        String targetStatus = Boolean.TRUE.equals(dto.approved())
                ? MaterialRequestStatus.APPROVED.name()
                : MaterialRequestStatus.REJECTED.name();
        if (!MaterialRequestStatus.PENDING.name().equals(request.getStatus())) {
            if (targetStatus.equals(request.getStatus())) {
                return requestMapper.selectViewById(id);
            }
            throw new BusinessException(409, "领用单已处理，不能重复审批");
        }

        Instant approvedAt = Boolean.TRUE.equals(dto.approved()) ? Instant.now() : null;
        int updated = requestMapper.updateReview(id, targetStatus, actor.userId(), approvedAt);
        if (updated != 1) {
            throw new BusinessException(409, "领用单状态已变化，请刷新后重试");
        }
        // 审批结果落定（批准或驳回）后不再等待材料，维修子状态自动回到"处理中"。
        updateRecordProgress(request.getRepairRecordId(), RepairProgress.PROCESSING);
        return requestMapper.selectViewById(id);
    }

    @Override
    @OperationLog(action = "MATERIAL_REQUEST_OUTBOUND", targetType = "MATERIAL_REQUEST", targetIdSpel = "#id")
    @Transactional(rollbackFor = Exception.class)
    public MaterialRequestView confirmOutbound(long id, Actor actor) {
        RoleGuard.requireAdmin(actor);
        MaterialRequest request = requestMapper.selectByIdForUpdate(id);
        if (request == null) {
            throw new BusinessException(404, "领用单不存在");
        }
        if (MaterialRequestStatus.ISSUED.name().equals(request.getStatus())) {
            // 幂等：已出库的同一命令直接返回当前结果，不重复扣减
            return requestMapper.selectViewById(id);
        }
        if (!MaterialRequestStatus.APPROVED.name().equals(request.getStatus())) {
            throw new BusinessException(409, "仅审批通过的领用单可以出库");
        }

        List<MaterialRequestDetail> details = detailMapper.selectByRequestForUpdate(id);
        if (details.isEmpty()) {
            throw new BusinessException(409, "领用单没有明细");
        }
        // 明细已按 material_id 升序锁定，符合统一锁顺序
        for (MaterialRequestDetail detail : details) {
            Material material = materialMapper.selectByIdForUpdate(detail.getMaterialId());
            if (material == null) {
                throw new BusinessException(409, "物料不存在：" + detail.getMaterialId());
            }
            int deducted = materialMapper.deductStock(detail.getMaterialId(), detail.getQuantity());
            if (deducted != 1) {
                throw new BusinessException(409, "物料库存不足：" + material.getName());
            }
            BigDecimal balanceAfter = materialMapper.selectStockQuantity(detail.getMaterialId());
            BigDecimal issuePrice = material.getUnitPrice() == null ? BigDecimal.ZERO : material.getUnitPrice();

            int detailUpdated = detailMapper.updateIssued(detail.getId(), issuePrice, detail.getQuantity());
            if (detailUpdated != 1) {
                throw new BusinessException(409, "领用明细状态已变化，请刷新后重试");
            }

            StockRecord record = new StockRecord();
            record.setMaterialId(detail.getMaterialId());
            record.setRequestDetailId(detail.getId());
            record.setMovementType(MovementType.OUTBOUND.name());
            record.setQuantityDelta(detail.getQuantity().negate());
            record.setUnitPrice(issuePrice);
            record.setOperationKey("REQ-" + id + "-OUT");
            record.setOperatorId(actor.userId());
            record.setBalanceAfter(balanceAfter);
            record.setCreatedAt(Instant.now());
            try {
                stockRecordMapper.insertRecord(record);
            } catch (DuplicateKeyException ex) {
                throw new BusinessException(409, "出库流水重复，已拒绝本次操作");
            }
        }

        int issued = requestMapper.markIssued(id, Instant.now());
        if (issued != 1) {
            throw new BusinessException(409, "领用单状态已变化，请刷新后重试");
        }
        return requestMapper.selectViewById(id);
    }

    @Override
    @OperationLog(action = "MATERIAL_REQUEST_RETURN", targetType = "MATERIAL_REQUEST", targetIdSpel = "#id")
    @Transactional(rollbackFor = Exception.class)
    public MaterialRequestView returnMaterial(long id, MaterialReturnDTO dto, Actor actor) {
        if (!RoleGuard.isAdmin(actor) && !RoleGuard.hasAny(actor, RoleCodes.WORKER)) {
            throw new BusinessException(403, "无退库权限");
        }
        MaterialRequest request = requestMapper.selectByIdForUpdate(id);
        if (request == null) {
            throw new BusinessException(404, "领用单不存在");
        }
        if (!RoleGuard.isAdmin(actor) && !Objects.equals(actor.userId(), request.getRequesterId())) {
            throw new BusinessException(403, "只能退库本人申请的物料");
        }
        if (!MaterialRequestStatus.ISSUED.name().equals(request.getStatus())) {
            throw new BusinessException(409, "仅已出库的领用单可以退库");
        }

        List<MaterialRequestDetail> details = detailMapper.selectByRequestForUpdate(id);
        MaterialRequestDetail target = null;
        for (MaterialRequestDetail detail : details) {
            if (detail.getMaterialId().equals(dto.materialId())) {
                target = detail;
                break;
            }
        }
        if (target == null) {
            throw new BusinessException(404, "该领用单不包含此物料");
        }
        if (target.getIssueUnitPrice() == null) {
            throw new BusinessException(409, "领用明细缺少出库单价，无法退库");
        }

        StockRecord existing = stockRecordMapper.selectByOperationKey(dto.operationKey());
        if (existing != null) {
            boolean sameCommand = target.getId().equals(existing.getRequestDetailId())
                    && MovementType.RETURN.name().equals(existing.getMovementType())
                    && existing.getQuantityDelta().compareTo(dto.quantity()) == 0;
            if (sameCommand) {
                return requestMapper.selectViewById(id);
            }
            throw new BusinessException(409, "operationKey 已被其他库存命令使用");
        }

        BigDecimal oldReturned = target.getReturnedQty() == null ? BigDecimal.ZERO : target.getReturnedQty();
        BigDecimal newReturned = oldReturned.add(dto.quantity());
        if (newReturned.compareTo(target.getQuantity()) > 0) {
            throw new BusinessException(409, "退库数量超过可退数量");
        }
        BigDecimal newConsumed = target.getQuantity().subtract(newReturned);

        int updated = detailMapper.updateReturned(target.getId(), newReturned, newConsumed, oldReturned);
        if (updated != 1) {
            throw new BusinessException(409, "领用明细已变化，请刷新后重试");
        }

        int added = materialMapper.addStock(dto.materialId(), dto.quantity());
        if (added != 1) {
            throw new BusinessException(404, "物料不存在，退库失败");
        }
        BigDecimal balanceAfter = materialMapper.selectStockQuantity(dto.materialId());

        StockRecord record = new StockRecord();
        record.setMaterialId(dto.materialId());
        record.setRequestDetailId(target.getId());
        record.setMovementType(MovementType.RETURN.name());
        record.setQuantityDelta(dto.quantity());
        record.setUnitPrice(target.getIssueUnitPrice());
        record.setOperationKey(dto.operationKey());
        record.setOperatorId(actor.userId());
        record.setBalanceAfter(balanceAfter);
        record.setCreatedAt(Instant.now());
        try {
            stockRecordMapper.insertRecord(record);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(409, "退库流水重复，已拒绝本次操作");
        }
        return requestMapper.selectViewById(id);
    }

    /**
     * 维修子状态随业务动作自动登记，不再由维修员手工选择：
     * 接单写入检查中（M3 接单时落库）、申请物料转等待材料、审批落定转处理中。
     * 已完工的记录不再改写子状态。
     */
    private void updateRecordProgress(RepairRecord record, RepairProgress progress) {
        if (record == null || record.getFinishedAt() != null) {
            return;
        }
        RepairRecord patch = new RepairRecord();
        patch.setId(record.getId());
        patch.setProgress(progress.name());
        repairRecordMapper.updateProgress(patch);
    }

    private void updateRecordProgress(Long repairRecordId, RepairProgress progress) {
        if (repairRecordId == null) {
            return;
        }
        updateRecordProgress(repairRecordMapper.selectById(repairRecordId), progress);
    }
}
