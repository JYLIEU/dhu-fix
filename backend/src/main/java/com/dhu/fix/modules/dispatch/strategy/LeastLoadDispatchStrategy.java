package com.dhu.fix.modules.dispatch.strategy;

import com.dhu.fix.modules.dispatch.contracts.WorkerCandidate;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 最小负载策略：按 n/C 升序，平局依次按距离（未知距离视为最差）、最近派单时间、ID。
 */
@Component
public class LeastLoadDispatchStrategy implements DispatchStrategy {

    private static final Comparator<WorkerCandidate> ORDER =
            Comparator.comparingDouble(WorkerCandidate::loadRatio)
                    .thenComparing(c -> c.distanceMeters() == null ? Integer.MAX_VALUE : c.distanceMeters())
                    .thenComparing(WorkerCandidate::lastAssignedAt,
                            Comparator.nullsFirst(Comparator.naturalOrder()))
                    .thenComparingLong(WorkerCandidate::workerId);

    @Override
    public Optional<WorkerCandidate> select(DispatchContext context, List<WorkerCandidate> candidates) {
        return candidates.stream().min(ORDER);
    }

    @Override
    public String name() {
        return "LEAST_LOAD";
    }
}
