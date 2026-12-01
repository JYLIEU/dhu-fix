package com.dhu.fix.modules.inventory.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dhu.fix.modules.inventory.entity.MaterialRequest;
import com.dhu.fix.modules.inventory.vo.MaterialRequestView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface MaterialRequestMapper extends BaseMapper<MaterialRequest> {

    MaterialRequest selectByIdForUpdate(long id);

    int updateReview(@Param("id") long id,
                     @Param("status") String status,
                     @Param("approverId") Long approverId,
                     @Param("approvedAt") Instant approvedAt);

    int markIssued(@Param("id") long id, @Param("issuedAt") Instant issuedAt);

    MaterialRequestView selectViewById(long id);

    List<MaterialRequestView> selectPageView(@Param("requesterId") Long requesterId,
                                             @Param("status") String status,
                                             @Param("repairRecordId") Long repairRecordId,
                                             @Param("orderId") Long orderId,
                                             @Param("offset") int offset,
                                             @Param("size") int size);

    long countView(@Param("requesterId") Long requesterId,
                   @Param("status") String status,
                   @Param("repairRecordId") Long repairRecordId,
                   @Param("orderId") Long orderId);
}
