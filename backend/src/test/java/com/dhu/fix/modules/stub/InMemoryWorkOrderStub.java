package com.dhu.fix.modules.stub;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.contract.TransitionCommand;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.evaluation.spi.WorkOrderLifecycleGateway;
import com.dhu.fix.modules.notification.spi.OrderFlowQueryGateway;
import com.dhu.fix.modules.notification.spi.OrderFlowView;
import com.dhu.fix.modules.sla.spi.DispatchResult;
import com.dhu.fix.modules.sla.spi.SlaDispatchGateway;
import com.dhu.fix.modules.sla.spi.SlaOrderCandidate;
import com.dhu.fix.modules.sla.spi.SlaOrderQueryGateway;
import com.dhu.fix.modules.workorder.contracts.WorkOrderService;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * 内存工单、流转与调度测试替身（仅用于 src/test，支持乐观锁并发竞态、故障注入与 MVCC 迟提交模拟）。
 */
public class InMemoryWorkOrderStub implements WorkOrderService, WorkOrderLifecycleGateway,
        OrderFlowQueryGateway, SlaOrderQueryGateway, SlaDispatchGateway {

    public static final class StubOrder {
        public final long id;
        public long campusId = 1L;
        public Long reporterId;
        public Long workerId;
        public long categoryId = 1L;
        public long locationId = 1L;
        public String priority = "NORMAL";
        public String status;
        public long version;
        public int repairRound;
        public Instant phaseStartedAt;
        public Instant deadline;
        public int consecutiveTimeoutReassigns;

        public StubOrder(long id, long reporterId, Long workerId, String status, long version, int repairRound) {
            this.id = id;
            this.reporterId = reporterId;
            this.workerId = workerId;
            this.status = status;
            this.version = version;
            this.repairRound = repairRound;
        }

        public synchronized OrderSnapshot toSnapshot() {
            return new OrderSnapshot(id, reporterId, workerId, categoryId, locationId, priority, status, version, repairRound, deadline);
        }

        public synchronized SlaOrderCandidate toSlaCandidate() {
            return new SlaOrderCandidate(id, campusId, reporterId, workerId, status, repairRound, version, phaseStartedAt, deadline);
        }
    }

    private final Map<Long, StubOrder> orders = new ConcurrentHashMap<>();
    private final List<OrderFlowView> flows = new CopyOnWriteArrayList<>();
    private final Map<Long, Queue<Supplier<DispatchResult>>> orderDispatchScripts = new ConcurrentHashMap<>();
    private final Map<String, DispatchResult> commandResults = new ConcurrentHashMap<>();
    private final AtomicBoolean failTransition = new AtomicBoolean(false);
    private final AtomicLong flowIdSeq = new AtomicLong(1000L);
    private final MutableTestClock clock;
    private final TestIdentityStub identityStub;

    public InMemoryWorkOrderStub(MutableTestClock clock, TestIdentityStub identityStub) {
        this.clock = clock;
        this.identityStub = identityStub;
    }

    public void clear() {
        orders.clear();
        flows.clear();
        orderDispatchScripts.clear();
        commandResults.clear();
        failTransition.set(false);
        flowIdSeq.set(1000L);
    }

    public StubOrder saveOrder(StubOrder order) {
        orders.put(order.id, order);
        return order;
    }

    public StubOrder getOrder(long orderId) {
        return orders.get(orderId);
    }

    public void setFailTransition(boolean fail) {
        this.failTransition.set(fail);
    }

    public void enqueueDispatchScript(long orderId, Supplier<DispatchResult> step) {
        orderDispatchScripts.computeIfAbsent(orderId, k -> new ConcurrentLinkedQueue<>()).add(step);
    }

    public void addFlow(OrderFlowView flow) {
        flows.add(flow);
    }

    @Override
    public OrderSnapshot lockForBusiness(long orderId, Actor actor) {
        return requireVisible(orderId, actor);
    }

    @Override
    public OrderSnapshot requireVisible(long orderId, Actor actor) {
        StubOrder order = orders.get(orderId);
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        if (actor != null && (actor.system() || RoleGuard.isAdmin(actor))) {
            return order.toSnapshot();
        }
        if (actor != null && actor.userId() != null && actor.userId().equals(order.reporterId)) {
            return order.toSnapshot();
        }
        if (actor != null && actor.userId() != null && order.workerId != null) {
            var workerUserId = identityStub.findUserIdByWorkerId(order.workerId);
            if (workerUserId.isPresent() && workerUserId.getAsLong() == actor.userId()) {
                return order.toSnapshot();
            }
        }
        throw new BusinessException(403, "无权访问该工单");
    }

    @Override
    public OrderSnapshot transition(TransitionCommand cmd, Actor actor) {
        if (failTransition.get()) {
            throw new BusinessException(500, "模拟 M2 状态流转失败以验证共享事务回滚");
        }
        StubOrder order = orders.get(cmd.orderId());
        if (order == null) {
            throw new BusinessException(404, "工单不存在");
        }
        synchronized (order) {
            if (order.version != cmd.expectedVersion()) {
                throw new BusinessException(409, "工单版本已变更，请刷新后重试");
            }
            String prev = order.status;
            switch (cmd.action()) {
                case ACCEPT_RESULT -> {
                    if (!"TO_ACCEPT".equals(order.status)) {
                        throw new BusinessException(409, "当前状态不可验收通过");
                    }
                    order.status = "COMPLETED";
                    order.deadline = null;
                }
                case REQUEST_REWORK -> {
                    if (!"TO_ACCEPT".equals(order.status)) {
                        throw new BusinessException(409, "当前状态不可申请返修");
                    }
                    order.status = "REWORK";
                    order.deadline = null;
                    order.consecutiveTimeoutReassigns = 0;
                }
                case ACCEPT -> {
                    if (!"ASSIGNED".equals(order.status)) {
                        throw new BusinessException(409, "当前状态不可接单");
                    }
                    order.status = "PROCESSING";
                    order.phaseStartedAt = clock.instant();
                    order.consecutiveTimeoutReassigns = 0;
                }
                default -> {
                    if (cmd.targetWorkerId() != null) {
                        order.workerId = cmd.targetWorkerId();
                    }
                }
            }
            order.version += 1;
            flows.add(new OrderFlowView(
                    flowIdSeq.incrementAndGet(),
                    order.id,
                    order.version,
                    order.repairRound,
                    cmd.action().name(),
                    prev,
                    order.status,
                    actor != null ? actor.userId() : null,
                    order.reporterId,
                    order.campusId,
                    null,
                    order.workerId,
                    clock.instant(),
                    cmd.reason()
            ));
            return order.toSnapshot();
        }
    }

    @Override
    public DispatchResult reassignExpired(long orderId, long expectedVersion, String commandId, Actor actor) {
        if (commandId != null && commandResults.containsKey(commandId)) {
            return commandResults.get(commandId);
        }
        Queue<Supplier<DispatchResult>> queue = orderDispatchScripts.get(orderId);
        if (queue != null) {
            Supplier<DispatchResult> next = queue.poll();
            if (next != null) {
                DispatchResult res = next.get();
                if (commandId != null && res != null) {
                    commandResults.put(commandId, res);
                }
                return res;
            }
        }
        StubOrder order = orders.get(orderId);
        if (order == null) {
            return new DispatchResult(false, null, null, "CONFLICT");
        }
        DispatchResult result;
        synchronized (order) {
            if (!"ASSIGNED".equals(order.status) || order.version != expectedVersion) {
                result = new DispatchResult(false, order.workerId, order.version, "ALREADY_ACCEPTED");
            } else if (order.consecutiveTimeoutReassigns >= 2) {
                result = new DispatchResult(false, order.workerId, order.version, "MAX_RETRY_EXCEEDED");
            } else {
                long newWorker = order.workerId == null ? 102L : order.workerId + 1;
                order.workerId = newWorker;
                order.repairRound += 1;
                order.version += 1;
                order.phaseStartedAt = clock.instant();
                order.deadline = clock.instant().plusSeconds(900);
                order.consecutiveTimeoutReassigns += 1;
                result = new DispatchResult(true, newWorker, order.version, "ASSIGNED");
            }
        }
        if (commandId != null) {
            commandResults.put(commandId, result);
        }
        return result;
    }

    @Override
    public List<SlaOrderCandidate> findSlaCandidates(String status, Instant deadlineBeforeOrNull, int page, int size) {
        List<SlaOrderCandidate> matched = new ArrayList<>();
        for (StubOrder order : orders.values()) {
            synchronized (order) {
                if (!status.equals(order.status)) {
                    continue;
                }
                if (deadlineBeforeOrNull != null) {
                    if (order.deadline == null || order.deadline.isAfter(deadlineBeforeOrNull)) {
                        continue;
                    }
                }
                matched.add(order.toSlaCandidate());
            }
        }
        matched.sort(Comparator.comparingLong(SlaOrderCandidate::orderId));
        int from = Math.max(0, (page - 1) * size);
        if (from >= matched.size()) {
            return List.of();
        }
        int to = Math.min(matched.size(), from + size);
        return matched.subList(from, to);
    }

    @Override
    public Optional<SlaOrderCandidate> findByOrderId(long orderId) {
        StubOrder order = orders.get(orderId);
        return order == null ? Optional.empty() : Optional.of(order.toSlaCandidate());
    }

    @Override
    public long findFlowIdWatermarkSince(Instant since) {
        return flows.stream()
                .filter(f -> f.occurredAt().isBefore(since))
                .mapToLong(OrderFlowView::id)
                .max()
                .orElse(0L);
    }

    @Override
    public List<OrderFlowView> listFlowsAfter(long scanFrom, int limit) {
        return flows.stream()
                .filter(f -> f.id() > scanFrom)
                .sorted(Comparator.comparingLong(OrderFlowView::id))
                .limit(limit)
                .toList();
    }
}
