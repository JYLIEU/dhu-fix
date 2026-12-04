package com.dhu.fix.modules.dispatch.strategy;

import com.dhu.fix.modules.dispatch.contracts.WorkerCandidate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 轮询策略：按「最久未派单」优先，等价于以 last_assigned_at 为持久化游标。
 * 从未派单（lastAssignedAt 为空）的人员优先级最高，平局按 ID 稳定排序。
 */
@Component
public class RoundRobinDispatchStrategy implements DispatchStrategy {

    private static final Comparator<WorkerCandidate> ORDER =
            Comparator.comparing(WorkerCandidate::lastAssignedAt,
                            Comparator.nullsFirst(Comparator.naturalOrder()))
                    .thenComparingLong(WorkerCandidate::workerId);

    @Override
    public Optional<WorkerCandidate> select(DispatchContext context, List<WorkerCandidate> candidates) {
        return candidates.stream().min(ORDER);
    }

    @Override
    public String name() {
        return "ROUND_ROBIN";
    }
}
