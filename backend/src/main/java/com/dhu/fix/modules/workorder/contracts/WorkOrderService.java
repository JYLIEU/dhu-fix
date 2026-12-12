package com.dhu.fix.modules.workorder.contracts;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.TransitionCommand;

/**
 * M2 对外提供的工单状态服务（总体方案 9.2 冻结签名）。
 * M3 的接单、拒单、完成维修与 M4 的验收、返修必须通过本接口执行，不得直接更新 repair_order。
 * 未接入时调用方返回 503，而不是绕过状态机。
 */
public interface WorkOrderService {

    /**
     * 统一状态转换：状态合法性、版本校验、流转记录与容量释放在同一事务内完成。
     */
    OrderSnapshot transition(TransitionCommand cmd, Actor actor);

    /**
     * 在调用方已有事务中锁定工单行并校验版本、角色与归属，之后由子模块执行自己的写入。
     * 必须在事务内调用；锁顺序恒为「工单 → 维修人员档案 → 维修记录/领用单 → 物料」。
     */
    OrderSnapshot lockForBusiness(long orderId, Actor actor);
}
