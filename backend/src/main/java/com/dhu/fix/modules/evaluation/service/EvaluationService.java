package com.dhu.fix.modules.evaluation.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.evaluation.dto.EvaluationSubmitRequest;
import com.dhu.fix.modules.evaluation.vo.EvaluationVO;

public interface EvaluationService {

    EvaluationVO submitEvaluation(long orderId, EvaluationSubmitRequest req, Actor actor);

    EvaluationVO getEvaluation(long orderId, Actor actor);
}
