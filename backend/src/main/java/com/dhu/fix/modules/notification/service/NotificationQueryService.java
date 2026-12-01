package com.dhu.fix.modules.notification.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.notification.dto.NotificationQuery;
import com.dhu.fix.modules.notification.vo.NotificationVO;

public interface NotificationQueryService {

    PageResult<NotificationVO> listMyNotifications(NotificationQuery query, Actor actor);

    long countMyUnread(Actor actor);

    NotificationVO markRead(long notificationId, Actor actor);
}
