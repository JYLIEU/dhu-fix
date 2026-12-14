package com.dhu.fix.modules.evaluation.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.evaluation.dto.EvaluationSubmitRequest;
import com.dhu.fix.modules.evaluation.entity.RepairEvaluation;
import com.dhu.fix.modules.evaluation.mapper.RepairEvaluationMapper;
import com.dhu.fix.modules.evaluation.service.EvaluationService;
import com.dhu.fix.modules.evaluation.spi.WorkOrderLifecycleGateway;
import com.dhu.fix.modules.evaluation.vo.EvaluationVO;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

@Service
public class EvaluationServiceImpl implements EvaluationService {

    private final ObjectProvider<WorkOrderLifecycleGateway> lifecycleGatewayProvider;
    private final RepairEvaluationMapper evaluationMapper;
    private final Clock clock;
    private final QualityOrderAccessGuard accessGuard;

    public EvaluationServiceImpl(ObjectProvider<WorkOrderLifecycleGateway> lifecycleGatewayProvider,
                                 RepairEvaluationMapper evaluationMapper,
                                 Clock clock) {
        this(lifecycleGatewayProvider, evaluationMapper, clock, null);
    }

    @Autowired
    public EvaluationServiceImpl(ObjectProvider<WorkOrderLifecycleGateway> lifecycleGatewayProvider,
                                 RepairEvaluationMapper evaluationMapper,
                                 Clock clock,
                                 QualityOrderAccessGuard accessGuard) {
        this.lifecycleGatewayProvider = lifecycleGatewayProvider;
        this.evaluationMapper = evaluationMapper;
        this.clock = clock;
        this.accessGuard = accessGuard != null
                ? accessGuard
                : new QualityOrderAccessGuard(lifecycleGatewayProvider, null, null);
    }

    @Override
    @OperationLog(action = "ORDER_EVALUATE", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
    @Transactional(rollbackFor = Exception.class)
    public EvaluationVO submitEvaluation(long orderId, EvaluationSubmitRequest req, Actor actor) {
        if (actor == null || actor.userId() == null) {
            throw new BusinessException(401, "未登录");
        }
        WorkOrderLifecycleGateway lifecycle = lifecycleGatewayProvider.getIfAvailable();
        if (lifecycle == null) {
            throw new BusinessException(503, "M2 工单查询服务尚未接入，暂时无法提交评价");
        }
        OrderSnapshot snapshot = lifecycle.requireVisible(orderId, actor);
        if (!Objects.equals(snapshot.reporterId(), actor.userId())) {
            throw new BusinessException(403, "仅原报修人可对该工单评价");
        }
        if (!"COMPLETED".equals(snapshot.status())) {
            throw new BusinessException(409, "仅已完成工单允许评价，当前状态：" + snapshot.status());
        }
        if (snapshot.workerId() == null) {
            throw new BusinessException(409, "工单未关联维修人员档案，无法评价");
        }

        Instant now = clock.instant();
        RepairEvaluation entity = new RepairEvaluation();
        entity.setOrderId(orderId);
        entity.setReporterId(actor.userId());
        entity.setWorkerId(snapshot.workerId());
        entity.setSpeedScore(req.speedScore());
        entity.setAttitudeScore(req.attitudeScore());
        entity.setQualityScore(req.qualityScore());
        entity.setContent(req.content() == null ? null : req.content().trim());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            evaluationMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(409, "该工单已完成评价，不可重复提交");
        }
        return EvaluationVO.from(entity);
    }

    @Override
    public EvaluationVO getEvaluation(long orderId, Actor actor) {
        accessGuard.requireAccess(orderId, actor);
        RepairEvaluation entity = evaluationMapper.selectByOrderId(orderId);
        return entity == null ? null : EvaluationVO.from(entity);
    }
}
