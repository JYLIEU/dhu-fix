package com.dhu.fix.modules.audit.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.audit.dto.OperationLogQuery;
import com.dhu.fix.modules.audit.vo.OperationLogVO;

public interface OperationLogQueryService {

    PageResult<OperationLogVO> query(OperationLogQuery query, Actor actor);
}
