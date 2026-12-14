package com.dhu.fix.modules.analytics.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.analytics.vo.CampusOptionVO;
import com.dhu.fix.modules.analytics.vo.MaterialCostStatVO;
import com.dhu.fix.modules.analytics.vo.OverviewStatisticsVO;
import com.dhu.fix.modules.analytics.vo.TrendPointVO;
import com.dhu.fix.modules.analytics.vo.WorkerEfficiencyVO;

import java.time.LocalDate;
import java.util.List;

public interface AnalyticsService {

    List<CampusOptionVO> listCampusOptions(Actor actor);

    default OverviewStatisticsVO getOverview(LocalDate startDate, LocalDate endDate, Long campusId, Actor actor) {
        return getOverview(startDate, endDate, campusId, null, actor);
    }

    OverviewStatisticsVO getOverview(LocalDate startDate, LocalDate endDate, Long campusId, Long categoryId, Actor actor);

    default List<TrendPointVO> getTrends(LocalDate startDate, LocalDate endDate, Long campusId, String granularity, Actor actor) {
        return getTrends(startDate, endDate, campusId, null, granularity, actor);
    }

    List<TrendPointVO> getTrends(LocalDate startDate, LocalDate endDate, Long campusId, Long categoryId, String granularity, Actor actor);

    default List<WorkerEfficiencyVO> getWorkerEfficiency(LocalDate startDate, LocalDate endDate, Long campusId, Actor actor) {
        return getWorkerEfficiency(startDate, endDate, campusId, null, actor);
    }

    List<WorkerEfficiencyVO> getWorkerEfficiency(LocalDate startDate, LocalDate endDate, Long campusId, Long categoryId, Actor actor);

    default List<MaterialCostStatVO> getMaterialCosts(LocalDate startDate, LocalDate endDate, Long campusId, Actor actor) {
        return getMaterialCosts(startDate, endDate, campusId, null, actor);
    }

    List<MaterialCostStatVO> getMaterialCosts(LocalDate startDate, LocalDate endDate, Long campusId, Long categoryId, Actor actor);

    default String exportOverviewCsv(LocalDate startDate, LocalDate endDate, Long campusId, Actor actor) {
        return exportOverviewCsv(startDate, endDate, campusId, null, actor);
    }

    String exportOverviewCsv(LocalDate startDate, LocalDate endDate, Long campusId, Long categoryId, Actor actor);
}
