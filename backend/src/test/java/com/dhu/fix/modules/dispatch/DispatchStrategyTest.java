package com.dhu.fix.modules.dispatch;

import com.dhu.fix.modules.dispatch.contracts.WorkerCandidate;
import com.dhu.fix.modules.dispatch.strategy.DispatchContext;
import com.dhu.fix.modules.dispatch.strategy.DispatchWeights;
import com.dhu.fix.modules.dispatch.strategy.LeastLoadDispatchStrategy;
import com.dhu.fix.modules.dispatch.strategy.RoundRobinDispatchStrategy;
import com.dhu.fix.modules.dispatch.strategy.ScoreBreakdown;
import com.dhu.fix.modules.dispatch.strategy.WeightedDispatchStrategy;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 三种调度策略的纯单元测试，不依赖数据库。
 */
class DispatchStrategyTest {

    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");
    private static final DispatchContext NORMAL_CONTEXT = new DispatchContext(1L, "NORMAL", 1L, 1L);

    private final RoundRobinDispatchStrategy roundRobin = new RoundRobinDispatchStrategy();
    private final LeastLoadDispatchStrategy leastLoad = new LeastLoadDispatchStrategy();
    private final WeightedDispatchStrategy weighted = new WeightedDispatchStrategy();

    private static WorkerCandidate worker(long id, int active, int capacity, Integer distance,
                                          int skill, int quality, Instant lastAssigned) {
        return new WorkerCandidate(id, id + 100, "worker-" + id, capacity, active, distance, skill, quality, lastAssigned);
    }

    @Test
    void roundRobinPrefersLongestIdleWorker() {
        WorkerCandidate justAssigned = worker(1, 0, 5, 100, 80, 80, T0);
        WorkerCandidate idleLonger = worker(2, 0, 5, 100, 80, 80, T0.minusSeconds(3600));
        Optional<WorkerCandidate> selected = roundRobin.select(NORMAL_CONTEXT, List.of(justAssigned, idleLonger));
        assertEquals(2L, selected.orElseThrow().workerId());
    }

    @Test
    void leastLoadPrefersLowestLoadRatio() {
        WorkerCandidate busy = worker(1, 4, 5, 50, 90, 90, T0);
        WorkerCandidate relaxed = worker(2, 1, 5, 900, 60, 60, T0);
        Optional<WorkerCandidate> selected = leastLoad.select(NORMAL_CONTEXT, List.of(busy, relaxed));
        assertEquals(2L, selected.orElseThrow().workerId());
    }

    @Test
    void weightedShouldNotTreatUnknownDistanceAsZeroMeters() {
        WorkerCandidate unknownDistance = worker(1, 0, 5, null, 80, 80, T0);
        ScoreBreakdown breakdown = weighted.score(unknownDistance, DispatchWeights.NORMAL);
        assertTrue(breakdown.distanceEstimated());
        assertEquals(50.0, breakdown.distanceScore(), 0.001);
    }

    @Test
    void weightedNormalShouldPreferBetterOverallCandidate() {
        WorkerCandidate good = worker(1, 0, 5, 100, 95, 95, T0);
        WorkerCandidate poor = worker(2, 1, 5, 800, 60, 60, T0);
        Optional<WorkerCandidate> selected = weighted.select(NORMAL_CONTEXT, List.of(good, poor));
        assertEquals(1L, selected.orElseThrow().workerId());
    }

    @Test
    void urgentWeightsShouldIncreaseDistanceInfluence() {
        WorkerCandidate farButIdle = worker(1, 0, 5, 900, 70, 70, T0);
        WorkerCandidate nearButBusy = worker(2, 4, 5, 100, 70, 70, T0);
        Optional<WorkerCandidate> normalPick = weighted.select(NORMAL_CONTEXT, List.of(farButIdle, nearButBusy));
        DispatchContext urgentContext = new DispatchContext(1L, "URGENT", 1L, 1L);
        Optional<WorkerCandidate> urgentPick = weighted.select(urgentContext, List.of(farButIdle, nearButBusy));
        assertEquals(1L, normalPick.orElseThrow().workerId(), "普通工单优先空闲人员");
        assertEquals(2L, urgentPick.orElseThrow().workerId(), "紧急工单优先近距离人员");
        assertEquals(DispatchWeights.URGENT, DispatchWeights.forPriority("URGENT"));
        assertEquals(DispatchWeights.NORMAL, DispatchWeights.forPriority("LOW"));
    }
}
