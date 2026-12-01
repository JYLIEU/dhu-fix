package com.dhu.fix.modules.sla.mapper;

import com.dhu.fix.modules.sla.entity.SlaRule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface SlaRuleMapper {

    SlaRule selectLatestEnabledByPriority(@Param("priority") String priority);

    Integer selectMaxVersionForUpdate(@Param("priority") String priority);

    int disableAllByPriority(@Param("priority") String priority, @Param("now") Instant now);

    int insert(SlaRule rule);

    List<SlaRule> selectList(@Param("priority") String priority, @Param("enabledOnly") Boolean enabledOnly);
}
