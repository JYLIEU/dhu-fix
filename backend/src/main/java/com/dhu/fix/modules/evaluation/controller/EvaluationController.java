package com.dhu.fix.modules.evaluation.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.evaluation.dto.EvaluationSubmitRequest;
import com.dhu.fix.modules.evaluation.dto.InspectionSubmitRequest;
import com.dhu.fix.modules.evaluation.service.AcceptanceService;
import com.dhu.fix.modules.evaluation.service.EvaluationService;
import com.dhu.fix.modules.evaluation.vo.AcceptanceRecordVO;
import com.dhu.fix.modules.evaluation.vo.EvaluationVO;
import com.dhu.fix.modules.evaluation.vo.QualityAttachmentVO;
import com.dhu.fix.modules.evaluation.vo.QualityRepairRecordVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/orders/{id}")
public class EvaluationController {

    private final ActorAccessor actorAccessor;
    private final AcceptanceService acceptanceService;
    private final EvaluationService evaluationService;

    public EvaluationController(ActorAccessor actorAccessor,
                                AcceptanceService acceptanceService,
                                EvaluationService evaluationService) {
        this.actorAccessor = actorAccessor;
        this.acceptanceService = acceptanceService;
        this.evaluationService = evaluationService;
    }

    @PostMapping("/inspection")
    public ApiResponse<AcceptanceRecordVO> submitInspection(@PathVariable("id") long orderId,
                                                            @Valid @RequestBody InspectionSubmitRequest req) {
        return ApiResponse.success(acceptanceService.submitInspection(orderId, req, actorAccessor.requireActor()));
    }

    @GetMapping("/acceptances")
    public ApiResponse<List<AcceptanceRecordVO>> listAcceptances(@PathVariable("id") long orderId) {
        return ApiResponse.success(acceptanceService.listAcceptances(orderId, actorAccessor.requireActor()));
    }

    @PostMapping("/evaluation")
    public ApiResponse<EvaluationVO> submitEvaluation(@PathVariable("id") long orderId,
                                                      @Valid @RequestBody EvaluationSubmitRequest req) {
        return ApiResponse.success(evaluationService.submitEvaluation(orderId, req, actorAccessor.requireActor()));
    }

    @GetMapping("/evaluation")
    public ApiResponse<EvaluationVO> getEvaluation(@PathVariable("id") long orderId) {
        return ApiResponse.success(evaluationService.getEvaluation(orderId, actorAccessor.requireActor()));
    }

    @GetMapping("/repair-records")
    public ApiResponse<List<QualityRepairRecordVO>> listRepairRecords(@PathVariable("id") long orderId) {
        return ApiResponse.success(acceptanceService.listRepairRecords(orderId, actorAccessor.requireActor()));
    }

    @GetMapping("/quality-attachments")
    public ApiResponse<List<QualityAttachmentVO>> listOrderAttachments(@PathVariable("id") long orderId) {
        return ApiResponse.success(acceptanceService.listOrderAttachments(orderId, actorAccessor.requireActor()));
    }
}
