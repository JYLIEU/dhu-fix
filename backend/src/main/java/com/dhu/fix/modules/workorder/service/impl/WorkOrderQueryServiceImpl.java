package com.dhu.fix.modules.workorder.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageQuery;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.workorder.contracts.WorkOrderQueryService;
import com.dhu.fix.modules.workorder.dto.OrderQuery;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.mapper.OrderAttachmentMapper;
import com.dhu.fix.modules.workorder.mapper.OrderFlowMapper;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import com.dhu.fix.modules.workorder.service.OrderStateWriter;
import com.dhu.fix.modules.workorder.spi.AdminCampusScopePort;
import com.dhu.fix.modules.workorder.vo.OrderAttachmentView;
import com.dhu.fix.modules.workorder.vo.OrderDuplicateView;
import com.dhu.fix.modules.workorder.vo.OrderFlowView;
import com.dhu.fix.modules.workorder.vo.OrderView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 工单只读查询。数据范围在服务层按角色收敛，客户端传入的 reporterId / workerId 一律忽略。
 */
@Service
public class WorkOrderQueryServiceImpl implements WorkOrderQueryService {

    private final RepairOrderMapper repairOrderMapper;
    private final OrderFlowMapper orderFlowMapper;
    private final OrderAttachmentMapper orderAttachmentMapper;
    private final WorkerDirectoryPort workerDirectoryPort;
    private final AdminCampusScopePort adminCampusScopePort;

    public WorkOrderQueryServiceImpl(RepairOrderMapper repairOrderMapper,
                                     OrderFlowMapper orderFlowMapper,
                                     OrderAttachmentMapper orderAttachmentMapper,
                                     WorkerDirectoryPort workerDirectoryPort,
                                     AdminCampusScopePort adminCampusScopePort) {
        this.repairOrderMapper = repairOrderMapper;
        this.orderFlowMapper = orderFlowMapper;
        this.orderAttachmentMapper = orderAttachmentMapper;
        this.workerDirectoryPort = workerDirectoryPort;
        this.adminCampusScopePort = adminCampusScopePort;
    }

    @Override
    @Transactional(readOnly = true)
    public OrderSnapshot requireVisible(long orderId, Actor actor) {
        RepairOrder order = repairOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        if (!canSee(order, actor)) {
            throw new BusinessException(404, "工单不存在或无权访问");
        }
        return OrderStateWriter.toSnapshot(order);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<OrderView> listOrders(OrderQuery query, Integer page, Integer size, Actor actor) {
        PageQuery pq = PageQuery.of(page, size);
        List<Long> adminCampusIds = logisticsAdminCampusIds(actor);
        if (adminCampusIds != null && adminCampusIds.isEmpty()) {
            return PageResult.of(List.of(), 0, pq.page(), pq.size());
        }
        OrderQuery scoped = scopeOf(query, actor);
        long total = repairOrderMapper.countByQuery(scoped);
        List<OrderView> records = total == 0
                ? List.of()
                : repairOrderMapper.selectByQuery(scoped, pq.offset(), pq.size());
        return PageResult.of(records, total, pq.page(), pq.size());
    }

    @Override
    @Transactional(readOnly = true)
    public OrderView getDetail(long orderId, Actor actor) {
        OrderView view = repairOrderMapper.selectViewById(orderId);
        if (view == null) {
            throw new BusinessException(404, "工单不存在");
        }
        RepairOrder order = repairOrderMapper.selectById(orderId);
        if (order == null || !canSee(order, actor)) {
            throw new BusinessException(404, "工单不存在或无权访问");
        }
        return view;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<OrderFlowView> listFlows(long orderId, Integer page, Integer size, Actor actor) {
        RepairOrder order = repairOrderMapper.selectById(orderId);
        if (order == null || !canSee(order, actor)) {
            throw new BusinessException(404, "工单不存在或无权访问");
        }
        PageQuery pq = PageQuery.of(page, size);
        long total = orderFlowMapper.countByOrderId(orderId);
        List<OrderFlowView> records = total == 0
                ? List.of()
                : orderFlowMapper.selectByOrderId(orderId, pq.offset(), pq.size());
        return PageResult.of(records, total, pq.page(), pq.size());
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderAttachmentView> listAttachments(long orderId, Actor actor) {
        RepairOrder order = repairOrderMapper.selectById(orderId);
        if (order == null || !canSee(order, actor)) {
            throw new BusinessException(404, "工单不存在或无权访问");
        }
        return orderAttachmentMapper.selectByOrderId(orderId).stream()
                .map(attachment -> new OrderAttachmentView(attachment.getId(), attachment.getOrderId(),
                        attachment.getFileId(), attachment.getRepairRound(), attachment.getType(),
                        attachment.getCreatedAt()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderDuplicateView> findDuplicates(String title, long categoryId, long locationId, Actor actor) {
        requireActor(actor);
        String normalizedTitle = normalizeTitle(title);
        if (normalizedTitle.isEmpty()) {
            return List.of();
        }
        List<RepairOrder> candidates = repairOrderMapper.selectRecentOpenByCategoryLocation(categoryId, locationId, 50);
        return candidates.stream()
                .map(candidate -> toDuplicate(candidate, similarity(normalizedTitle, normalizeTitle(candidate.getTitle()))))
                .filter(candidate -> candidate.similarity() >= 0.45)
                .sorted(Comparator.comparingDouble(OrderDuplicateView::similarity).reversed()
                        .thenComparing(OrderDuplicateView::id, Comparator.reverseOrder()))
                .limit(5)
                .toList();
    }

    private static OrderDuplicateView toDuplicate(RepairOrder order, double similarity) {
        return new OrderDuplicateView(order.getId(), order.getOrderNo(), order.getTitle(), order.getStatus(),
                order.getPriority(), order.getCategoryId(), order.getLocationId(), order.getCreatedAt(),
                Math.round(similarity * 100.0) / 100.0);
    }

    private static String normalizeTitle(String title) {
        return title == null ? "" : title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "");
    }

    /** Dice 二元字符相似度，适合中文短标题的模糊重复提醒。 */
    private static double similarity(String left, String right) {
        if (left.isEmpty() || right.isEmpty()) {
            return 0.0;
        }
        if (left.equals(right)) {
            return 1.0;
        }
        if (left.length() < 2 || right.length() < 2) {
            return 0.0;
        }
        Set<String> leftPairs = bigrams(left);
        Set<String> rightPairs = bigrams(right);
        Set<String> intersection = new HashSet<>(leftPairs);
        intersection.retainAll(rightPairs);
        return 2.0 * intersection.size() / (leftPairs.size() + rightPairs.size());
    }

    private static Set<String> bigrams(String value) {
        Set<String> pairs = new HashSet<>();
        for (int i = 0; i < value.length() - 1; i++) {
            pairs.add(value.substring(i, i + 2));
        }
        return pairs;
    }

    /**
     * 按角色收敛查询范围。
     * SYS_ADMIN 为全量；LOGISTICS_ADMIN 按 M1 授权校区过滤；未授权时由调用方返回空页。
     */
    private OrderQuery scopeOf(OrderQuery query, Actor actor) {
        requireActor(actor);
        OrderQuery scoped = new OrderQuery();
        if (query != null) {
            scoped.setStatus(normalize(query.getStatus()));
            scoped.setCategoryId(query.getCategoryId());
            scoped.setPriority(normalize(query.getPriority()));
            scoped.setKeyword(normalize(query.getKeyword()));
        }
        List<Long> adminCampusIds = logisticsAdminCampusIds(actor);
        if (adminCampusIds != null) {
            scoped.setCampusIds(adminCampusIds);
            return scoped;
        }
        if (actor.system() || RoleGuard.isAdmin(actor)) {
            return scoped;
        }
        if (RoleGuard.hasAny(actor, RoleCodes.WORKER)) {
            Long workerId = workerDirectoryPort.findWorkerIdByUserId(actor.userId()).orElse(null);
            if (workerId == null) {
                throw new BusinessException(403, "当前账号未绑定维修人员档案");
            }
            scoped.setWorkerId(workerId);
            return scoped;
        }
        scoped.setReporterId(actor.userId());
        return scoped;
    }

    /** LOGISTICS_ADMIN 返回授权校区；其他角色返回 null 表示不做校区过滤。 */
    private List<Long> logisticsAdminCampusIds(Actor actor) {
        if (actor == null || actor.system() || RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            return null;
        }
        if (!RoleGuard.isAdmin(actor)) {
            return null;
        }
        return List.copyOf(adminCampusScopePort.listAuthorizedCampusIds(actor.userId()));
    }

    private boolean canSee(RepairOrder order, Actor actor) {
        requireActor(actor);
        if (actor.system() || RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            return true;
        }
        if (RoleGuard.isAdmin(actor)) {
            // 后勤管理员仅可访问授权校区；校区缺失按无权限处理（失败关闭）
            return adminCampusScopePort.hasCampusAccess(actor.userId(), order.getCampusId());
        }
        if (actor.userId().equals(order.getReporterId())) {
            return true;
        }
        if (order.getWorkerId() != null) {
            return workerDirectoryPort.findWorkerIdByUserId(actor.userId())
                    .map(id -> id.equals(order.getWorkerId()))
                    .orElse(false);
        }
        return false;
    }

    private static void requireActor(Actor actor) {
        if (actor == null || actor.userId() == null) {
            throw new BusinessException(401, "未认证");
        }
    }

    private static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
