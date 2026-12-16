package com.dhu.fix.modules.dispatch.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.maintenance.contracts.MaintenanceQueryService;
import com.dhu.fix.modules.workorder.spi.AdminCampusScopePort;
import com.dhu.fix.modules.sla.contracts.SlaDeadline;
import com.dhu.fix.modules.dispatch.contracts.DispatchResult;
import com.dhu.fix.modules.dispatch.contracts.DispatchService;
import com.dhu.fix.modules.dispatch.contracts.WorkerCandidate;
import com.dhu.fix.modules.dispatch.entity.DispatchCommand;
import com.dhu.fix.modules.dispatch.entity.DispatchConfig;
import com.dhu.fix.modules.dispatch.entity.DispatchRecord;
import com.dhu.fix.modules.dispatch.mapper.DispatchCommandMapper;
import com.dhu.fix.modules.dispatch.mapper.DispatchConfigMapper;
import com.dhu.fix.modules.dispatch.mapper.DispatchRecordMapper;
import com.dhu.fix.modules.dispatch.service.OrderLockService;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.dispatch.strategy.DispatchContext;
import com.dhu.fix.modules.dispatch.strategy.DispatchStrategy;
import com.dhu.fix.modules.dispatch.strategy.DispatchWeights;
import com.dhu.fix.modules.dispatch.strategy.LeastLoadDispatchStrategy;
import com.dhu.fix.modules.dispatch.strategy.RoundRobinDispatchStrategy;
import com.dhu.fix.modules.dispatch.strategy.ScoreBreakdown;
import com.dhu.fix.modules.dispatch.strategy.WeightedDispatchStrategy;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.enums.OrderStatus;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import com.dhu.fix.modules.workorder.service.OrderStateWriter;
import com.dhu.fix.modules.workorder.spi.SlaDeadlinePort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.dhu.fix.modules.dispatch.service.DispatchTransactionService;
import com.dhu.fix.modules.dispatch.vo.ClaimableOrderView;
import com.dhu.fix.modules.dispatch.vo.DispatchRecordView;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 调度服务：自动派单、人工派单、抢单、转派与超时重派共用同一分配命令骨架。
 *
 * <p>并发保障：数据库行锁（工单 → 维修人员档案）+ version 条件更新 + 容量计数三个手段叠加，
 * Redis 分布式锁不是唯一保障；Redis 不可用时本期拒绝并发派单而不是绕锁。</p>
 */
@Service
public class DispatchServiceImpl implements DispatchService {

    /** 跨轮连续超时重派上限；返修后清零。 */
    private static final int MAX_TIMEOUT_REASSIGNS = 2;
    /** M4 SlaRuleService 仅支持的接单阶段。 */
    private static final String PHASE_ACCEPT = "ACCEPT";

    private final RepairOrderMapper repairOrderMapper;
    private final OrderStateWriter orderStateWriter;
    private final WorkerDirectoryPort workerDirectoryPort;
    private final DispatchRecordMapper dispatchRecordMapper;
    private final DispatchCommandMapper dispatchCommandMapper;
    private final DispatchConfigMapper dispatchConfigMapper;
    private final WeightedDispatchStrategy weightedStrategy;
    private final RoundRobinDispatchStrategy roundRobinStrategy;
    private final LeastLoadDispatchStrategy leastLoadStrategy;
    private final SlaDeadlinePort slaDeadlinePort;
    private final OrderLockService orderLockService;
    private final DispatchTransactionService dispatchTransactionService;
    private final AdminCampusScopePort adminCampusScopePort;
    private final ObjectProvider<MaintenanceQueryService> maintenanceQueryServiceProvider;
    private final Clock clock;

    public DispatchServiceImpl(RepairOrderMapper repairOrderMapper,
                               OrderStateWriter orderStateWriter,
                               WorkerDirectoryPort workerDirectoryPort,
                               DispatchRecordMapper dispatchRecordMapper,
                               DispatchCommandMapper dispatchCommandMapper,
                               DispatchConfigMapper dispatchConfigMapper,
                               WeightedDispatchStrategy weightedStrategy,
                               RoundRobinDispatchStrategy roundRobinStrategy,
                               LeastLoadDispatchStrategy leastLoadStrategy,
                               SlaDeadlinePort slaDeadlinePort,
                               OrderLockService orderLockService,
                               DispatchTransactionService dispatchTransactionService,
                               AdminCampusScopePort adminCampusScopePort,
                               ObjectProvider<MaintenanceQueryService> maintenanceQueryServiceProvider,
                               Clock clock) {
        this.repairOrderMapper = repairOrderMapper;
        this.orderStateWriter = orderStateWriter;
        this.workerDirectoryPort = workerDirectoryPort;
        this.dispatchRecordMapper = dispatchRecordMapper;
        this.dispatchCommandMapper = dispatchCommandMapper;
        this.dispatchConfigMapper = dispatchConfigMapper;
        this.weightedStrategy = weightedStrategy;
        this.roundRobinStrategy = roundRobinStrategy;
        this.leastLoadStrategy = leastLoadStrategy;
        this.slaDeadlinePort = slaDeadlinePort;
        this.orderLockService = orderLockService;
        this.dispatchTransactionService = dispatchTransactionService;
        this.adminCampusScopePort = adminCampusScopePort;
        this.maintenanceQueryServiceProvider = maintenanceQueryServiceProvider;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkerCandidate> listCandidates(long categoryId, long locationId, Actor actor) {
        RoleGuard.requireAdmin(actor);
        return workerDirectoryPort.findEligible(categoryId, locationId);
    }

    @Override
    @OperationLog(action = "ORDER_AUTO_DISPATCH", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    public DispatchResult autoAssign(long orderId, long expectedVersion, Actor actor) {
        return orderLockService.executeWithLock(orderId,
                () -> dispatchTransactionService.execute(() -> doAutoAssign(orderId, expectedVersion, actor)));
    }

    private DispatchResult doAutoAssign(long orderId, long expectedVersion, Actor actor) {
        requireDispatchAuthority(actor);
        RepairOrder order = lockOrder(orderId);
        requireAdminCampus(order, actor);
        requireVersion(order, expectedVersion);
        if (!OrderStatus.TO_ASSIGN.name().equals(order.getStatus())) {
            return DispatchResult.conflict(order.getWorkerId(), order.getVersion());
        }

        DispatchConfig config = dispatchConfigMapper.selectCurrent();
        DispatchStrategy strategy = resolveStrategy(config);
        List<WorkerCandidate> candidates = new ArrayList<>(
                workerDirectoryPort.findEligible(order.getCategoryId(), order.getLocationId()));
        DispatchContext context = new DispatchContext(order.getId(), order.getPriority(),
                order.getCategoryId(), order.getLocationId());

        if (candidates.isEmpty()) {
            record(order, "AUTO", strategy.name(), config, 0, null, "NO_CANDIDATE", actor, List.of());
            return DispatchResult.noCandidate(order.getVersion());
        }

        // 与超时重派（doReassign）统一：遍历全部候选直至抢占成功或列表耗尽，
        // 避免仍有可用候选人却被重选上限截断为 NO_CANDIDATE。
        while (!candidates.isEmpty()) {
            Optional<WorkerCandidate> selected = strategy.select(context, candidates);
            if (selected.isEmpty()) {
                break;
            }
            WorkerCandidate candidate = selected.get();
            if (workerDirectoryPort.lockAndReserve(candidate.workerId(),
                    order.getCategoryId(), order.getLocationId())) {
                RepairOrder assigned = assign(order, candidate.workerId(), OrderAction.ASSIGN, actor, null);
                record(order, "AUTO", strategy.name(), config, candidates.size(), candidate.workerId(),
                        "ASSIGNED", actor, candidates);
                return DispatchResult.assigned(candidate.workerId(), assigned.getVersion());
            }
            candidates.remove(candidate);
        }

        record(order, "AUTO", strategy.name(), config, 0, null, "NO_CANDIDATE", actor, List.of());
        return DispatchResult.noCandidate(order.getVersion());
    }

    @Override
    @OperationLog(action = "ORDER_CLAIM", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    public DispatchResult claim(long orderId, long expectedVersion, Actor actor) {
        return orderLockService.executeWithLock(orderId,
                () -> dispatchTransactionService.execute(() -> doClaim(orderId, expectedVersion, actor)));
    }

    private DispatchResult doClaim(long orderId, long expectedVersion, Actor actor) {
        RoleGuard.requireWorker(actor);
        long workerId = workerDirectoryPort.findWorkerIdByUserId(actor.userId())
                .orElseThrow(() -> new BusinessException(403, "当前账号未绑定维修人员档案"));
        RepairOrder order = lockOrder(orderId);
        requireVersion(order, expectedVersion);
        if (!OrderStatus.TO_ASSIGN.name().equals(order.getStatus())) {
            return DispatchResult.conflict(order.getWorkerId(), order.getVersion());
        }
        if (!workerDirectoryPort.lockAndReserve(workerId, order.getCategoryId(), order.getLocationId())) {
            return DispatchResult.conflict(null, order.getVersion());
        }
        RepairOrder assigned = assign(order, workerId, OrderAction.CLAIM, actor, null);
        record(order, "CLAIM", "CLAIM", null, 1, workerId, "ASSIGNED", actor, List.of());
        return DispatchResult.assigned(workerId, assigned.getVersion());
    }

    @Override
    @OperationLog(action = "ORDER_MANUAL_DISPATCH", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    public DispatchResult manualAssign(long orderId, long expectedVersion, long targetWorkerId, Actor actor) {
        return orderLockService.executeWithLock(orderId,
                () -> dispatchTransactionService.execute(() -> doManualAssign(orderId, expectedVersion, targetWorkerId, actor)));
    }

    private DispatchResult doManualAssign(long orderId, long expectedVersion, long targetWorkerId, Actor actor) {
        RoleGuard.requireAdmin(actor);
        RepairOrder order = lockOrder(orderId);
        requireAdminCampus(order, actor);
        requireVersion(order, expectedVersion);
        if (!OrderStatus.TO_ASSIGN.name().equals(order.getStatus())) {
            return DispatchResult.conflict(order.getWorkerId(), order.getVersion());
        }
        if (!workerDirectoryPort.lockAndReserve(targetWorkerId, order.getCategoryId(), order.getLocationId())) {
            throw new BusinessException(409, "目标维修人员不满足技能、区域或容量条件");
        }
        RepairOrder assigned = assign(order, targetWorkerId, OrderAction.ASSIGN, actor, "人工派单");
        record(order, "MANUAL", "MANUAL", null, 1, targetWorkerId, "ASSIGNED", actor, List.of());
        return DispatchResult.assigned(targetWorkerId, assigned.getVersion());
    }

    @Override
    @OperationLog(action = "ORDER_TRANSFER", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    public DispatchResult transfer(long orderId, long expectedVersion, long targetWorkerId, Actor actor) {
        return orderLockService.executeWithLock(orderId,
                () -> dispatchTransactionService.execute(() -> doTransfer(orderId, expectedVersion, targetWorkerId, actor)));
    }

    private DispatchResult doTransfer(long orderId, long expectedVersion, long targetWorkerId, Actor actor) {
        RoleGuard.requireAdmin(actor);
        RepairOrder order = lockOrder(orderId);
        requireAdminCampus(order, actor);
        requireVersion(order, expectedVersion);
        if (!OrderStatus.PROCESSING.name().equals(order.getStatus())) {
            throw new BusinessException(409, "仅维修中的工单可转派");
        }
        // 转派前必须完成当前轮次领料结算，校验失败不得释放容量或变更状态
        MaintenanceQueryService maintenance = maintenanceQueryServiceProvider.getIfAvailable();
        if (maintenance == null) {
            throw new BusinessException(503, "物料结算服务未接入，暂停转派");
        }
        int round = order.getRepairRound() == null ? 1 : order.getRepairRound();
        if (!maintenance.isSettled(orderId, round)) {
            throw new BusinessException(409, "存在未结算领料，暂不能转派");
        }
        Long oldWorkerId = order.getWorkerId();
        if (oldWorkerId != null) {
            workerDirectoryPort.release(oldWorkerId);
        }
        // 转派即换人施工，与超时重派、返修重派统一：开启新维修轮次。新维修人员在新轮次
        // 建立归属自己的维修记录，原维修人员的施工/物料/验收记录按旧轮次原样保留为历史，
        // 避免“新维修员在旧人员记录上施工”的归属错乱（M3 侧按轮次校验记录归属）。
        int nextRound = (order.getRepairRound() == null ? 1 : order.getRepairRound()) + 1;
        order.setRepairRound(nextRound);
        Instant now = Instant.now(clock);
        order = orderStateWriter.apply(order, OrderStatus.TO_ASSIGN, OrderAction.TRANSFER, actor,
                "管理员转派", null, now, null,
                order.getConsecutiveTimeoutReassigns() == null ? 0 : order.getConsecutiveTimeoutReassigns());

        if (!workerDirectoryPort.lockAndReserve(targetWorkerId, order.getCategoryId(), order.getLocationId())) {
            throw new BusinessException(409, "目标维修人员不满足技能、区域或容量条件");
        }
        RepairOrder assigned = assign(order, targetWorkerId, OrderAction.ASSIGN, actor, "转派至新维修人员");
        record(order, "TRANSFER", "TRANSFER", null, 1, targetWorkerId, "ASSIGNED", actor, List.of());
        return DispatchResult.assigned(targetWorkerId, assigned.getVersion());
    }

    @Override
    @OperationLog(action = "ORDER_REASSIGN_EXPIRED", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    public DispatchResult reassignExpired(long orderId, long expectedVersion, String commandId, Actor actor) {
        return orderLockService.executeWithLock(orderId,
                () -> dispatchTransactionService.execute(() -> doReassignExpired(orderId, expectedVersion, commandId, actor)));
    }

    private DispatchResult doReassignExpired(long orderId, long expectedVersion, String commandId, Actor actor) {
        requireDispatchAuthority(actor);
        DispatchResult replayed = replayCommand(commandId, orderId, expectedVersion);
        if (replayed != null) {
            return replayed;
        }

        RepairOrder order = lockOrder(orderId);
        requireAdminCampus(order, actor);
        Instant now = Instant.now(clock);
        DispatchResult result;
        if (!OrderStatus.ASSIGNED.name().equals(order.getStatus())
                || order.getVersion() == null || order.getVersion() != expectedVersion) {
            // 已被接单或版本已推进，旧扫描不得再次重派
            result = DispatchResult.alreadyAccepted(order.getWorkerId(), order.getVersion());
        } else if (order.getDeadline() == null || order.getDeadline().isAfter(now)) {
            // 锁内复验接单截止时间，未真正超时则不改派
            result = DispatchResult.alreadyAccepted(order.getWorkerId(), order.getVersion());
        } else {
            int consecutive = order.getConsecutiveTimeoutReassigns() == null ? 0 : order.getConsecutiveTimeoutReassigns();
            if (consecutive >= MAX_TIMEOUT_REASSIGNS) {
                result = DispatchResult.maxRetryExceeded(order.getWorkerId(), order.getVersion());
            } else {
                result = doReassign(order, actor, consecutive);
            }
        }
        persistCommand(commandId, orderId, expectedVersion, result);
        return result;
    }

    @Override
    @OperationLog(action = "ORDER_REDISPATCH_REWORK", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    public DispatchResult redispatchAfterRework(long orderId, long expectedVersion, String commandId, Actor actor) {
        return orderLockService.executeWithLock(orderId,
                () -> dispatchTransactionService.execute(
                        () -> doRedispatchAfterRework(orderId, expectedVersion, commandId, actor)));
    }

    /**
     * 返修重新派单：REWORK → TO_ASSIGN → ASSIGNED 在同一事务内完成。
     * 维修轮次已在 REQUEST_REWORK 时递增，这里不重复递增，也不覆盖历史维修/验收记录。
     */
    private DispatchResult doRedispatchAfterRework(long orderId, long expectedVersion, String commandId, Actor actor) {
        requireDispatchAuthority(actor);
        DispatchResult replayed = replayCommand(commandId, orderId, expectedVersion);
        if (replayed != null) {
            return replayed;
        }

        RepairOrder order = lockOrder(orderId);
        requireAdminCampus(order, actor);
        requireVersion(order, expectedVersion);
        if (!OrderStatus.REWORK.name().equals(order.getStatus())) {
            throw new BusinessException(409, "仅返修状态（REWORK）的工单可重新派单");
        }

        Long oldWorkerId = order.getWorkerId();
        if (oldWorkerId != null) {
            workerDirectoryPort.release(oldWorkerId);
        }
        Instant now = Instant.now(clock);
        int consecutive = order.getConsecutiveTimeoutReassigns() == null ? 0 : order.getConsecutiveTimeoutReassigns();
        RepairOrder requeued = orderStateWriter.apply(order, OrderStatus.TO_ASSIGN, OrderAction.REQUEUE_REWORK,
                actor, "返修重新派单", null, now, null, consecutive);

        DispatchResult result = assignCandidate(requeued, "REWORK", actor);
        persistCommand(commandId, orderId, expectedVersion, result);
        return result;
    }

    /**
     * 按当前策略抢占一个合格候选并分配；无候选时工单停留在 TO_ASSIGN，等待人工或下一轮调度。
     */
    private DispatchResult assignCandidate(RepairOrder order, String mode, Actor actor) {
        DispatchConfig config = dispatchConfigMapper.selectCurrent();
        DispatchStrategy strategy = resolveStrategy(config);
        List<WorkerCandidate> candidates = new ArrayList<>(
                workerDirectoryPort.findEligible(order.getCategoryId(), order.getLocationId()));
        DispatchContext context = new DispatchContext(order.getId(), order.getPriority(),
                order.getCategoryId(), order.getLocationId());
        // 与超时重派（doReassign）统一：遍历全部候选直至抢占成功或列表耗尽，
        // 避免仍有可用候选人却被重选上限截断为 NO_CANDIDATE。
        while (!candidates.isEmpty()) {
            Optional<WorkerCandidate> selected = strategy.select(context, candidates);
            if (selected.isEmpty()) {
                break;
            }
            WorkerCandidate candidate = selected.get();
            if (workerDirectoryPort.lockAndReserve(candidate.workerId(),
                    order.getCategoryId(), order.getLocationId())) {
                RepairOrder assigned = assign(order, candidate.workerId(), OrderAction.ASSIGN, actor, "返修重新派单");
                record(order, mode, strategy.name(), config, candidates.size(), candidate.workerId(),
                        "ASSIGNED", actor, candidates);
                return DispatchResult.assigned(candidate.workerId(), assigned.getVersion());
            }
            candidates.remove(candidate);
        }
        record(order, mode, strategy.name(), config, 0, null, "NO_CANDIDATE", actor, List.of());
        return DispatchResult.noCandidate(order.getVersion());
    }

    /**
     * 命令幂等重放：同一 commandId 且参数一致返回首次结果；参数不一致直接拒绝（409）。
     */
    private DispatchResult replayCommand(String commandId, long orderId, long expectedVersion) {
        if (commandId == null) {
            return null;
        }
        DispatchCommand existing = dispatchCommandMapper.selectByCommandId(commandId);
        if (existing == null) {
            return null;
        }
        Long storedOrderId = existing.getOrderId();
        Long storedVersion = existing.getExpectedVersion();
        if (storedOrderId == null || storedOrderId != orderId
                || storedVersion == null || storedVersion != expectedVersion) {
            throw new BusinessException(409, "同一调度命令标识不能用于不同工单或不同期望版本");
        }
        return new DispatchResult("ASSIGNED".equals(existing.getOutcome()),
                existing.getResultWorkerId(), existing.getResultVersion(), existing.getOutcome());
    }

    private DispatchResult doReassign(RepairOrder order, Actor actor, int consecutive) {
        Long oldWorkerId = order.getWorkerId();
        if (oldWorkerId != null) {
            workerDirectoryPort.release(oldWorkerId);
        }
        int nextRound = (order.getRepairRound() == null ? 1 : order.getRepairRound()) + 1;
        Instant now = Instant.now(clock);
        SlaDeadline nextDeadline = slaDeadlinePort.resolveDeadline(order.getPriority(), PHASE_ACCEPT, now);
        order.setRepairRound(nextRound);
        RepairOrder released = orderStateWriter.apply(order, OrderStatus.TO_ASSIGN,
                OrderAction.REQUEUE_TIMEOUT, actor, "接单超时自动重派", null, now, null, consecutive + 1);

        Map<Long, WorkerCandidate> candidates = new LinkedHashMap<>();
        for (WorkerCandidate candidate : workerDirectoryPort.findEligible(released.getCategoryId(), released.getLocationId())) {
            if (oldWorkerId == null || candidate.workerId() != oldWorkerId) {
                candidates.put(candidate.workerId(), candidate);
            }
        }
        for (WorkerCandidate candidate : candidates.values()) {
            if (workerDirectoryPort.lockAndReserve(candidate.workerId(),
                    released.getCategoryId(), released.getLocationId())) {
                RepairOrder assigned = orderStateWriter.apply(released, OrderStatus.ASSIGNED,
                        OrderAction.ASSIGN, actor, "超时重派", candidate.workerId(), now, nextDeadline,
                        consecutive + 1);
                record(order, "REASSIGN", "REASSIGN_EXPIRED", null, candidates.size(), candidate.workerId(),
                        "ASSIGNED", actor, List.of(candidate));
                return DispatchResult.assigned(candidate.workerId(), assigned.getVersion());
            }
        }
        record(order, "REASSIGN", "REASSIGN_EXPIRED", null, 0, null, "NO_CANDIDATE", actor, List.of());
        return DispatchResult.noCandidate(released.getVersion());
    }

    private RepairOrder assign(RepairOrder order, long workerId, OrderAction action, Actor actor, String reason) {
        Instant now = Instant.now(clock);
        SlaDeadline deadline = slaDeadlinePort.resolveDeadline(order.getPriority(), PHASE_ACCEPT, now);
        int consecutive = order.getConsecutiveTimeoutReassigns() == null ? 0 : order.getConsecutiveTimeoutReassigns();
        return orderStateWriter.apply(order, OrderStatus.ASSIGNED, action, actor, reason,
                workerId, now, deadline, consecutive);
    }

    private RepairOrder lockOrder(long orderId) {
        RepairOrder order = repairOrderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        return order;
    }

    private static void requireVersion(RepairOrder order, long expectedVersion) {
        if (order.getVersion() == null || order.getVersion() != expectedVersion) {
            throw new BusinessException(409, "工单版本已变更，请刷新后重试");
        }
    }

    /** 后勤管理员只能操作授权校区工单；校区缺失或授权异常按拒绝处理。 */
    private void requireAdminCampus(RepairOrder order, Actor actor) {
        if (actor == null || actor.system() || RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            return;
        }
        if (RoleGuard.isAdmin(actor)
                && !adminCampusScopePort.hasCampusAccess(actor.userId(), order.getCampusId())) {
            throw new BusinessException(403, "无权操作该校区工单");
        }
    }

    private static void requireDispatchAuthority(Actor actor) {
        if (actor != null && actor.system()) {
            return;
        }
        RoleGuard.requireAdmin(actor);
    }

    private DispatchStrategy resolveStrategy(DispatchConfig config) {
        String name = config == null || config.getStrategy() == null ? "WEIGHTED" : config.getStrategy();
        return switch (name) {
            case "ROUND_ROBIN" -> roundRobinStrategy;
            case "LEAST_LOAD" -> leastLoadStrategy;
            default -> weightedStrategy;
        };
    }

    private void record(RepairOrder order, String mode, String strategy, DispatchConfig config, int candidateCount,
                        Long workerId, String outcome, Actor actor, List<WorkerCandidate> candidates) {
        DispatchRecord record = new DispatchRecord();
        record.setOrderId(order.getId());
        int round = order.getRepairRound() == null ? 1 : order.getRepairRound();
        record.setRequestId(mode + "-" + order.getId() + "-" + round);
        record.setDispatchMode(mode);
        record.setStrategy(strategy);
        record.setWeightsVersion(config == null || config.getVersion() == null
                ? null : "v" + config.getVersion());
        record.setCandidateCount(candidateCount);
        record.setWorkerId(workerId);
        record.setScoreDetail(scoreDetail(order.getPriority(), candidates));
        record.setOutcome(outcome);
        record.setOperatorUserId(actor == null ? null : actor.userId());
        record.setCreatedAt(Instant.now(clock));
        dispatchRecordMapper.insert(record);
    }

    /**
     * 评分明细文本：workerId=总分(距离/负载/技能/质量, 是否估计距离)。用于实验对比与排障。
     */
    private String scoreDetail(String priority, List<WorkerCandidate> candidates) {
        if (candidates.isEmpty()) {
            return null;
        }
        DispatchWeights weights = DispatchWeights.forPriority(priority);
        StringBuilder sb = new StringBuilder();
        for (WorkerCandidate candidate : candidates) {
            ScoreBreakdown score = weightedStrategy.score(candidate, weights);
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(score.workerId())
                    .append('=').append(String.format("%.2f", score.total()))
                    .append('(').append(String.format("%.2f", score.distanceScore()))
                    .append('/').append(String.format("%.2f", score.loadScore()))
                    .append('/').append(String.format("%.2f", score.skillScore()))
                    .append('/').append(String.format("%.2f", score.qualityScore()))
                    .append(score.distanceEstimated() ? ",dist-est" : "")
                    .append(')');
        }
        return sb.toString();
    }

    @Override
    public List<ClaimableOrderView> listClaimable(Actor actor) {
        RoleGuard.requireWorker(actor);
        long workerId = workerDirectoryPort.findWorkerIdByUserId(actor.userId())
                .orElseThrow(() -> new BusinessException(403, "当前账号未绑定维修人员档案，无法进入抢单大厅"));
        // 容量已满或已下线的工人在大厅里看到的每一条工单都必然抢单失败，
        // 直接返回空列表，避免前端展示点了必 CONFLICT 的记录。
        if (!workerDirectoryPort.canAcceptMore(workerId)) {
            return List.of();
        }
        // 再按该维修员的技能与服务区域过滤：判据与抢单 lockAndReserve 的硬约束完全一致
        // （复用 findEligible），避免大厅展示点下去必然 CONFLICT 的工单。
        // 相同类别+位置组合的工单共享一次候选人查询结果，避免重复查询。
        Map<CategoryLocation, Set<Long>> eligibleWorkers = new LinkedHashMap<>();
        return repairOrderMapper.selectClaimable(50).stream()
                .filter(order -> eligibleWorkerIds(order.getCategoryId(), order.getLocationId(), eligibleWorkers)
                        .contains(workerId))
                .map(this::toClaimable)
                .toList();
    }

    private Set<Long> eligibleWorkerIds(long categoryId, long locationId,
                                        Map<CategoryLocation, Set<Long>> cache) {
        return cache.computeIfAbsent(new CategoryLocation(categoryId, locationId), key ->
                workerDirectoryPort.findEligible(key.categoryId(), key.locationId()).stream()
                        .map(WorkerCandidate::workerId)
                        .collect(Collectors.toUnmodifiableSet()));
    }

    /** 工单资格键：故障类别 + 位置，两者共同决定候选人集合。 */
    private record CategoryLocation(long categoryId, long locationId) {
    }

    @Override
    public List<DispatchRecordView> listRecords(long orderId, Actor actor) {
        RoleGuard.requireAdmin(actor);
        return dispatchRecordMapper.selectByOrderId(orderId).stream()
                .map(this::toRecordView)
                .toList();
    }

    private ClaimableOrderView toClaimable(RepairOrder order) {
        ClaimableOrderView view = new ClaimableOrderView();
        view.setId(order.getId());
        view.setOrderNo(order.getOrderNo());
        view.setTitle(order.getTitle());
        view.setPriority(order.getPriority());
        view.setStatus(order.getStatus());
        view.setVersion(order.getVersion());
        view.setCategoryId(order.getCategoryId());
        view.setLocationId(order.getLocationId());
        view.setDeadline(order.getDeadline());
        view.setCreatedAt(order.getCreatedAt());
        return view;
    }

    private DispatchRecordView toRecordView(DispatchRecord record) {
        DispatchRecordView view = new DispatchRecordView();
        view.setId(record.getId());
        view.setOrderId(record.getOrderId());
        view.setDispatchMode(record.getDispatchMode());
        view.setStrategy(record.getStrategy());
        view.setWeightsVersion(record.getWeightsVersion());
        view.setCandidateCount(record.getCandidateCount());
        view.setWorkerId(record.getWorkerId());
        view.setScoreDetail(record.getScoreDetail());
        view.setOutcome(record.getOutcome());
        view.setCreatedAt(record.getCreatedAt());
        return view;
    }

    private void persistCommand(String commandId, long orderId, long expectedVersion, DispatchResult result) {
        if (commandId == null) {
            return;
        }
        DispatchCommand command = new DispatchCommand();
        command.setCommandId(commandId);
        command.setOrderId(orderId);
        command.setExpectedVersion(expectedVersion);
        command.setOutcome(result.outcome());
        command.setResultWorkerId(result.workerId());
        command.setResultVersion(result.orderVersion());
        command.setCreatedAt(Instant.now(clock));
        dispatchCommandMapper.insert(command);
    }
}
