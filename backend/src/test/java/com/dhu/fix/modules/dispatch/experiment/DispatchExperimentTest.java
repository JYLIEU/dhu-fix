package com.dhu.fix.modules.dispatch.experiment;

import com.dhu.fix.modules.dispatch.contracts.WorkerCandidate;
import com.dhu.fix.modules.dispatch.strategy.DispatchContext;
import com.dhu.fix.modules.dispatch.strategy.DispatchStrategy;
import com.dhu.fix.modules.dispatch.strategy.DispatchWeights;
import com.dhu.fix.modules.dispatch.strategy.LeastLoadDispatchStrategy;
import com.dhu.fix.modules.dispatch.strategy.RoundRobinDispatchStrategy;
import com.dhu.fix.modules.dispatch.strategy.ScoreBreakdown;
import com.dhu.fix.modules.dispatch.strategy.WeightedDispatchStrategy;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M2 调度策略对比实验（对应任务 M2-06「调度对比实验」）。
 *
 * <p>在完全相同的工单序列与候选人员状态下，分别用轮询、最小负载、加权三种策略做顺序派单，
 * 验证以下不变量并输出对比数据：</p>
 * <ol>
 *   <li>任何策略都不会把工单派给已满容量的人员，累计分配数不超过 capacity；</li>
 *   <li>候选耗尽后工单保持未分配，不产生超发；</li>
 *   <li>每一步的选择都满足各自策略的规则（轮询取最久未派单、最小负载取负载率最低、加权取综合得分最高）；</li>
 *   <li>同样输入下实验可复现，结果稳定。</li>
 * </ol>
 *
 * <p>本测试不依赖 Spring 上下文与数据库，纯内存演算，因此可以离线复跑。</p>
 */
class DispatchExperimentTest {

    private static final Instant BASE = Instant.parse("2026-01-01T00:00:00Z");

    /** 仿真用的可变维修人员状态。 */
    private static final class SimWorker {
        private final long id;
        private final int capacity;
        private final int proficiency;
        private final int quality;
        private final Integer distanceMeters;
        private int activeCount;
        private Instant lastAssignedAt;

        private SimWorker(long id, int capacity, int proficiency, int quality, Integer distanceMeters) {
            this.id = id;
            this.capacity = capacity;
            this.proficiency = proficiency;
            this.quality = quality;
            this.distanceMeters = distanceMeters;
        }

        private WorkerCandidate toCandidate() {
            return new WorkerCandidate(id, id + 100, "worker-" + id, capacity, activeCount, distanceMeters,
                    proficiency, quality, lastAssignedAt);
        }
    }

    private record RunResult(Map<Long, Integer> perWorker, int unassigned, List<Long> sequence) {
    }

    @Test
    void threeStrategiesShouldRespectCapacityAndOwnRule() {
        List<DispatchStrategy> strategies = List.of(
                new RoundRobinDispatchStrategy(),
                new LeastLoadDispatchStrategy(),
                new WeightedDispatchStrategy());

        System.out.println("=== M2 调度策略对比实验：8 张工单，总容量 8 ===");
        System.out.printf("%-14s %-28s %-10s %-10s%n", "策略", "每人员分配数", "未分配", "分配顺序");

        List<RunResult> results = new ArrayList<>();
        for (DispatchStrategy strategy : strategies) {
            RunResult result = simulate(strategy, 8, true);
            results.add(result);
            assertEquals(0, result.unassigned(), strategy.name() + " 在容量充足时不应留下未分配工单");
            assertEquals(8, result.sequence().size(), strategy.name() + " 应恰好分配 8 张工单");
            System.out.printf("%-14s %-28s %-10d %-10s%n",
                    strategy.name(), result.perWorker(), result.unassigned(), result.sequence());
        }

        // 三种策略的分配结果不应完全相同，否则说明策略差异未生效。
        assertFalse(results.get(0).sequence().equals(results.get(2).sequence()),
                "轮询与加权在含距离差异的输入下应产生不同的分配序列");
    }

    @Test
    void capacityExhaustionShouldLeaveOrdersUnassignedInsteadOfOverAssign() {
        for (DispatchStrategy strategy : List.of(
                new RoundRobinDispatchStrategy(),
                new LeastLoadDispatchStrategy(),
                new WeightedDispatchStrategy())) {
            RunResult result = simulate(strategy, 12, true);
            assertEquals(8, result.sequence().size(), strategy.name() + " 总容量 8，最多只能分配 8 张");
            assertEquals(4, result.unassigned(), strategy.name() + " 剩余 4 张应保持未分配");
        }
    }

    @Test
    void experimentShouldBeReproducible() {
        RunResult first = simulate(new WeightedDispatchStrategy(), 8, false);
        RunResult second = simulate(new WeightedDispatchStrategy(), 8, false);
        assertEquals(first.sequence(), second.sequence(), "相同输入下加权策略的分配序列必须可复现");
        assertEquals(first.perWorker(), second.perWorker());
    }

    /**
     * 顺序派单仿真。
     *
     * @param verifyRule 是否逐步校验该策略的选择符合自身规则
     */
    private RunResult simulate(DispatchStrategy strategy, int orderCount, boolean verifyRule) {
        List<SimWorker> workers = new ArrayList<>(List.of(
                new SimWorker(1, 3, 95, 90, 200),
                new SimWorker(2, 2, 80, 85, 800),
                new SimWorker(3, 2, 60, 70, null),
                new SimWorker(4, 1, 75, 88, 400)));

        Map<Long, Integer> perWorker = new LinkedHashMap<>();
        workers.forEach(w -> perWorker.put(w.id, 0));
        List<Long> sequence = new ArrayList<>();
        int unassigned = 0;

        for (int i = 0; i < orderCount; i++) {
            DispatchContext context = orderAt(i);
            List<WorkerCandidate> candidates = workers.stream()
                    .filter(w -> w.activeCount < w.capacity)
                    .map(SimWorker::toCandidate)
                    .toList();

            if (candidates.isEmpty()) {
                unassigned++;
                continue;
            }

            Optional<WorkerCandidate> selected = strategy.select(context, candidates);
            assertTrue(selected.isPresent(), strategy.name() + " 有候选时必须选出人员");
            WorkerCandidate chosen = selected.get();

            if (verifyRule) {
                assertRuleHolds(strategy, context, candidates, chosen);
            }

            SimWorker target = workers.stream()
                    .filter(w -> w.id == chosen.workerId())
                    .findFirst()
                    .orElseThrow();
            assertTrue(target.activeCount < target.capacity,
                    strategy.name() + " 不得把工单派给已满容量人员 " + target.id);

            target.activeCount++;
            target.lastAssignedAt = BASE.plusSeconds(i + 1L);
            perWorker.merge(target.id, 1, Integer::sum);
            sequence.add(target.id);
        }

        // 容量上限校验：分配次数不得超过 capacity。
        for (SimWorker w : workers) {
            assertTrue(perWorker.get(w.id) <= w.capacity,
                    strategy.name() + " 给人员 " + w.id + " 分配了 " + perWorker.get(w.id)
                            + " 张，超过容量 " + w.capacity);
        }

        return new RunResult(perWorker, unassigned, sequence);
    }

    private static void assertRuleHolds(DispatchStrategy strategy,
                                        DispatchContext context,
                                        List<WorkerCandidate> candidates,
                                        WorkerCandidate chosen) {
        switch (strategy.name()) {
            case "ROUND_ROBIN" -> {
                for (WorkerCandidate other : candidates) {
                    if (other.workerId() == chosen.workerId()) {
                        continue;
                    }
                    Instant chosenAt = chosen.lastAssignedAt();
                    if (chosenAt == null) {
                        // 被选中者从未派单，优先级最高，直接满足规则
                        continue;
                    }
                    assertNotNull(other.lastAssignedAt(),
                            "ROUND_ROBIN 选中了有派单时间的人员，但候选中存在从未派单者");
                    assertFalse(other.lastAssignedAt().isBefore(chosenAt),
                            "ROUND_ROBIN 选中的应是最久未派单人员");
                }
            }
            case "LEAST_LOAD" -> {
                for (WorkerCandidate other : candidates) {
                    assertTrue(chosen.loadRatio() <= other.loadRatio() + 1e-9,
                            "LEAST_LOAD 选中的应是负载率最低人员");
                }
            }
            case "WEIGHTED" -> {
                WeightedDispatchStrategy weighted = new WeightedDispatchStrategy();
                DispatchWeights weights = DispatchWeights.forPriority(context.priority());
                ScoreBreakdown chosenScore = weighted.score(chosen, weights);
                for (WorkerCandidate other : candidates) {
                    assertTrue(chosenScore.total() >= weighted.score(other, weights).total() - 1e-9,
                            "WEIGHTED 选中的应是综合得分最高人员");
                }
            }
            default -> throw new IllegalStateException("未知策略: " + strategy.name());
        }
    }

    /** 工单序列：偶数 NORMAL、奇数 HIGH，用于观察紧急权重对距离偏好的影响。 */
    private static DispatchContext orderAt(int index) {
        String priority = index % 2 == 1 ? "HIGH" : "NORMAL";
        return new DispatchContext(index + 1L, priority, 1L, 1L);
    }
}
