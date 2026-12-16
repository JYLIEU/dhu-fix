package com.dhu.fix.modules.notification.mapper;

import com.dhu.fix.modules.notification.dto.NotificationQuery;
import com.dhu.fix.modules.notification.entity.Notification;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface NotificationMapper {

    int insert(Notification entity);

    Notification selectById(@Param("id") long id);

    long countByReceiver(@Param("receiverId") long receiverId, @Param("q") NotificationQuery query);

    List<Notification> selectByReceiver(@Param("receiverId") long receiverId,
                                        @Param("q") NotificationQuery query,
                                        @Param("offset") int offset,
                                        @Param("limit") int limit);

    long countUnread(@Param("receiverId") long receiverId);

    int markReadIfUnread(@Param("id") long id, @Param("receiverId") long receiverId, @Param("now") Instant now);

    long countOwnedByIds(@Param("receiverId") long receiverId, @Param("ids") List<Long> ids);

    int markBatchRead(@Param("receiverId") long receiverId, @Param("ids") List<Long> ids, @Param("now") Instant now);

    int markAllRead(@Param("receiverId") long receiverId, @Param("now") Instant now);
}
