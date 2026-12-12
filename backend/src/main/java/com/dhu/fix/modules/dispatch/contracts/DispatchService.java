package com.dhu.fix.modules.dispatch.contracts;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.modules.dispatch.vo.ClaimableOrderView;
import com.dhu.fix.modules.dispatch.vo.DispatchRecordView;

import java.util.List;

/**
 * M2 对外提供的调度服务（总体方案 9.2 冻结签名）。
 * 所有分配类动作必须经由本接口进入，普通状态转换接口拒绝绕过调度事务。
 */
public interface DispatchService {

    List<WorkerCandidate> listCandidates(long categoryId, long locationId, Actor actor);

    DispatchResult autoAssign(long orderId, long expectedVersion, Actor actor);

    DispatchResult claim(long orderId, long expectedVersion, Actor actor);

    DispatchResult manualAssign(long orderId, long expectedVersion, long targetWorkerId, Actor actor);

    /**
     * 维修中管理员转派：先清空当前维修人员并释放容量，再按目标人员分配。
     */
    DispatchResult transfer(long orderId, long expectedVersion, long targetWorkerId, Actor actor);

    /**
     * 超时重派（M4 SLA 定时任务调用）。
     * commandId 为稳定命令标识，同一命令同一参数重复投递直接返回首次结果；
     * 同一命令标识携带不同工单或不同期望版本时拒绝（409），避免误重派（M2-E 契约）。
     */
    DispatchResult reassignExpired(long orderId, long expectedVersion, String commandId, Actor actor);

    /**
     * 返修重新派单（M4-01-D2 / M2-A）：仅返修（REWORK）状态可用。
     * 释放原维修人员容量后在同一事务内重新入队并立即分配，维修轮次沿用 REQUEST_REWORK 的递增结果。
     * commandId 语义与 {@link #reassignExpired} 一致。
     */
    DispatchResult redispatchAfterRework(long orderId, long expectedVersion, String commandId, Actor actor);

    /**
     * 抢单大厅：返回当前待派单工单，仅维修人员可见，不含报修人身份信息。
     */
    List<ClaimableOrderView> listClaimable(Actor actor);

    /**
     * 工单的派单评分明细，供详情页展示策略、候选规模与逐人得分。
     */
    List<DispatchRecordView> listRecords(long orderId, Actor actor);
}
