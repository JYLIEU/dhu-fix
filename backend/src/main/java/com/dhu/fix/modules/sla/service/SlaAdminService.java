package com.dhu.fix.modules.sla.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.sla.dto.SlaEventQuery;
import com.dhu.fix.modules.sla.dto.SlaRuleUpdateRequest;
import com.dhu.fix.modules.sla.vo.SlaEventVO;
import com.dhu.fix.modules.sla.vo.SlaRuleVO;

import java.util.List;

public interface SlaAdminService {

    List<SlaRuleVO> listRules(String priority, Boolean enabledOnly, Actor actor);

    SlaRuleVO publishNewVersion(SlaRuleUpdateRequest req, Actor actor);

    PageResult<SlaEventVO> listEvents(SlaEventQuery query, Actor actor);
}
