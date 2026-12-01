package com.dhu.fix.modules.audit.mapper;

import com.dhu.fix.modules.audit.dto.OperationLogQuery;
import com.dhu.fix.modules.audit.entity.OperationLogEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OperationLogMapper {

    int insert(OperationLogEntity entity);

    long countByQuery(@Param("q") OperationLogQuery query);

    List<OperationLogEntity> selectByQuery(@Param("q") OperationLogQuery query,
                                           @Param("offset") int offset,
                                           @Param("limit") int limit);
}
