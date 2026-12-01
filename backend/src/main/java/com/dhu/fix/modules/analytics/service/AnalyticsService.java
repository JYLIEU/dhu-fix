package com.dhu.fix.modules.analytics.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.analytics.vo.MaterialCostStatVO;
import com.dhu.fix.modules.analytics.vo.OverviewStatisticsVO;
import com.dhu.fix.modules.analytics.vo.TrendPointVO;
import com.dhu.fix.modules.analytics.vo.WorkerEfficiencyVO;

import java.time.LocalDate;
import java.util.List;

public interface AnalyticsService {

    OverviewStatisticsVO getOverview(LocalDate startDate, LocalDate endDate, Long campusId, Actor actor);

    List<TrendPointVO> getTrends(LocalDate startDate, LocalDate endDate, Long campusId, String granularity, Actor actor);

    List<WorkerEfficiencyVO> getWorkerEfficiency(LocalDate startDate, LocalDate endDate, Long campusId, Actor actor);

    List<MaterialCostStatVO> getMaterialCosts(LocalDate startDate, LocalDate endDate, Long campusId, Actor actor);

    String exportOverviewCsv(LocalDate startDate, LocalDate endDate, Long campusId, Actor actor);
}
