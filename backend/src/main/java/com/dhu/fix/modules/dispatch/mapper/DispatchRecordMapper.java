package com.dhu.fix.modules.dispatch.mapper;

import com.dhu.fix.modules.dispatch.entity.DispatchRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 派单记录读写，用于调度策略对比实验与排障。
 */
@Mapper
public interface DispatchRecordMapper {

    int insert(DispatchRecord record);

    List<DispatchRecord> selectByOrderId(@Param("orderId") long orderId);
}
