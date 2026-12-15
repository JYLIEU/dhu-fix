package com.dhu.fix.modules.analytics;

import com.dhu.fix.modules.analytics.dto.StatisticsQuery;
import com.dhu.fix.modules.analytics.mapper.AnalyticsMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AnalyticsAcceptPairingTest {
    @Test
    void overviewAndWorkerMapperUseSameVersionOrderedPairAndKeepScopedFilters() throws Exception {
        Configuration config = new Configuration();
        String resource = "mapper/analytics/AnalyticsMapper.xml";
        try (var input = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
        }
        StatisticsQuery query = new StatisticsQuery(Instant.EPOCH, Instant.EPOCH.plusSeconds(86400),
                null, 4L, "DAY", false, List.of(7L));
        String prefix = AnalyticsMapper.class.getName() + ".";
        for (String statement : List.of("selectAcceptDurationAndSla", "selectWorkerEfficiency")) {
            String sql = config.getMappedStatement(prefix + statement).getBoundSql(Map.of("query", query))
                    .getSql().replaceAll("\\s+", " ");
            assertThat(sql)
                    .contains("s.version < a.version", "s.occurred_at <= a.occurred_at",
                            "PARTITION BY a.order_id, a.repair_round",
                            "ORDER BY a.version, a.id, s.version DESC, s.id DESC",
                            "pair.pair_number = 1", "o.category_id = ?", "o.campus_id IN")
                    .doesNotContain("MAX(f_assign.occurred_at)");
        }
        String overview = config.getMappedStatement(prefix + "selectAcceptDurationAndSla")
                .getBoundSql(Map.of("query", query)).getSql();
        assertThat(overview).contains("ops.phase_ended_at = accept_phase.accept_at");
    }
}
