package com.dhu.fix.modules.workorder.contracts;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.modules.workorder.dto.OrderQuery;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.workorder.vo.OrderAttachmentView;
import com.dhu.fix.modules.workorder.vo.OrderDuplicateView;
import com.dhu.fix.modules.workorder.vo.OrderFlowView;
import com.dhu.fix.modules.workorder.vo.OrderView;

import java.util.List;

/**
 * M2 对外提供的工单只读查询服务（总体方案 9.2 冻结签名）。
 * 所有查询都在服务层按角色收敛数据范围，不依赖客户端传入的归属字段。
 */
public interface WorkOrderQueryService {

    /**
     * 查询本人或授权范围内的工单快照；不存在或无权访问统一按 404 处理，避免泄漏资源存在性。
     */
    OrderSnapshot requireVisible(long orderId, Actor actor);

    PageResult<OrderView> listOrders(OrderQuery query, Integer page, Integer size, Actor actor);

    OrderView getDetail(long orderId, Actor actor);

    PageResult<OrderFlowView> listFlows(long orderId, Integer page, Integer size, Actor actor);

    /**
     * 查询工单附件列表，可见性与工单详情一致；无权访问按 404 处理。
     */
    List<OrderAttachmentView> listAttachments(long orderId, Actor actor);

    /**
     * 在同类别、同位置的未终结工单中查找相似标题，返回公开字段和相似度。
     */
    List<OrderDuplicateView> findDuplicates(String title, long categoryId, long locationId, Actor actor);
}
