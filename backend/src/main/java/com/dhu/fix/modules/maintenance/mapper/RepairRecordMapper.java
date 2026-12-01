package com.dhu.fix.modules.maintenance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dhu.fix.modules.maintenance.entity.RepairRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface RepairRecordMapper extends BaseMapper<RepairRecord> {

    RepairRecord selectByOrderAndRound(@Param("orderId") long orderId, @Param("round") int round);

    RepairRecord selectByOrderAndRoundForUpdate(@Param("orderId") long orderId, @Param("round") int round);

    List<RepairRecord> selectByOrderId(long orderId);

    int updateProgress(@Param("record") RepairRecord record);

    int markFinished(@Param("id") long id, @Param("finishedAt") Instant finishedAt);
}
