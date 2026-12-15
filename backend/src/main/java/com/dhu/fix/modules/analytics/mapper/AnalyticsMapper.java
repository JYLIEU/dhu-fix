package com.dhu.fix.modules.analytics.mapper;

import com.dhu.fix.modules.analytics.dto.StatisticsQuery;
import com.dhu.fix.modules.analytics.vo.DispatchRateRawVO;
import com.dhu.fix.modules.analytics.vo.FaultCategoryStatVO;
import com.dhu.fix.modules.analytics.vo.MaterialCostStatVO;
import com.dhu.fix.modules.analytics.vo.OrderStatusStatVO;
import com.dhu.fix.modules.analytics.vo.OverviewBaseRawVO;
import com.dhu.fix.modules.analytics.vo.PhaseDurationSlaRawVO;
import com.dhu.fix.modules.analytics.vo.SlaPhaseCounts;
import com.dhu.fix.modules.analytics.vo.TrendPointVO;
import com.dhu.fix.modules.analytics.vo.WorkerEfficiencyVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface AnalyticsMapper {

    OverviewBaseRawVO selectOrderQualityOverview(@Param("query") StatisticsQuery query);

    List<FaultCategoryStatVO> selectFaultCategoryDistribution(@Param("query") StatisticsQuery query);

    List<OrderStatusStatVO> selectOrderStatusDistribution(@Param("query") StatisticsQuery query);

    DispatchRateRawVO selectAutoDispatchSuccessRate(@Param("query") StatisticsQuery query);

    PhaseDurationSlaRawVO selectAcceptDurationAndSla(@Param("query") StatisticsQuery query);

    PhaseDurationSlaRawVO selectRepairDurationAndSla(@Param("query") StatisticsQuery query);

    SlaPhaseCounts selectClosedSlaPhaseCounts(@Param("query") StatisticsQuery query);

    BigDecimal selectNetMaterialCost(@Param("query") StatisticsQuery query);

    List<TrendPointVO> selectOrderTrends(@Param("query") StatisticsQuery query);

    List<WorkerEfficiencyVO> selectWorkerEfficiency(@Param("query") StatisticsQuery query);

    List<MaterialCostStatVO> selectMaterialCostStats(@Param("query") StatisticsQuery query);
}
