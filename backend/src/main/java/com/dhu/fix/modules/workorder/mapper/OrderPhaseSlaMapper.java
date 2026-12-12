package com.dhu.fix.modules.workorder.mapper;

import com.dhu.fix.modules.workorder.entity.OrderPhaseSla;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

/**
 * 工单阶段 SLA 快照读写（M2-D）。
 */
@Mapper
public interface OrderPhaseSlaMapper {

    int insert(OrderPhaseSla snapshot);

    /** 关闭该工单当前仍开启的阶段快照（阶段切换/终态时调用），返回受影响行数。 */
    int closeOpenPhase(@Param("orderId") long orderId, @Param("endedAt") Instant endedAt);

    List<OrderPhaseSla> selectByOrderId(@Param("orderId") long orderId);
}
