package com.dhu.fix.modules.system.contracts;

import java.util.List;
import java.util.OptionalLong;

/**
 * M2 先锁工单，再调用容量方法。多人员操作按 workerId 升序调用容量方法，
 * 各次取得的档案锁一直持有到外层事务结束；调用方业务失败须回滚整个事务。
 * 技能、区域、在岗、容量及关联账号/角色的修改，也必须在事务内先锁同一 worker_profile，
 * 再修改关联数据；容量不得低于 active_count。用户角色修改涉及多个档案时同样按 ID 升序。
 * 禁止先锁账号/技能再反向锁档案。公共字典的启停由资格复验读取当前已提交状态。
 */
public interface WorkerDirectoryService {

    /** 历史身份映射，不判断在岗、启用状态或接收通知资格。 */
    OptionalLong findUserIdByWorkerId(long workerId);

    /** 候选是查询时快照；距离未知为 null，质量采用总体契约中性值，由 M2 补充评分。 */
    List<WorkerCandidate> findEligible(long categoryId, long locationId);

    /**
     * 查询某维修人员当前是否还能承接工单（在岗且容量未满）。
     * 抢单大厅用于在列表阶段排除该工人必然抢失败的工单；只读查询，不锁档案。
     */
    boolean canAcceptMore(long workerId);

    /** 必须已有事务。锁档案后复验资格，成功增加一个负载，否则返回 false。 */
    boolean lockAndReserve(long workerId, long categoryId, long locationId);

    /**
     * 必须已有事务。不存在或负载为零抛出 409。
     * 本方法防负数，工单级防重复释放由 M2 在工单锁和状态转换事务中保证。
     */
    void release(long workerId);
}
