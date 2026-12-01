package com.dhu.fix.modules.maintenance.contracts;

import com.dhu.fix.common.contract.Actor;

import java.util.List;

/**
 * M3 向 M2/M4 提供的维修只读查询（总体方案 9.2）。
 */
public interface MaintenanceQueryService {

    /**
     * 指定工单轮次是否已没有未结算领用。
     * 不存在维修记录时视为已结算。
     */
    boolean isSettled(long orderId, int round);

    /**
     * 查询工单全部维修轮次记录，调用方需具备工单可见权限。
     */
    List<RepairRecordView> listRecords(long orderId, Actor actor);
}
