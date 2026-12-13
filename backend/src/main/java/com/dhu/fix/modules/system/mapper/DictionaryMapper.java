package com.dhu.fix.modules.system.mapper;

import com.dhu.fix.modules.system.entity.CampusLocation;
import com.dhu.fix.modules.system.entity.FaultCategory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DictionaryMapper {

    CampusLocation findLocationNode(@Param("id") long id);

    CampusLocation findValidLocation(@Param("id") long id);

    FaultCategory findActiveCategory(@Param("id") long id);
}
