package com.dhu.fix.modules.workorder.mapper;

import com.dhu.fix.modules.workorder.entity.OrderAttachment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 工单附件关联。文件元数据与对象存储由 M1 负责，本表只维护业务归属。
 */
@Mapper
public interface OrderAttachmentMapper {

    int insert(OrderAttachment attachment);

    int countByOrderFileType(@Param("orderId") long orderId,
                             @Param("fileId") long fileId,
                             @Param("type") String type);

    List<OrderAttachment> selectByOrderId(@Param("orderId") long orderId);
}
