package com.dhu.fix.modules.workorder.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.workorder.contracts.WorkOrderAttachmentService;
import com.dhu.fix.modules.workorder.entity.OrderAttachment;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.mapper.OrderAttachmentMapper;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import com.dhu.fix.modules.workorder.spi.AdminCampusScopePort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * 工单附件关联。文件元数据与对象存储由 M1 负责，本服务只维护业务归属并拒绝重复绑定。
 */
@Service
public class WorkOrderAttachmentServiceImpl implements WorkOrderAttachmentService {

    /** 允许的附件语义，避免写入任意字符串污染统计。 */
    private static final java.util.Set<String> ALLOWED_TYPES =
            java.util.Set.of("REPORT", "REPAIR_BEFORE", "REPAIR_AFTER", "RESULT");

    private final RepairOrderMapper repairOrderMapper;
    private final OrderAttachmentMapper orderAttachmentMapper;
    private final AdminCampusScopePort adminCampusScopePort;
    private final ObjectProvider<WorkerDirectoryPort> workerDirectoryPortProvider;
    private final ObjectProvider<FileStorageService> fileStorageServiceProvider;
    private final Clock clock;

    public WorkOrderAttachmentServiceImpl(RepairOrderMapper repairOrderMapper,
                                          OrderAttachmentMapper orderAttachmentMapper,
                                          AdminCampusScopePort adminCampusScopePort,
                                          ObjectProvider<WorkerDirectoryPort> workerDirectoryPortProvider,
                                          ObjectProvider<FileStorageService> fileStorageServiceProvider,
                                          Clock clock) {
        this.repairOrderMapper = repairOrderMapper;
        this.orderAttachmentMapper = orderAttachmentMapper;
        this.adminCampusScopePort = adminCampusScopePort;
        this.workerDirectoryPortProvider = workerDirectoryPortProvider;
        this.fileStorageServiceProvider = fileStorageServiceProvider;
        this.clock = clock;
    }

    @Override
    @OperationLog(action = "ORDER_ATTACHMENT_BIND", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    @Transactional(rollbackFor = Exception.class)
    public void attach(long orderId, long fileId, int round, String type, Actor actor) {
        if (actor == null || actor.userId() == null) {
            throw new BusinessException(401, "未认证");
        }
        String normalizedType = type == null ? "REPORT" : type.trim().toUpperCase();
        if (!ALLOWED_TYPES.contains(normalizedType)) {
            throw new BusinessException(400, "不支持的附件类型");
        }
        if (round < 1) {
            throw new BusinessException(400, "维修轮次必须大于等于 1");
        }
        RepairOrder order = repairOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        boolean isReporter = actor.userId().equals(order.getReporterId());
        if (!isReporter && !canAdminOperate(order, actor) && !isAssignedWorker(order, actor)) {
            throw new BusinessException(403, "无权为该工单绑定附件");
        }
        if (orderAttachmentMapper.countByOrderFileType(orderId, fileId, normalizedType) > 0) {
            throw new BusinessException(409, "该文件已绑定到当前工单");
        }
        // 文件绑定与附件关联同事务提交/回滚，避免附件已写入而文件仍为 UNBOUND
        FileStorageService fileStorageService = fileStorageServiceProvider.getIfAvailable();
        if (fileStorageService == null) {
            throw new BusinessException(503, "文件服务未启用，无法绑定维修附件");
        }
        fileStorageService.bind(fileId, orderId, actor);
        OrderAttachment attachment = new OrderAttachment();
        attachment.setOrderId(orderId);
        attachment.setFileId(fileId);
        attachment.setRepairRound(round);
        attachment.setType(normalizedType);
        attachment.setCreatedAt(Instant.now(clock));
        orderAttachmentMapper.insert(attachment);
    }

    /** 管理员须具备该工单校区授权；SYS_ADMIN 保留全校权限。 */
    private boolean canAdminOperate(RepairOrder order, Actor actor) {
        if (!RoleGuard.isAdmin(actor)) {
            return false;
        }
        if (RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            return true;
        }
        return adminCampusScopePort.hasCampusAccess(actor.userId(), order.getCampusId());
    }

    /** 维修人员必须是当前实际派工人员，仅持有 WORKER 角色不允许操作。 */
    private boolean isAssignedWorker(RepairOrder order, Actor actor) {
        if (!RoleGuard.hasAny(actor, RoleCodes.WORKER) || order.getWorkerId() == null) {
            return false;
        }
        WorkerDirectoryPort directory = workerDirectoryPortProvider.getIfAvailable();
        if (directory == null) {
            return false;
        }
        return directory.findWorkerIdByUserId(actor.userId())
                .filter(workerId -> workerId.equals(order.getWorkerId()))
                .isPresent();
    }
}
