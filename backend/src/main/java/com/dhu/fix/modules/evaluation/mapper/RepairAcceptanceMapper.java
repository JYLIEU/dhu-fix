package com.dhu.fix.modules.evaluation.mapper;

import com.dhu.fix.modules.evaluation.entity.OrderAttachmentRow;
import com.dhu.fix.modules.evaluation.entity.RepairAcceptance;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface RepairAcceptanceMapper {

    int insert(RepairAcceptance entity);

    List<RepairAcceptance> selectByOrderIdOrderByRoundAsc(@Param("orderId") long orderId);

    List<OrderAttachmentRow> selectOrderAttachmentsByOrderId(@Param("orderId") long orderId);
}
