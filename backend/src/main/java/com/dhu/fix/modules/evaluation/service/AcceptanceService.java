package com.dhu.fix.modules.evaluation.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.evaluation.dto.InspectionSubmitRequest;
import com.dhu.fix.modules.evaluation.vo.AcceptanceRecordVO;

import java.util.List;

public interface AcceptanceService {

    AcceptanceRecordVO submitInspection(long orderId, InspectionSubmitRequest req, Actor actor);

    List<AcceptanceRecordVO> listAcceptances(long orderId, Actor actor);
}
