package com.dhu.fix.modules.audit.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageQuery;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.audit.dto.OperationLogQuery;
import com.dhu.fix.modules.audit.entity.OperationLogEntity;
import com.dhu.fix.modules.audit.mapper.OperationLogMapper;
import com.dhu.fix.modules.audit.service.OperationLogQueryService;
import com.dhu.fix.modules.audit.util.SensitiveDataMasker;
import com.dhu.fix.modules.audit.vo.ActionPerformanceStatVO;
import com.dhu.fix.modules.audit.vo.OperationLogVO;
import com.dhu.fix.modules.audit.vo.PerformanceDashboardVO;
import com.dhu.fix.modules.audit.vo.PerformanceSummaryVO;
import com.dhu.fix.modules.audit.vo.PerformanceTrendPointVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class OperationLogQueryServiceImpl implements OperationLogQueryService {

    private static final Logger log = LoggerFactory.getLogger(OperationLogQueryServiceImpl.class);
    private static final Set<String> VALID_OUTCOMES = Set.of("SUCCESS", "FAILED", "ROLLED_BACK");
    private static final long DEFAULT_SLOW_THRESHOLD_MS = 500L;
    private static final int MAX_SLOW_LIST = 20;

    private final OperationLogMapper operationLogMapper;
    private final SensitiveDataMasker masker;

    public OperationLogQueryServiceImpl(OperationLogMapper operationLogMapper, SensitiveDataMasker masker) {
        this.operationLogMapper = operationLogMapper;
        this.masker = masker;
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
                : withDisplayNames(operationLogMapper.selectByQuery(safeQuery, pq.offset(), pq.size()));
        return PageResult.of(records, total, pq.page(), pq.size());
    }

    @Override
    public PerformanceDashboardVO getPerformanceDashboard(Instant startTime, Instant endTime, Long slowThresholdMs, Actor actor) {
        if (!RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            throw new BusinessException(403, "仅系统管理员可查看性能监控看板");
        }
        if (startTime != null && endTime != null && startTime.isAfter(endTime)) {
            throw new BusinessException(400, "开始时间不能晚于结束时间");
        }
        long threshold = slowThresholdMs == null ? DEFAULT_SLOW_THRESHOLD_MS : slowThresholdMs;
        if (threshold < 0) {
            throw new BusinessException(400, "慢操作阈值不能为负数");
        }

        PerformanceSummaryVO summary = operationLogMapper.selectPerformanceSummary(startTime, endTime, threshold);
        if (summary == null || summary.totalCount() == 0) {
            return new PerformanceDashboardVO(
                    threshold,
                    new PerformanceSummaryVO(0L, 0L, 0L, 0L, null, null, null, 0L),
                    List.of(),
                    List.of(),
                    List.of()
            );
        }

        List<ActionPerformanceStatVO> actionStats = operationLogMapper.selectActionPerformanceStats(startTime, endTime, threshold);
        List<PerformanceTrendPointVO> trends = operationLogMapper.selectPerformanceTrends(startTime, endTime, threshold);
        List<OperationLogVO> slowOps = withDisplayNames(
                operationLogMapper.selectSlowOperations(startTime, endTime, threshold, MAX_SLOW_LIST));
        return new PerformanceDashboardVO(threshold, summary, actionStats, trends, slowOps);
    }

    private List<OperationLogVO> withDisplayNames(List<OperationLogEntity> rows) {
        Map<NameKind, Set<Long>> ids = new EnumMap<>(NameKind.class);
        for (OperationLogEntity row : rows) {
            if (row.getActorUserId() != null && row.getActorUserId() > 0) {
                ids.computeIfAbsent(NameKind.ACCOUNT, kind -> new HashSet<>()).add(row.getActorUserId());
            }
            NameKind kind = NameKind.forTarget(row.getTargetType());
            Long id = toBusinessId(row.getTargetId());
            if (kind != null && id != null) {
                ids.computeIfAbsent(kind, ignored -> new HashSet<>()).add(id);
            }
        }
        Map<NameKind, Map<Long, String>> names = new EnumMap<>(NameKind.class);
        ids.forEach((kind, keys) -> names.put(kind, fetchDisplayNames(kind, keys)));
        return rows.stream().map(row -> {
            String actorName = row.getActorUserId() == null ? null
                    : names.getOrDefault(NameKind.ACCOUNT, Map.of()).get(row.getActorUserId());
            NameKind targetKind = NameKind.forTarget(row.getTargetType());
            Long targetId = toBusinessId(row.getTargetId());
            String targetName = targetKind == null || targetId == null
                    ? null : names.getOrDefault(targetKind, Map.of()).get(targetId);
            return OperationLogVO.from(row, actorName, targetName);
        }).toList();
    }

    private Map<Long, String> fetchDisplayNames(NameKind kind, Set<Long> ids) {
        Map<Long, String> names = new HashMap<>();
        try {
            for (OperationLogMapper.DisplayName entry : operationLogMapper.selectDisplayNames(kind.name(), ids)) {
                if (entry.name() != null && !entry.name().isBlank()) {
                    names.put(entry.id(), masker.scrubFallback(entry.name()));
                }
            }
        } catch (BadSqlGrammarException e) {
            if (e.getSQLException() == null || !"42S02".equals(e.getSQLException().getSQLState())) {
                throw e;
            }
            // Audit-only deployments can retain their history without the optional business directory.
            log.warn("Audit display-name source unavailable for kind={}", kind);
        }
        return names;
    }

    private static Long toBusinessId(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            long id = Long.parseLong(value);
            return id > 0 && Long.toString(id).equals(value) ? id : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private enum NameKind {
        ACCOUNT, WORKER, ORDER, MATERIAL, MATERIAL_CATEGORY, MATERIAL_REQUEST;

        static NameKind forTarget(String targetType) {
            if (targetType == null) {
                return null;
            }
            return switch (targetType) {
                case "SYS_USER", "SYS_USER_CAMPUS" -> ACCOUNT;
                case "WORKER_PROFILE", "WORKER_SKILL", "WORKER_AREA" -> WORKER;
                case "REPAIR_ORDER" -> ORDER;
                case "MATERIAL" -> MATERIAL;
                case "MATERIAL_CATEGORY" -> MATERIAL_CATEGORY;
                case "MATERIAL_REQUEST" -> MATERIAL_REQUEST;
                default -> null;
            };
        }
    }
}
