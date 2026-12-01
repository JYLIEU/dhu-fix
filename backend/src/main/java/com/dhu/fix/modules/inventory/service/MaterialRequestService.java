package com.dhu.fix.modules.inventory.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.inventory.dto.MaterialRequestCreateDTO;
import com.dhu.fix.modules.inventory.dto.MaterialRequestReviewDTO;
import com.dhu.fix.modules.inventory.dto.MaterialReturnDTO;
import com.dhu.fix.modules.inventory.vo.MaterialRequestView;

public interface MaterialRequestService {

    MaterialRequestView create(MaterialRequestCreateDTO dto, Actor actor);

    PageResult<MaterialRequestView> list(String status, Long repairRecordId, Long orderId,
                                         Integer page, Integer size, Actor actor);

    MaterialRequestView review(long id, MaterialRequestReviewDTO dto, Actor actor);

    MaterialRequestView confirmOutbound(long id, Actor actor);

    MaterialRequestView returnMaterial(long id, MaterialReturnDTO dto, Actor actor);
}
