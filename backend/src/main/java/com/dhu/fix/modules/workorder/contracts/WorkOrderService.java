package com.dhu.fix.modules.workorder.contracts;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.TransitionCommand;

/**
 * M2 对外提供的工单状态服务（总体方案 9.2 冻结签名）。
 * M3 的接单、拒单、完成维修必须通过本接口执行，不得直接更新 repair_order。
 * 该接口由 M2 实现；未接入时 M3 的对应用户操作返回 503，而不是绕过状态机。
 */
public interface WorkOrderService {

    OrderSnapshot transition(TransitionCommand cmd, Actor actor);
}
