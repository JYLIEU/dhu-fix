package com.dhu.fix.modules.evaluation.contracts;

import java.util.OptionalInt;

/**
 * M4 对外暴露的维修人员历史质量查询接口（供 M2 智能派单评分使用）。
 */
public interface EvaluationQueryService {

    OptionalInt workerQuality(long workerId);

    WorkerQualitySummary workerQualitySummary(long workerId);
}
