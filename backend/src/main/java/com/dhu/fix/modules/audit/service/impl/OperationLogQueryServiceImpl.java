package com.dhu.fix.modules.audit.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageQuery;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.audit.dto.OperationLogQuery;
import com.dhu.fix.modules.audit.mapper.OperationLogMapper;
import com.dhu.fix.modules.audit.service.OperationLogQueryService;
import com.dhu.fix.modules.audit.vo.OperationLogVO;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

@Service
public class OperationLogQueryServiceImpl implements OperationLogQueryService {

    private static final Set<String> VALID_OUTCOMES = Set.of("SUCCESS", "FAILED", "ROLLED_BACK");

    private final OperationLogMapper operationLogMapper;

    public OperationLogQueryServiceImpl(OperationLogMapper operationLogMapper) {
        this.operationLogMapper = operationLogMapper;
    }

    @Override
    public PageResult<OperationLogVO> query(OperationLogQuery query, Actor actor) {
        if (!RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            throw new BusinessException(403, "仅系统管理员可查询操作审计日志");
        }
        OperationLogQuery safeQuery = query == null
                ? new OperationLogQuery(null, null, null, null, null, null, 1, 20)
                : query;
        if (safeQuery.startTime() != null && safeQuery.endTime() != null
                && safeQuery.startTime().isAfter(safeQuery.endTime())) {
            throw new BusinessException(400, "开始时间不能晚于结束时间");
        }
        if (safeQuery.outcome() != null && !safeQuery.outcome().isBlank()
                && !VALID_OUTCOMES.contains(safeQuery.outcome())) {
            throw new BusinessException(400, "不支持的审计结果枚举：" + safeQuery.outcome());
        }
        PageQuery pq = PageQuery.of(safeQuery.page(), safeQuery.size());
        long total = operationLogMapper.countByQuery(safeQuery);
        List<OperationLogVO> records = total == 0
                ? List.of()
                : operationLogMapper.selectByQuery(safeQuery, pq.offset(), pq.size())
                        .stream()
                        .map(OperationLogVO::from)
                        .toList();
        return PageResult.of(records, total, pq.page(), pq.size());
    }
}
