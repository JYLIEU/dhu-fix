package com.dhu.fix.modules.evaluation.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.TransitionCommand;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.evaluation.dto.InspectionSubmitRequest;
import com.dhu.fix.modules.evaluation.entity.OrderAttachmentRow;
import com.dhu.fix.modules.evaluation.entity.RepairAcceptance;
import com.dhu.fix.modules.evaluation.mapper.RepairAcceptanceMapper;
import com.dhu.fix.modules.evaluation.service.AcceptanceService;
import com.dhu.fix.modules.evaluation.spi.WorkOrderLifecycleGateway;
import com.dhu.fix.modules.evaluation.vo.AcceptanceRecordVO;
import com.dhu.fix.modules.evaluation.vo.QualityAttachmentVO;
import com.dhu.fix.modules.evaluation.vo.QualityRepairRecordVO;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.maintenance.contracts.MaintenanceQueryService;
import com.dhu.fix.modules.maintenance.contracts.RepairRecordView;
import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.contracts.NotificationService;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.workorder.contracts.WorkOrderService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;

@Service
public class AcceptanceServiceImpl implements AcceptanceService {

    private final ObjectProvider<WorkOrderLifecycleGateway> lifecycleGatewayProvider;
    private final ObjectProvider<WorkOrderService> workOrderServiceProvider;
    private final ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider;
    private final ObjectProvider<NotificationService> notificationServiceProvider;
    private final ObjectProvider<MaintenanceQueryService> maintenanceQueryServiceProvider;
    private final ObjectProvider<FileStorageService> fileStorageServiceProvider;
    private final RepairAcceptanceMapper acceptanceMapper;
    private final Clock clock;
    private final QualityOrderAccessGuard accessGuard;

    public AcceptanceServiceImpl(ObjectProvider<WorkOrderLifecycleGateway> lifecycleGatewayProvider,
                                 ObjectProvider<WorkOrderService> workOrderServiceProvider,
                                 ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider,
                                 ObjectProvider<NotificationService> notificationServiceProvider,
                                 RepairAcceptanceMapper acceptanceMapper,
                                 Clock clock) {
        this(lifecycleGatewayProvider, workOrderServiceProvider, directoryGatewayProvider,
                notificationServiceProvider, null, null, acceptanceMapper, clock, null);
    }

    public AcceptanceServiceImpl(ObjectProvider<WorkOrderLifecycleGateway> lifecycleGatewayProvider,
                                 ObjectProvider<WorkOrderService> workOrderServiceProvider,
                                 ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider,
                                 ObjectProvider<NotificationService> notificationServiceProvider,
                                 ObjectProvider<MaintenanceQueryService> maintenanceQueryServiceProvider,
                                 ObjectProvider<FileStorageService> fileStorageServiceProvider,
                                 RepairAcceptanceMapper acceptanceMapper,
                                 Clock clock) {
        this(lifecycleGatewayProvider, workOrderServiceProvider, directoryGatewayProvider,
                notificationServiceProvider, maintenanceQueryServiceProvider, fileStorageServiceProvider,
                acceptanceMapper, clock, null);
    }

    @Autowired
    public AcceptanceServiceImpl(ObjectProvider<WorkOrderLifecycleGateway> lifecycleGatewayProvider,
                                 ObjectProvider<WorkOrderService> workOrderServiceProvider,
                                 ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider,
                                 ObjectProvider<NotificationService> notificationServiceProvider,
                                 ObjectProvider<MaintenanceQueryService> maintenanceQueryServiceProvider,
                                 ObjectProvider<FileStorageService> fileStorageServiceProvider,
                                 RepairAcceptanceMapper acceptanceMapper,
                                 Clock clock,
                                 QualityOrderAccessGuard accessGuard) {
        this.lifecycleGatewayProvider = lifecycleGatewayProvider;
        this.workOrderServiceProvider = workOrderServiceProvider;
        this.directoryGatewayProvider = directoryGatewayProvider;
        this.notificationServiceProvider = notificationServiceProvider;
        this.maintenanceQueryServiceProvider = maintenanceQueryServiceProvider;
        this.fileStorageServiceProvider = fileStorageServiceProvider;
        this.acceptanceMapper = acceptanceMapper;
        this.clock = clock;
        this.accessGuard = accessGuard != null
                ? accessGuard
                : new QualityOrderAccessGuard(lifecycleGatewayProvider, directoryGatewayProvider, null);
    }

    @Override
    @OperationLog(action = "ORDER_INSPECTION", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    @Transactional(rollbackFor = Exception.class)
    public AcceptanceRecordVO submitInspection(long orderId, InspectionSubmitRequest req, Actor actor) {
        if (actor == null || actor.userId() == null) {
            throw new BusinessException(401, "未登录");
        }
        if (Boolean.FALSE.equals(req.passed()) && !StringUtils.hasText(req.reason())) {
            throw new BusinessException(400, "验收不通过时必须填写返修原因");
        }

        WorkOrderLifecycleGateway lifecycle = lifecycleGatewayProvider.getIfAvailable();
        WorkOrderService workOrderService = workOrderServiceProvider.getIfAvailable();
        if (lifecycle == null || workOrderService == null) {
            throw new BusinessException(503, "M2 工单服务尚未接入，暂时无法执行验收");
        }

        // 1. 严格锁序：先锁定 M2 工单行并校验归属、状态及版本
        OrderSnapshot snapshot = lifecycle.lockForBusiness(orderId, actor);
        if (!Objects.equals(snapshot.reporterId(), actor.userId())) {
            throw new BusinessException(403, "仅原报修人可对该工单执行验收");
        }
        if (!"TO_ACCEPT".equals(snapshot.status())) {
            throw new BusinessException(409, "当前工单状态不允许验收：" + snapshot.status());
        }
        if (!Objects.equals(snapshot.version(), req.expectedVersion())) {
            throw new BusinessException(409, "工单版本已变更，请刷新后重试");
        }

        // 2. 写入验收记录，唯一索引 (order_id, repair_round) 兜底防重
        Instant now = clock.instant();
        RepairAcceptance entity = new RepairAcceptance();
        entity.setOrderId(orderId);
        entity.setRepairRound(snapshot.repairRound());
        entity.setReporterId(actor.userId());
        entity.setPassed(Boolean.TRUE.equals(req.passed()));
        entity.setReason(req.reason() == null ? null : req.reason().trim());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            acceptanceMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(409, "当前维修轮次已存在验收记录，请勿重复提交");
        }

        // 3. 共享同一 MySQL 事务推进 M2 工单状态（ACCEPT_RESULT / REQUEST_REWORK）
        OrderAction action = Boolean.TRUE.equals(req.passed())
                ? OrderAction.ACCEPT_RESULT
                : OrderAction.REQUEST_REWORK;
        OrderSnapshot updated = workOrderService.transition(
                new TransitionCommand(orderId, snapshot.version(), action, null, entity.getReason()),
                actor
        );

        // 4. 提交后通知维修人员（统一 event_key 与补扫严格幂等去重）
        NotificationService notificationService = notificationServiceProvider.getIfAvailable();
        IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
        if (notificationService != null && directory != null && snapshot.workerId() != null) {
            OptionalLong workerUserId = directory.findUserIdByWorkerId(snapshot.workerId());
            if (workerUserId.isPresent()) {
                String msg = Boolean.TRUE.equals(req.passed())
                        ? "工单 #" + orderId + " 第 " + snapshot.repairRound() + " 轮维修已验收通过。"
                        : "工单 #" + orderId + " 第 " + snapshot.repairRound() + " 轮验收未通过，原因：" + entity.getReason();
                notificationService.publish(new NotificationCommand(
                        "order:" + orderId + ":v" + updated.version() + ":" + action.name(),
                        workerUserId.getAsLong(),
                        orderId,
                        "ORDER_PROGRESS",
                        msg
                ));
            }
        }

        return AcceptanceRecordVO.from(entity);
    }

    @Override
    public List<AcceptanceRecordVO> listAcceptances(long orderId, Actor actor) {
        accessGuard.requireAccess(orderId, actor);
        return acceptanceMapper.selectByOrderIdOrderByRoundAsc(orderId)
                .stream()
                .map(AcceptanceRecordVO::from)
                .toList();
    }

    @Override
    public List<QualityRepairRecordVO> listRepairRecords(long orderId, Actor actor) {
        accessGuard.requireAccess(orderId, actor);
        MaintenanceQueryService maintenanceQuery = maintenanceQueryServiceProvider == null
                ? null
                : maintenanceQueryServiceProvider.getIfAvailable();
        if (maintenanceQuery == null) {
            throw new BusinessException(503, "M3 维修记录查询服务尚未接入");
        }
        List<RepairRecordView> records = maintenanceQuery.listRecords(orderId, actor);
        List<Long> workerIds = records.stream().map(RepairRecordView::workerId).filter(id -> id > 0).distinct().toList();
        Map<Long, RepairAcceptanceMapper.WorkerName> workerNames = workerIds.isEmpty()
                ? Map.of()
                : acceptanceMapper.selectWorkerNames(workerIds);
        return records.stream().map(record -> {
            RepairAcceptanceMapper.WorkerName worker = workerNames.get(record.workerId());
            String displayName = worker == null ? null : worker.displayName();
            return QualityRepairRecordVO.from(record, StringUtils.hasText(displayName) ? displayName.strip() : null);
        }).toList();
    }

    @Override
    public List<QualityAttachmentVO> listOrderAttachments(long orderId, Actor actor) {
        accessGuard.requireAccess(orderId, actor);

        FileStorageService fileStorage = fileStorageServiceProvider == null
                ? null
                : fileStorageServiceProvider.getIfAvailable();

        List<OrderAttachmentRow> rows = acceptanceMapper.selectOrderAttachmentsByOrderId(orderId);
        return rows.stream().map(row -> toQualityAttachment(row, fileStorage, actor)).toList();
    }

    private QualityAttachmentVO toQualityAttachment(OrderAttachmentRow row,
                                                      FileStorageService fileStorage,
                                                      Actor actor) {
        int round = row.getRepairRound() == null ? 1 : row.getRepairRound();
        if (fileStorage == null) {
            return new QualityAttachmentVO(
                    row.getId(), row.getOrderId(), row.getFileId(), round, row.getType(), row.getCreatedAt(),
                    null, "UNAVAILABLE", "文件存储服务未启用"
            );
        }
        try {
            String url = fileStorage.accessUrl(row.getFileId(), actor);
            return new QualityAttachmentVO(
                    row.getId(), row.getOrderId(), row.getFileId(), round, row.getType(), row.getCreatedAt(),
                    url, "READY", null
            );
        } catch (BusinessException ex) {
            return new QualityAttachmentVO(
                    row.getId(), row.getOrderId(), row.getFileId(), round, row.getType(), row.getCreatedAt(),
                    null, "BLOCKED_" + ex.getCode(), ex.getMessage()
            );
        } catch (RuntimeException ex) {
            return new QualityAttachmentVO(
                    row.getId(), row.getOrderId(), row.getFileId(), round, row.getType(), row.getCreatedAt(),
                    null, "UNAVAILABLE", "附件访问暂时不可用"
            );
        }
    }
}
