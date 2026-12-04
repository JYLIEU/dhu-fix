package com.dhu.fix.modules.dispatch.strategy;

import com.dhu.fix.modules.dispatch.contracts.WorkerCandidate;

import java.util.List;
import java.util.Optional;

/**
 * 派单策略。候选集合已通过硬约束筛选，策略只负责在集合内选择，不得跳过技能等约束。
 */
public interface DispatchStrategy {

    Optional<WorkerCandidate> select(DispatchContext context, List<WorkerCandidate> candidates);

    /** 策略标识，持久化到 dispatch_record.strategy。 */
    String name();
}
