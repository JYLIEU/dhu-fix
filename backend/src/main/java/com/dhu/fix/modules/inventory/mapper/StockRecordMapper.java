package com.dhu.fix.modules.inventory.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dhu.fix.modules.inventory.entity.StockRecord;
import com.dhu.fix.modules.inventory.vo.StockRecordView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface StockRecordMapper extends BaseMapper<StockRecord> {

    int insertRecord(StockRecord record);

    StockRecord selectByOperationKey(@Param("operationKey") String operationKey);

    long countByCondition(@Param("materialId") Long materialId,
                          @Param("movementType") String movementType,
                          @Param("from") Instant from,
                          @Param("to") Instant to);

    List<StockRecordView> selectPageByCondition(@Param("materialId") Long materialId,
                                                @Param("movementType") String movementType,
                                                @Param("from") Instant from,
                                                @Param("to") Instant to,
                                                @Param("offset") int offset,
                                                @Param("size") int size);
}
