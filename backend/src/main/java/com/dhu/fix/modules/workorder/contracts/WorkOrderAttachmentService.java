package com.dhu.fix.modules.workorder.contracts;

import com.dhu.fix.common.contract.Actor;

/**
 * M2 对外提供的工单附件关联接口（总体方案 9.2 冻结签名）。
 * M3 上传维修前后照片后调用本接口，把 fileId 绑定到当前维修轮次。
 */
public interface WorkOrderAttachmentService {

    void attach(long orderId, long fileId, int round, String type, Actor actor);
}
