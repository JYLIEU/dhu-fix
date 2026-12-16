package com.dhu.fix.modules.workorder.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.modules.workorder.dto.CreateOrderDTO;
import com.dhu.fix.modules.workorder.dto.UpdateOrderDTO;

/**
 * M2 内部工单命令服务：在线报修等仅由本模块控制器触发的写入。
 * 跨模块状态写入仍统一走 WorkOrderService.transition。
 */
public interface WorkOrderCommandService {

    /**
     * 在线报修。相同 (reporter_id, request_key) 重复提交返回已存在工单，不产生重复记录。
     */
    OrderSnapshot create(CreateOrderDTO dto, Actor actor);

    /**
     * 报修人补充编辑被退回（NEED_INFO）工单的内容，不改状态。
     * 保存与重新提交分开：编辑后仍需报修人另行调用 resubmit 进入重新审核。
     */
    OrderSnapshot updateOrder(long orderId, UpdateOrderDTO dto, Actor actor);
}
