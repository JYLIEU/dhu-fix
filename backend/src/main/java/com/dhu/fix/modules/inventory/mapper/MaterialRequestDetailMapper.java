package com.dhu.fix.modules.inventory.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dhu.fix.modules.inventory.entity.MaterialRequestDetail;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface MaterialRequestDetailMapper extends BaseMapper<MaterialRequestDetail> {

    int batchInsert(@Param("list") List<MaterialRequestDetail> list);

    List<MaterialRequestDetail> selectByRequestForUpdate(long requestId);

    int updateIssued(@Param("id") long id,
                     @Param("issueUnitPrice") BigDecimal issueUnitPrice,
                     @Param("consumedQty") BigDecimal consumedQty);

    int updateReturned(@Param("id") long id,
                       @Param("newReturnedQty") BigDecimal newReturnedQty,
                       @Param("newConsumedQty") BigDecimal newConsumedQty,
                       @Param("expectedReturnedQty") BigDecimal expectedReturnedQty);

    long countUnsettledByOrderAndRound(@Param("orderId") long orderId,
                                       @Param("round") int round);

    BigDecimal sumNetCostByOrder(long orderId);
}
