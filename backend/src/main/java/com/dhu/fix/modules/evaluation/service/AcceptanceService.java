package com.dhu.fix.modules.evaluation.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.evaluation.dto.InspectionSubmitRequest;
import com.dhu.fix.modules.evaluation.vo.AcceptanceRecordVO;
import com.dhu.fix.modules.evaluation.vo.QualityAttachmentVO;
import com.dhu.fix.modules.evaluation.vo.QualityRepairRecordVO;

import java.util.List;

public interface AcceptanceService {

    AcceptanceRecordVO submitInspection(long orderId, InspectionSubmitRequest req, Actor actor);

    List<AcceptanceRecordVO> listAcceptances(long orderId, Actor actor);

    List<QualityRepairRecordVO> listRepairRecords(long orderId, Actor actor);

    List<QualityAttachmentVO> listOrderAttachments(long orderId, Actor actor);
}
