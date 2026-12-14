package com.dhu.fix.modules.notification.service;

import com.dhu.fix.common.contract.Actor;

public interface UrgeService {

    boolean canNotify(long orderId, Actor actor);

    void urge(long orderId, Actor actor);
}
