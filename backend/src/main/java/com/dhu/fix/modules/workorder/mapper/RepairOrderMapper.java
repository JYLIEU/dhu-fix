package com.dhu.fix.modules.workorder.mapper;

import com.dhu.fix.modules.workorder.dto.OrderQuery;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import com.dhu.fix.modules.workorder.vo.OrderView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

/**
 * 工单主表读写。所有状态写入都必须带 version 条件并校验影响行数。
 */
@Mapper
public interface RepairOrderMapper {

    int insert(RepairOrder order);

    RepairOrder selectById(@Param("id") long id);

    /** 业务行锁：SELECT ... FOR UPDATE，锁顺序中恒为第一位。 */
    RepairOrder selectByIdForUpdate(@Param("id") long id);

    RepairOrder selectByReporterAndRequestKey(@Param("reporterId") long reporterId,
                                              @Param("requestKey") String requestKey);

    /**
     * 条件更新主状态：仅当 version 匹配且状态未被他人改动时生效。
     *
     * @return 影响行数，必须为 1，否则调用方回滚并返回 409
     */
    int updateStatus(@Param("id") long id,
                     @Param("expectedVersion") long expectedVersion,
                     @Param("status") String status,
                     @Param("workerId") Long workerId,
                     @Param("repairRound") int repairRound,
                     @Param("slaRuleVersion") Long slaRuleVersion,
                     @Param("phaseStartedAt") Instant phaseStartedAt,
                     @Param("deadline") Instant deadline,
                     @Param("consecutiveTimeoutReassigns") int consecutiveTimeoutReassigns,
                     @Param("reviewReason") String reviewReason,
                     @Param("cancelReason") String cancelReason,
                     @Param("completedAt") Instant completedAt,
                     @Param("updatedAt") Instant updatedAt);

    /**
     * 报修人补充编辑工单内容（标题/描述/类别/位置/优先级），不改状态。
     * 位置变更后校区由服务层重算传入；version 不匹配返回 0 行，调用方回滚并返回 409。
     *
     * @return 影响行数，必须为 1，否则调用方回滚并返回 409
     */
    int updateContent(@Param("id") long id,
                      @Param("expectedVersion") long expectedVersion,
                      @Param("categoryId") long categoryId,
                      @Param("locationId") long locationId,
                      @Param("campusId") Long campusId,
                      @Param("title") String title,
                      @Param("description") String description,
                      @Param("priority") String priority,
                      @Param("updatedAt") Instant updatedAt);

    /** 审核/补充/驳回等只改非状态字段的场景（如记录原因）。 */
    int updateReviewReason(@Param("id") long id,
                           @Param("expectedVersion") long expectedVersion,
                           @Param("reviewReason") String reviewReason,
                           @Param("updatedAt") Instant updatedAt);

    long countByQuery(@Param("q") OrderQuery query);

    List<OrderView> selectByQuery(@Param("q") OrderQuery query,
                                  @Param("offset") int offset,
                                  @Param("size") int size);

    OrderView selectViewById(@Param("id") long id);

    /** 同类别、同位置的近期未终结工单，供重复报修模糊匹配。 */
    List<RepairOrder> selectRecentOpenByCategoryLocation(@Param("categoryId") long categoryId,
                                                          @Param("locationId") long locationId,
                                                          @Param("limit") int limit);

    /**
     * SLA 扫描候选：按状态与截止时间批量分页（M2-A/M2-C 契约）。
     *
     * @param requireDeadline true=按 deadline 的超时扫描（必须存在 deadline）；
     *                        false=按阶段开始时间的周期提醒扫描（允许 deadline 为空）
     */
    List<RepairOrder> selectSlaCandidates(@Param("status") String status,
                                          @Param("deadlineBefore") Instant deadlineBefore,
                                          @Param("requireDeadline") boolean requireDeadline,
                                          @Param("offset") int offset,
                                          @Param("size") int size);

    long countSlaCandidates(@Param("status") String status,
                            @Param("deadlineBefore") Instant deadlineBefore,
                            @Param("requireDeadline") boolean requireDeadline);

    /** 抢单大厅：待派单工单，按优先级从高到低、同优先级按创建时间升序。 */
    List<RepairOrder> selectClaimable(@Param("limit") int limit);

    /** 历史校区回填：取所有 campus_id 为空且有 location_id 的工单（仅 id 与 location_id）。 */
    List<RepairOrder> selectOrdersWithoutCampus();

    /** 仅当 campus_id 仍为空时回填，保证幂等。 */
    int updateCampusIdIfNull(@Param("id") long id, @Param("campusId") long campusId);
}
