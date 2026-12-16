package com.dhu.fix.modules.analytics.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.analytics.dto.StatisticsQuery;
import com.dhu.fix.modules.analytics.mapper.AnalyticsMapper;
import com.dhu.fix.modules.analytics.service.AnalyticsService;
import com.dhu.fix.modules.analytics.util.CsvFormulaSanitizer;
import com.dhu.fix.modules.analytics.vo.CampusOptionVO;
import com.dhu.fix.modules.analytics.vo.DispatchRateRawVO;
import com.dhu.fix.modules.analytics.vo.FaultCategoryStatVO;
import com.dhu.fix.modules.analytics.vo.MaterialCostStatVO;
import com.dhu.fix.modules.analytics.vo.OrderStatusStatVO;
import com.dhu.fix.modules.analytics.vo.OverviewBaseRawVO;
import com.dhu.fix.modules.analytics.vo.OverviewStatisticsVO;
import com.dhu.fix.modules.analytics.vo.PhaseDurationSlaRawVO;
import com.dhu.fix.modules.analytics.vo.SlaPhaseCounts;
import com.dhu.fix.modules.analytics.vo.TrendPointVO;
import com.dhu.fix.modules.analytics.vo.WorkerEfficiencyVO;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.system.dto.CatalogModels.Item;
import com.dhu.fix.modules.system.service.DictionaryCatalogService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

@Service
public class AnalyticsServiceImpl implements AnalyticsService {

    private static final ZoneId SHANGHAI_ZONE = ZoneId.of("Asia/Shanghai");

    private final AnalyticsMapper analyticsMapper;
    private final ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider;
    private final DictionaryCatalogService dictionaryCatalogService;
    private final Clock clock;

    public AnalyticsServiceImpl(AnalyticsMapper analyticsMapper,
                                ObjectProvider<IdentityDirectoryGateway> directoryGatewayProvider,
                                DictionaryCatalogService dictionaryCatalogService,
                                Clock clock) {
        this.analyticsMapper = analyticsMapper;
        this.directoryGatewayProvider = directoryGatewayProvider;
        this.dictionaryCatalogService = dictionaryCatalogService;
        this.clock = clock;
    }

    @Override
    public List<CampusOptionVO> listCampusOptions(Actor actor) {
        RoleGuard.requireAdmin(actor);
        boolean allCampusAccess = RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN);
        List<Long> allowedCampusIds = allCampusAccess ? List.of() : listGrantedCampusIds(actor);
        if (!allCampusAccess && allowedCampusIds.isEmpty()) {
            return List.of();
        }

        List<CampusOptionVO> options = new ArrayList<>();
        int page = 1;
        int size = 100;
        while (true) {
            PageResult<Item> result = dictionaryCatalogService.list("locations", null, "ENABLED", null, page, size);
            for (Item item : result.records()) {
                if (item.parentId() == null && Integer.valueOf(1).equals(item.level())
                        && (allCampusAccess || allowedCampusIds.contains(item.id()))) {
                    options.add(new CampusOptionVO(item.id(), item.name()));
                }
            }
            if ((long) page * size >= result.total() || result.records().isEmpty()) {
                return options;
            }
            page++;
        }
    }

    @Override
    public OverviewStatisticsVO getOverview(LocalDate startDate, LocalDate endDate, Long campusId, Long categoryId, Actor actor) {
        StatisticsQuery query = buildScopeQuery(startDate, endDate, campusId, categoryId, "DAY", actor);
        if (isFailClosedEmptyScope(query)) {
            return emptyOverview();
        }
        OverviewBaseRawVO base = analyticsMapper.selectOrderQualityOverview(query);
        if (base == null || base.totalOrders() == 0) {
            return emptyOverview();
        }
        DispatchRateRawVO dispatch = analyticsMapper.selectAutoDispatchSuccessRate(query);
        PhaseDurationSlaRawVO acceptSla = analyticsMapper.selectAcceptDurationAndSla(query);
        PhaseDurationSlaRawVO repairSla = analyticsMapper.selectRepairDurationAndSla(query);
        SlaPhaseCounts closedSla = analyticsMapper.selectClosedSlaPhaseCounts(query);
        BigDecimal netCost = analyticsMapper.selectNetMaterialCost(query);
        List<FaultCategoryStatVO> rawCategories = analyticsMapper.selectFaultCategoryDistribution(query);
        List<OrderStatusStatVO> rawStatuses = analyticsMapper.selectOrderStatusDistribution(query);

        List<FaultCategoryStatVO> categories = rawCategories.stream()
                .map(c -> new FaultCategoryStatVO(
                        c.categoryId(),
                        c.categoryName(),
                        c.orderCount(),
                        percent(c.orderCount(), base.totalOrders())
                ))
                .toList();

        List<OrderStatusStatVO> statuses = rawStatuses.stream()
                .map(s -> new OrderStatusStatVO(
                        s.status(),
                        s.orderCount(),
                        percent(s.orderCount(), base.totalOrders())
                ))
                .toList();

        long evaluatedSlaPhases = closedSla.evaluatedCount();
        long compliantSlaPhases = closedSla.compliantCount();
        // A finished phase may have a historical snapshot, a duration sample, or both.
        long finishedSlaPhases = evaluatedSlaPhases + phasesWithoutSnapshot(acceptSla) + phasesWithoutSnapshot(repairSla);

        return new OverviewStatisticsVO(
                base.totalOrders(),
                base.completedOrders(),
                base.validOrders(),
                percent(base.completedOrders(), base.validOrders()),
                dispatch == null ? null : percent(dispatch.successRequests(), dispatch.totalRequests()),
                toMinutes(acceptSla == null ? null : acceptSla.avgDurationSeconds()),
                toMinutes(repairSla == null ? null : repairSla.avgDurationSeconds()),
                percent(compliantSlaPhases, evaluatedSlaPhases),
                evaluatedSlaPhases,
                finishedSlaPhases,
                percent(base.reworkOrderCount(), base.acceptedOrderCount()),
                base.avgSatisfactionStar(),
                base.evaluationCount(),
                netCost == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : netCost.setScale(2, RoundingMode.HALF_UP),
                categories,
                base.pendingOrders(),
                base.processingOrders(),
                base.toAcceptOrders(),
                base.reworkOrders(),
                base.cancelledOrders(),
                base.rejectedOrders(),
                statuses
        );
    }

    @Override
    public List<TrendPointVO> getTrends(LocalDate startDate, LocalDate endDate, Long campusId, Long categoryId, String granularity, Actor actor) {
        String normalizedGranularity = normalizeGranularity(granularity);
        StatisticsQuery query = buildScopeQuery(startDate, endDate, campusId, categoryId, normalizedGranularity, actor);
        if (isFailClosedEmptyScope(query)) {
            return List.of();
        }
        return analyticsMapper.selectOrderTrends(query).stream()
                .map(p -> new TrendPointVO(
                        p.timeBucket(),
                        p.totalCount(),
                        p.validCount(),
                        p.completedCount(),
                        percent(p.completedCount(), p.validCount())
                ))
                .toList();
    }

    @Override
    public List<WorkerEfficiencyVO> getWorkerEfficiency(LocalDate startDate, LocalDate endDate, Long campusId, Long categoryId, Actor actor) {
        StatisticsQuery query = buildScopeQuery(startDate, endDate, campusId, categoryId, "DAY", actor);
        if (isFailClosedEmptyScope(query)) {
            return List.of();
        }
        return analyticsMapper.selectWorkerEfficiency(query);
    }

    @Override
    public List<MaterialCostStatVO> getMaterialCosts(LocalDate startDate, LocalDate endDate, Long campusId, Long categoryId, Actor actor) {
        StatisticsQuery query = buildScopeQuery(startDate, endDate, campusId, categoryId, "DAY", actor);
        if (isFailClosedEmptyScope(query)) {
            return List.of();
        }
        return analyticsMapper.selectMaterialCostStats(query);
    }

    @Override
    public String exportOverviewCsv(LocalDate startDate, LocalDate endDate, Long campusId, Long categoryId, Actor actor) {
        OverviewStatisticsVO overview = getOverview(startDate, endDate, campusId, categoryId, actor);
        List<WorkerEfficiencyVO> workers = getWorkerEfficiency(startDate, endDate, campusId, categoryId, actor);
        List<MaterialCostStatVO> materials = getMaterialCosts(startDate, endDate, campusId, categoryId, actor);

        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("指标名称,指标值\n");
        appendCsvRow(sb, "报修总量", String.valueOf(overview.totalOrders()));
        appendCsvRow(sb, "待处理工单数", String.valueOf(overview.pendingOrders()));
        appendCsvRow(sb, "维修中工单数", String.valueOf(overview.processingOrders()));
        appendCsvRow(sb, "待验收工单数", String.valueOf(overview.toAcceptOrders()));
        appendCsvRow(sb, "待返修协调工单数", String.valueOf(overview.reworkOrders()));
        appendCsvRow(sb, "已完成工单数", String.valueOf(overview.completedOrders()));
        appendCsvRow(sb, "已撤销工单数", String.valueOf(overview.cancelledOrders()));
        appendCsvRow(sb, "已驳回工单数", String.valueOf(overview.rejectedOrders()));
        appendCsvRow(sb, "完成率(%)", formatDecimal(overview.completionRate()));
        appendCsvRow(sb, "自动派单成功率(%)", formatDecimal(overview.autoDispatchSuccessRate()));
        appendCsvRow(sb, "平均接单耗时(分钟)", formatDouble(overview.avgAcceptMinutes()));
        appendCsvRow(sb, "平均维修耗时(分钟)", formatDouble(overview.avgRepairMinutes()));
        appendCsvRow(sb, "服务时限达标率(%)", formatDecimal(overview.slaComplianceRate()));
        appendCsvRow(sb, "返修率(%)", formatDecimal(overview.reworkRate()));
        appendCsvRow(sb, "平均满意度(星)", formatDouble(overview.avgSatisfactionStar()));
        appendCsvRow(sb, "评价样本数", String.valueOf(overview.evaluationCount()));
        appendCsvRow(sb, "材料净成本(元)", formatDecimal(overview.totalMaterialCost()));

        if (!overview.statusDistribution().isEmpty()) {
            sb.append("\n工单状态,工单数,占比(%)\n");
            for (OrderStatusStatVO st : overview.statusDistribution()) {
                sb.append(CsvFormulaSanitizer.escapeCell(st.status())).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(String.valueOf(st.orderCount()))).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(formatDecimal(st.ratioPercent()))).append('\n');
            }
        }
        if (!overview.faultCategoryDistribution().isEmpty()) {
            sb.append("\n故障分类,工单数,占比(%)\n");
            for (FaultCategoryStatVO cat : overview.faultCategoryDistribution()) {
                sb.append(CsvFormulaSanitizer.escapeCell(cat.categoryName())).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(String.valueOf(cat.orderCount()))).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(formatDecimal(cat.ratioPercent()))).append('\n');
            }
        }
        if (!workers.isEmpty()) {
            sb.append("\n维修档案ID,完工轮次,平均接单(分),平均维修(分),返修率(%),满意度(星)\n");
            for (WorkerEfficiencyVO w : workers) {
                sb.append(CsvFormulaSanitizer.escapeCell(String.valueOf(w.workerId()))).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(String.valueOf(w.finishedRoundCount()))).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(formatDouble(w.avgAcceptMinutes()))).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(formatDouble(w.avgRepairMinutes()))).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(formatDecimal(w.reworkRate()))).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(formatDouble(w.avgSatisfactionStar()))).append('\n');
            }
        }
        if (!materials.isEmpty()) {
            sb.append("\n物料编码,物料名称,单位,净消耗量,净成本(元)\n");
            for (MaterialCostStatVO m : materials) {
                sb.append(CsvFormulaSanitizer.escapeCell(m.sku())).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(m.materialName())).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(m.unit())).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(formatDecimal(m.netQuantity()))).append(',')
                        .append(CsvFormulaSanitizer.escapeCell(formatDecimal(m.netCost()))).append('\n');
            }
        }
        return sb.toString();
    }

    private StatisticsQuery buildScopeQuery(LocalDate startDate, LocalDate endDate, Long campusId, Long categoryId, String granularity, Actor actor) {
        RoleGuard.requireAdmin(actor);
        LocalDate effectiveEnd = endDate != null ? endDate : LocalDate.now(clock.withZone(SHANGHAI_ZONE));
        LocalDate effectiveStart = startDate != null ? startDate : effectiveEnd.minusDays(29);
        if (effectiveStart.isAfter(effectiveEnd)) {
            throw new BusinessException(400, "开始日期不能晚于结束日期");
        }
        Instant startUtc = effectiveStart.atStartOfDay(SHANGHAI_ZONE).toInstant();
        Instant endUtc = effectiveEnd.plusDays(1).atStartOfDay(SHANGHAI_ZONE).toInstant();

        boolean allCampusAccess = RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN);
        List<Long> allowedCampusIds = List.of();
        if (!allCampusAccess) {
            allowedCampusIds = listGrantedCampusIds(actor);
            if (campusId != null && !allowedCampusIds.contains(campusId)) {
                throw new BusinessException(403, "无权查询非管辖校区统计数据");
            }
        }
        return new StatisticsQuery(startUtc, endUtc, campusId, categoryId, granularity, allCampusAccess, allowedCampusIds);
    }

    private List<Long> listGrantedCampusIds(Actor actor) {
        IdentityDirectoryGateway directory = directoryGatewayProvider.getIfAvailable();
        List<Long> ids = directory == null ? null : directory.listCampusIds(actor.userId());
        return ids == null ? List.of() : ids;
    }

    private boolean isFailClosedEmptyScope(StatisticsQuery query) {
        return !query.allCampusAccess()
                && (query.allowedCampusIds() == null || query.allowedCampusIds().isEmpty());
    }

    private OverviewStatisticsVO emptyOverview() {
        return new OverviewStatisticsVO(
                0L, 0L, 0L,
                null, null, null, null, null, 0L, 0L, null, null,
                0L,
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                List.of(),
                0L, 0L, 0L, 0L, 0L, 0L,
                List.of()
        );
    }

    private String normalizeGranularity(String granularity) {
        if (granularity == null || granularity.isBlank()) {
            return "DAY";
        }
        return switch (granularity.toUpperCase()) {
            case "DAY", "WEEK", "MONTH" -> granularity.toUpperCase();
            default -> throw new BusinessException(400, "不支持的时间粒度：" + granularity);
        };
    }

    private BigDecimal percent(long numerator, long denominator) {
        if (denominator <= 0) {
            return null;
        }
        return BigDecimal.valueOf(numerator)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }

    private Double toMinutes(Double seconds) {
        if (seconds == null) {
            return null;
        }
        return BigDecimal.valueOf(seconds / 60.0)
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();
    }

    private long phasesWithoutSnapshot(PhaseDurationSlaRawVO phase) {
        return phase == null ? 0 : phase.finishedPhaseCount() - phase.slaEvaluatedCount();
    }

    private void appendCsvRow(StringBuilder sb, String label, String value) {
        sb.append(CsvFormulaSanitizer.escapeCell(label))
                .append(',')
                .append(CsvFormulaSanitizer.escapeCell(value))
                .append('\n');
    }

    private String formatDecimal(BigDecimal val) {
        return val == null ? "" : val.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private String formatDouble(Double val) {
        return val == null ? "" : BigDecimal.valueOf(val).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
