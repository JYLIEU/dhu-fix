package com.dhu.fix.modules.dispatch.mapper;

import com.dhu.fix.modules.dispatch.entity.DispatchConfig;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 调度策略配置读写。策略与权重可切换，版本号用于派单记录留痕。
 */
@Mapper
public interface DispatchConfigMapper {

    DispatchConfig selectCurrent();

    DispatchConfig selectById(@Param("id") long id);

    int updateStrategy(@Param("id") long id,
                       @Param("strategy") String strategy);

    int incrementVersion(@Param("id") long id);
}
