package com.dhu.fix.modules.evaluation.mapper;

import com.dhu.fix.modules.evaluation.entity.RepairEvaluation;
import com.dhu.fix.modules.evaluation.service.impl.EvaluationQueryServiceImpl;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RepairEvaluationMapper {

    int insert(RepairEvaluation entity);

    RepairEvaluation selectByOrderId(@Param("orderId") long orderId);

    EvaluationQueryServiceImpl.WorkerScoreStats selectWorkerScoreStats(@Param("workerId") long workerId);
}
