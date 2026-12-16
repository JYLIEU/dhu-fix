package com.dhu.fix.modules.sla.mapper;

import com.dhu.fix.modules.sla.dto.SlaEventQuery;
import com.dhu.fix.modules.sla.entity.SlaEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface SlaEventMapper {

    int insert(SlaEvent event);

    SlaEvent findByEventKey(@Param("eventKey") String eventKey);

    int markEscalated(@Param("id") long id,
                      @Param("lastError") String lastError,
                      @Param("now") Instant now,
                      @Param("claimedAt") Instant claimedAt);

    List<SlaEvent> selectDueOrStuckEvents(@Param("now") Instant now,
                                          @Param("stuckBefore") Instant stuckBefore,
                                          @Param("limit") int limit);

    int claimForProcessing(@Param("id") long id,
                           @Param("now") Instant now,
                           @Param("stuckBefore") Instant stuckBefore);

    int markRetryWait(@Param("id") long id,
                      @Param("retryCount") int retryCount,
                      @Param("nextRetryAt") Instant nextRetryAt,
                      @Param("lastError") String lastError,
                      @Param("now") Instant now,
                      @Param("claimedAt") Instant claimedAt);

    int markFailed(@Param("id") long id,
                   @Param("retryCount") int retryCount,
                   @Param("lastError") String lastError,
                   @Param("now") Instant now,
                   @Param("claimedAt") Instant claimedAt);

    int markTerminal(@Param("id") long id,
                     @Param("status") String status,
                     @Param("now") Instant now,
                     @Param("claimedAt") Instant claimedAt);

    int countConsecutiveAcceptReassignsSinceLastCycle(@Param("orderId") long orderId);

    long countByQuery(@Param("q") SlaEventQuery query,
                      @Param("allCampusAccess") boolean allCampusAccess,
                      @Param("allowedCampusIds") List<Long> allowedCampusIds);

    List<SlaEvent> selectByQuery(@Param("q") SlaEventQuery query,
                                 @Param("allCampusAccess") boolean allCampusAccess,
                                 @Param("allowedCampusIds") List<Long> allowedCampusIds,
                                 @Param("offset") int offset,
                                 @Param("limit") int limit);
}
