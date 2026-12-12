package com.dhu.fix.modules.workorder.mapper;

import com.dhu.fix.modules.workorder.entity.OrderFlow;
import com.dhu.fix.modules.workorder.vo.OrderFlowView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

/**
 * 工单流转记录。Append-Only；id 单调递增并作为 M4 补扫游标（M2-B 契约）。
 */
@Mapper
public interface OrderFlowMapper {

    int insert(OrderFlow flow);

    long countByOrderId(@Param("orderId") long orderId);

    List<OrderFlowView> selectByOrderId(@Param("orderId") long orderId,
                                        @Param("offset") int offset,
                                        @Param("size") int size);

    /** 严格早于给定时间的最大 flow.id；无记录返回 0。 */
    Long findFlowIdWatermarkSince(@Param("since") Instant since);

    /** 按 id 游标顺序批量拉取，供停机补扫重建通知。 */
    List<OrderFlowView> listFlowsAfter(@Param("scanFrom") long scanFrom,
                                       @Param("limit") int limit);

    /** 历史校区回填：按工单补齐流转记录的 campus_id（仅空值行）。 */
    int updateCampusIdByOrderIdIfNull(@Param("orderId") long orderId, @Param("campusId") long campusId);
}
