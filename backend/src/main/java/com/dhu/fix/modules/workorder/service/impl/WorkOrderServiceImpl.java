package com.dhu.fix.modules.workorder.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.contract.TransitionCommand;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.sla.contracts.SlaDeadline;
import com.dhu.fix.modules.workorder.contracts.WorkOrderService;
import com.dhu.fix.modules.workorder.dto.CreateOrderDTO;
import com.dhu.fix.modules.workorder.dto.UpdateOrderDTO;
import com.dhu.fix.modules.workorder.entity.OrderAttachment;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.enums.OrderStatus;
import com.dhu.fix.modules.workorder.enums.Priority;
import com.dhu.fix.modules.workorder.mapper.OrderAttachmentMapper;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import com.dhu.fix.modules.workorder.service.OrderStateWriter;
import com.dhu.fix.modules.workorder.service.WorkOrderCommandService;
import com.dhu.fix.modules.workorder.spi.AdminCampusScopePort;
import com.dhu.fix.modules.workorder.spi.CampusResolverPort;
import com.dhu.fix.modules.workorder.spi.SlaDeadlinePort;
import com.dhu.fix.modules.workorder.state.WorkOrderStateMachine;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 工单状态机执行入口。所有跨模块状态写入都必须经过本服务。
 */
@Service
public class WorkOrderServiceImpl implements WorkOrderService, WorkOrderCommandService {

    private static final DateTimeFormatter ORDER_DATE = DateTimeFormatter.ofPattern("yyyyMMdd")
            .withZone(ZoneOffset.UTC);

    /** M4 SlaRuleService 仅支持的 SLA 阶段。 */
    private static final String PHASE_ACCEPT = "ACCEPT";
    private static final String PHASE_REPAIR = "REPAIR";

    /** 必须经 DispatchService 进入的分配类动作，公开状态接口拒绝执行。 */
    private static final Set<OrderAction> DISPATCH_ONLY_ACTIONS = Set.of(
            OrderAction.ASSIGN, OrderAction.CLAIM, OrderAction.TRANSFER,
            OrderAction.REQUEUE_REWORK, OrderAction.REQUEUE_TIMEOUT);

    private final RepairOrderMapper repairOrderMapper;
    private final OrderAttachmentMapper orderAttachmentMapper;
    private final OrderStateWriter orderStateWriter;
    private final WorkerDirectoryPort workerDirectoryPort;
    private final SlaDeadlinePort slaDeadlinePort;
    private final CampusResolverPort campusResolverPort;
    private final AdminCampusScopePort adminCampusScopePort;
    private final ObjectProvider<FileStorageService> fileStorageServiceProvider;
    private final Clock clock;

    public WorkOrderServiceImpl(RepairOrderMapper repairOrderMapper,
                                OrderAttachmentMapper orderAttachmentMapper,
                                OrderStateWriter orderStateWriter,
                                WorkerDirectoryPort workerDirectoryPort,
                                SlaDeadlinePort slaDeadlinePort,
                                CampusResolverPort campusResolverPort,
                                AdminCampusScopePort adminCampusScopePort,
                                ObjectProvider<FileStorageService> fileStorageServiceProvider,
                                Clock clock) {
        this.repairOrderMapper = repairOrderMapper;
        this.orderAttachmentMapper = orderAttachmentMapper;
        this.orderStateWriter = orderStateWriter;
        this.workerDirectoryPort = workerDirectoryPort;
        this.slaDeadlinePort = slaDeadlinePort;
        this.campusResolverPort = campusResolverPort;
        this.adminCampusScopePort = adminCampusScopePort;
        this.fileStorageServiceProvider = fileStorageServiceProvider;
        this.clock = clock;
    }

    /**
     * 在线报修。幂等键 (reporter_id, request_key) 命中时直接返回已存在工单，不重复创建。
     */
    @Override
    @OperationLog(action = "ORDER_CREATE", targetType = "REPAIR_ORDER")
    @Transactional(rollbackFor = Exception.class)
    public OrderSnapshot create(CreateOrderDTO dto, Actor actor) {
        requireReporter(actor);
        String requestKey = normalizeRequestKey(dto.getRequestKey());
        if (requestKey != null) {
            RepairOrder existing = repairOrderMapper.selectByReporterAndRequestKey(actor.userId(), requestKey);
            if (existing != null) {
                return OrderStateWriter.toSnapshot(existing);
            }
        }

        Instant now = Instant.now(clock);
        Priority priority = Priority.of(dto.getPriority());
        RepairOrder order = new RepairOrder();
        order.setOrderNo(generateOrderNo(now));
        order.setReporterId(actor.userId());
        order.setWorkerId(null);
        order.setCategoryId(dto.getCategoryId());
        order.setLocationId(dto.getLocationId());
        order.setCampusId(campusResolverPort.resolveCampusId(dto.getLocationId()).orElse(null));
        order.setTitle(dto.getTitle().trim());
        order.setDescription(dto.getDescription());
        order.setPriority(priority.name());
        order.setStatus(OrderStatus.PENDING_REVIEW.name());
        order.setVersion(0L);
        order.setRepairRound(1);
        order.setPhaseStartedAt(now);
        order.setDeadline(null);
        order.setConsecutiveTimeoutReassigns(0);
        order.setRequestKey(requestKey);
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        repairOrderMapper.insert(order);

        bindReportAttachments(order.getId(), dto.getFileIds(), actor, 1, now);
        return OrderStateWriter.toSnapshot(order);
    }

    /**
     * 报修人补充编辑被退回（NEED_INFO）工单的内容。只更新内容字段，不改状态、不写流转记录；
     * 位置变更后按新位置重算校区。保存与重新提交分开，编辑后仍需另行 resubmit。
     */
    @Override
    @OperationLog(action = "ORDER_EDIT", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    @Transactional(rollbackFor = Exception.class)
    public OrderSnapshot updateOrder(long orderId, UpdateOrderDTO dto, Actor actor) {
        if (actor == null || actor.userId() == null) {
            throw new BusinessException(401, "未认证");
        }
        RepairOrder order = repairOrderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        if (!actor.userId().equals(order.getReporterId())) {
            throw new BusinessException(403, "仅报修人本人可编辑工单");
        }
        if (OrderStatus.of(order.getStatus()) != OrderStatus.NEED_INFO) {
            throw new BusinessException(409, "仅被退回补充资料的工单可编辑，请刷新后重试");
        }
        requireVersion(order, dto.getExpectedVersion());

        Instant now = Instant.now(clock);
        Priority priority = Priority.of(dto.getPriority());
        Long campusId = campusResolverPort.resolveCampusId(dto.getLocationId()).orElse(null);
        String title = dto.getTitle().trim();
        int affected = repairOrderMapper.updateContent(
                orderId,
                dto.getExpectedVersion(),
                dto.getCategoryId(),
                dto.getLocationId(),
                campusId,
                title,
                dto.getDescription(),
                priority.name(),
                now);
        if (affected != 1) {
            throw new BusinessException(409, "工单已被其他操作修改，请刷新后重试");
        }

        bindReportAttachments(orderId, dto.getFileIds(), actor,
                order.getRepairRound() == null ? 1 : order.getRepairRound(), now);

        order.setCategoryId(dto.getCategoryId());
        order.setLocationId(dto.getLocationId());
        order.setCampusId(campusId);
        order.setTitle(title);
        order.setDescription(dto.getDescription());
        order.setPriority(priority.name());
        order.setVersion(dto.getExpectedVersion() + 1);
        order.setUpdatedAt(now);
        return OrderStateWriter.toSnapshot(order);
    }

    /**
     * 绑定报修附件：文件绑定与附件关联同事务提交/回滚，避免附件已写入而文件仍为 UNBOUND。
     * 已存在的 (order, file, REPORT) 关联跳过，保证重复提交幂等。
     */
    private void bindReportAttachments(long orderId, List<Long> fileIds, Actor actor,
                                       int repairRound, Instant now) {
        if (fileIds == null || fileIds.isEmpty()) {
            return;
        }
        FileStorageService fileStorageService = fileStorageServiceProvider.getIfAvailable();
        if (fileStorageService == null) {
            throw new BusinessException(503, "文件服务未启用，无法关联报修附件");
        }
        for (Long fileId : fileIds) {
            if (fileId == null || orderAttachmentMapper.countByOrderFileType(orderId, fileId, "REPORT") > 0) {
                continue;
            }
            fileStorageService.bind(fileId, orderId, actor);
            OrderAttachment attachment = new OrderAttachment();
            attachment.setOrderId(orderId);
            attachment.setFileId(fileId);
            attachment.setRepairRound(repairRound);
            attachment.setType("REPORT");
            attachment.setCreatedAt(now);
            orderAttachmentMapper.insert(attachment);
        }
    }

    @Override
    @OperationLog(action = "ORDER_TRANSITION", targetType = "REPAIR_ORDER", targetIdSpel = "#cmd.orderId()")
    @Transactional(rollbackFor = Exception.class)
    public OrderSnapshot transition(TransitionCommand cmd, Actor actor) {
        if (cmd.action() == null) {
            throw new BusinessException(400, "状态动作不能为空");
        }
        if (DISPATCH_ONLY_ACTIONS.contains(cmd.action())) {
            throw new BusinessException(409, "分配类动作必须通过调度服务执行，不得绕过调度事务");
        }

        RepairOrder order = repairOrderMapper.selectByIdForUpdate(cmd.orderId());
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        requireAdminCampusAccess(order, actor);
        OrderStatus current = OrderStatus.of(order.getStatus());
        OrderStatus target = WorkOrderStateMachine.target(current, cmd.action());
        authorizeTransition(cmd.action(), order, actor);
        requireVersion(order, cmd.expectedVersion());

        Instant now = Instant.now(clock);
        String reason = trimToNull(cmd.reason());
        int round = order.getRepairRound() == null ? 1 : order.getRepairRound();
        int consecutive = order.getConsecutiveTimeoutReassigns() == null ? 0 : order.getConsecutiveTimeoutReassigns();
        Long workerId = order.getWorkerId();
        Instant phaseStartedAt = now;
        SlaDeadline sla = null;

        switch (cmd.action()) {
            case ACCEPT -> {
                consecutive = 0;
                sla = slaDeadlinePort.resolveDeadline(order.getPriority(), PHASE_REPAIR, now);
            }
            case DECLINE -> {
                workerId = null;
                // 主动拒单不消耗 SLA 超时重派额度；拒单次数以 order_flow 的 DECLINE 记录统计
                phaseStartedAt = now;
            }
            case REQUEST_REWORK -> {
                round = round + 1;
                consecutive = 0;
            }
            case REQUEUE_REWORK -> {
                workerId = null;
                sla = slaDeadlinePort.resolveDeadline(order.getPriority(), PHASE_ACCEPT, now);
            }
            case REVIEW_APPROVE -> sla = slaDeadlinePort.resolveDeadline(order.getPriority(), PHASE_ACCEPT, now);
            default -> {
                // 其余动作（含 COMPLETE_REPAIR）不设置时限，阶段快照如实留空
            }
        }

        // 容量释放与状态写入同一事务：离开占用产能的状态（拒单、验收通过关闭工单）必须归还占用，
        // 行锁 + version 条件更新保证同一工单只释放一次。
        if (current.holdsWorkerCapacity() && !target.holdsWorkerCapacity() && order.getWorkerId() != null) {
            workerDirectoryPort.release(order.getWorkerId());
        }

        order.setRepairRound(round);
        RepairOrder updated = orderStateWriter.apply(order, target, cmd.action(), actor, reason,
                workerId, phaseStartedAt, sla, consecutive);
        return OrderStateWriter.toSnapshot(updated);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public OrderSnapshot lockForBusiness(long orderId, Actor actor) {
        RepairOrder order = repairOrderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        requireVisibleOrder(order, actor);
        return OrderStateWriter.toSnapshot(order);
    }

    private void authorizeTransition(OrderAction action, RepairOrder order, Actor actor) {
        switch (action) {
            case REVIEW_APPROVE, REVIEW_REJECT, REQUEST_INFO, REQUEUE_REWORK -> RoleGuard.requireAdmin(actor);
            case RESUBMIT, CANCEL, ACCEPT_RESULT, REQUEST_REWORK -> {
                if (actor == null || actor.userId() == null || !actor.userId().equals(order.getReporterId())) {
                    throw new BusinessException(403, "仅报修人本人可执行该操作");
                }
            }
            case ACCEPT, DECLINE, COMPLETE_REPAIR -> {
                RoleGuard.requireWorker(actor);
                long workerId = workerDirectoryPort.findWorkerIdByUserId(actor.userId())
                        .orElseThrow(() -> new BusinessException(403, "当前账号未绑定维修人员档案"));
                if (!Long.valueOf(workerId).equals(order.getWorkerId())) {
                    throw new BusinessException(403, "该工单未分配给当前维修人员");
                }
            }
            default -> throw new BusinessException(409, "不支持的工单动作");
        }
    }

    private void requireVisibleOrder(RepairOrder order, Actor actor) {
        if (actor == null || actor.userId() == null) {
            throw new BusinessException(401, "未认证");
        }
        if (actor.system() || RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            return;
        }
        if (RoleGuard.isAdmin(actor)) {
            requireAdminCampusAccess(order, actor);
            return;
        }
        if (actor.userId().equals(order.getReporterId())) {
            return;
        }
        if (order.getWorkerId() != null
                && workerDirectoryPort.findWorkerIdByUserId(actor.userId())
                        .map(id -> id.equals(order.getWorkerId()))
                        .orElse(false)) {
            return;
        }
        throw new BusinessException(404, "工单不存在或无权访问");
    }

    /** 后勤管理员只能操作授权校区工单；校区缺失或授权异常按拒绝处理。 */
    private void requireAdminCampusAccess(RepairOrder order, Actor actor) {
        if (actor == null || actor.system() || RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            return;
        }
        if (RoleGuard.isAdmin(actor)
                && !adminCampusScopePort.hasCampusAccess(actor.userId(), order.getCampusId())) {
            throw new BusinessException(403, "无权操作该校区工单");
        }
    }

    private static void requireVersion(RepairOrder order, long expectedVersion) {
        if (order.getVersion() == null || order.getVersion() != expectedVersion) {
            throw new BusinessException(409, "工单版本已变更，请刷新后重试");
        }
    }

    private static void requireReporter(Actor actor) {
        if (actor == null || actor.userId() == null) {
            throw new BusinessException(401, "未认证");
        }
        if (!RoleGuard.hasAny(actor, RoleCodes.REPORTER, RoleCodes.WORKER,
                RoleCodes.LOGISTICS_ADMIN, RoleCodes.SYS_ADMIN)) {
            throw new BusinessException(403, "当前账号无报修权限");
        }
    }

    private static String normalizeRequestKey(String requestKey) {
        String trimmed = trimToNull(requestKey);
        return trimmed;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** WX + UTC 日期 + 12 位十六进制全局唯一后缀，不依赖每日非原子计数。 */
    private static String generateOrderNo(Instant now) {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        return "WX" + ORDER_DATE.format(now) + suffix;
    }
}
