package com.dhu.fix.modules.maintenance.mapper;

import com.dhu.fix.modules.maintenance.vo.MaintenanceTaskView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 维修工作台只读投影。
 * 仅 SELECT；工单主状态写入仍由 M2 的 WorkOrderService 执行。
 */
@Mapper
public interface MaintenanceTaskMapper {

    List<MaintenanceTaskView> selectWorkerTasks(@Param("userId") long userId,
                                                @Param("status") String status,
                                                @Param("offset") int offset,
                                                @Param("size") int size);

    long countWorkerTasks(@Param("userId") long userId,
                          @Param("status") String status);

    MaintenanceTaskView selectByOrderId(long orderId);

    /**
     * 锁定工单行（SELECT ... FOR UPDATE），遵循“工单 → 维修记录/领用单 → 物料”的锁顺序。
     */
    MaintenanceTaskView selectByOrderIdForUpdate(long orderId);

    /**
     * 当前登录用户对应的维修人员档案 ID（worker_profile.id）；非维修人员返回 null。
     * 仅只读查询 M1 档案，不修改维修人员数据。
     */
    Long selectWorkerIdByUserId(long userId);
}
