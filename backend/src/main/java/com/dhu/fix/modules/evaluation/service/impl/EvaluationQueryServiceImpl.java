package com.dhu.fix.modules.evaluation.service.impl;

import com.dhu.fix.modules.evaluation.contracts.EvaluationQueryService;
import com.dhu.fix.modules.evaluation.contracts.WorkerQualitySummary;
import com.dhu.fix.modules.evaluation.mapper.RepairEvaluationMapper;
import org.springframework.stereotype.Service;

import java.util.OptionalInt;

@Service
public class EvaluationQueryServiceImpl implements EvaluationQueryService {

    private final RepairEvaluationMapper evaluationMapper;

    public EvaluationQueryServiceImpl(RepairEvaluationMapper evaluationMapper) {
        this.evaluationMapper = evaluationMapper;
    }

    @Override
    public OptionalInt workerQuality(long workerId) {
        return workerQualitySummary(workerId).qualityScore();
    }

    @Override
    public WorkerQualitySummary workerQualitySummary(long workerId) {
        WorkerScoreStats stats = evaluationMapper.selectWorkerScoreStats(workerId);
        if (stats == null || stats.validCount() == 0 || stats.avgStar() == null) {
            return new WorkerQualitySummary(OptionalInt.empty(), 0L);
        }
        int score = (int) Math.round(stats.avgStar() * 20.0);
        int bounded = Math.max(0, Math.min(100, score));
        return new WorkerQualitySummary(OptionalInt.of(bounded), stats.validCount());
    }

    public record WorkerScoreStats(long validCount, Double avgStar) {
    }
}
