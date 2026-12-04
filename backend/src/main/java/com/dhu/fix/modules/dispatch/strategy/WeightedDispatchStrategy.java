package com.dhu.fix.modules.dispatch.strategy;

import com.dhu.fix.modules.dispatch.contracts.WorkerCandidate;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 加权综合评分策略。
 *
 * <p>距离分 D = 100 × max(0, 1 − d/1000)；距离未知时取中性 50 分并标记估计，
 * 禁止把未知距离当作 0 米。负载分 L = 100 × max(0, 1 − n/C)。
 * 技能分 K 与质量分 Q 直接取 0–100 区间值。</p>
 */
@Component
public class WeightedDispatchStrategy implements DispatchStrategy {

    /** 距离未知时的中性分（总体方案 6.2）。 */
    private static final double NEUTRAL_DISTANCE_SCORE = 50.0;
    private static final double MAX_DISTANCE_METERS = 1000.0;

    @Override
    public Optional<WorkerCandidate> select(DispatchContext context, List<WorkerCandidate> candidates) {
        DispatchWeights weights = DispatchWeights.forPriority(context.priority());
        Comparator<WorkerCandidate> order =
                Comparator.<WorkerCandidate>comparingDouble(c -> score(c, weights).total()).reversed()
                        .thenComparing(WorkerCandidate::lastAssignedAt,
                                Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparingLong(WorkerCandidate::workerId);
        return candidates.stream().min(order);
    }

    /**
     * 计算单个候选人的得分明细。分数保留完整精度排序，展示时可再四舍五入。
     */
    public ScoreBreakdown score(WorkerCandidate candidate, DispatchWeights weights) {
        boolean estimated = candidate.distanceMeters() == null;
        double distanceScore = estimated
                ? NEUTRAL_DISTANCE_SCORE
                : 100.0 * Math.max(0.0, 1.0 - candidate.distanceMeters() / MAX_DISTANCE_METERS);
        double loadScore = 100.0 * Math.max(0.0, 1.0 - candidate.loadRatio());
        double skillScore = clamp(candidate.proficiency());
        double qualityScore = clamp(candidate.qualityScore());
        double total = weights.distance() * distanceScore
                + weights.load() * loadScore
                + weights.skill() * skillScore
                + weights.quality() * qualityScore;
        return new ScoreBreakdown(candidate.workerId(), distanceScore, loadScore,
                skillScore, qualityScore, total, estimated);
    }

    private static double clamp(int value) {
        if (value < 0) {
            return 0.0;
        }
        return Math.min(value, 100.0);
    }

    @Override
    public String name() {
        return "WEIGHTED";
    }
}
