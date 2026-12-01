package com.dhu.fix.modules.notification.service;

import com.dhu.fix.common.contract.Actor;

public interface UrgeService {

    void urge(long orderId, Actor actor);
}
