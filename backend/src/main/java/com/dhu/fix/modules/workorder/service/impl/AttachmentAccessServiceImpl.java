package com.dhu.fix.modules.workorder.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.workorder.contracts.AttachmentAccessService;
import com.dhu.fix.modules.workorder.entity.OrderAttachment;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.mapper.OrderAttachmentMapper;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import com.dhu.fix.modules.workorder.spi.AdminCampusScopePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 工单附件访问授权。授权依据业务关联而非 M1 文件绑定状态，避免越权读取私有文件。
 */
@Service
public class AttachmentAccessServiceImpl implements AttachmentAccessService {

    private static final Logger log = LoggerFactory.getLogger(AttachmentAccessServiceImpl.class);

    private final OrderAttachmentMapper orderAttachmentMapper;
    private final RepairOrderMapper repairOrderMapper;
    private final AdminCampusScopePort adminCampusScopePort;
    private final ObjectProvider<WorkerDirectoryPort> workerDirectoryPortProvider;

    public AttachmentAccessServiceImpl(OrderAttachmentMapper orderAttachmentMapper,
                                       RepairOrderMapper repairOrderMapper,
                                       AdminCampusScopePort adminCampusScopePort,
                                       ObjectProvider<WorkerDirectoryPort> workerDirectoryPortProvider) {
        this.orderAttachmentMapper = orderAttachmentMapper;
        this.repairOrderMapper = repairOrderMapper;
        this.adminCampusScopePort = adminCampusScopePort;
        this.workerDirectoryPortProvider = workerDirectoryPortProvider;
    }

    @Override
    public boolean canAccess(long fileId, Actor actor) {
        if (fileId <= 0 || actor == null || actor.system()
                || actor.userId() == null || actor.userId() <= 0) {
            return false;
        }
        try {
            List<OrderAttachment> links = orderAttachmentMapper.selectByFileId(fileId);
            for (OrderAttachment link : links) {
                RepairOrder order = repairOrderMapper.selectById(link.getOrderId());
                if (order != null && canAccessOrder(order, actor)) {
                    return true;
                }
            }
            return false;
        } catch (RuntimeException e) {
            log.warn("附件授权校验失败，按拒绝处理 fileId={}", fileId, e);
            return false;
        }
    }

    private boolean canAccessOrder(RepairOrder order, Actor actor) {
        if (actor.userId().equals(order.getReporterId())) {
            return true;
        }
        if (canAdminAccess(order, actor)) {
            return true;
        }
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

    /** 后勤管理员仅可访问授权校区附件；校区缺失或授权异常按拒绝处理。 */
    private boolean canAdminAccess(RepairOrder order, Actor actor) {
        if (!RoleGuard.isAdmin(actor)) {
            return false;
        }
        if (RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            return true;
        }
        return adminCampusScopePort.hasCampusAccess(actor.userId(), order.getCampusId());
    }
}
