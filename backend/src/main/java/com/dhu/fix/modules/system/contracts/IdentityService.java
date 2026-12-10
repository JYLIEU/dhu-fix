package com.dhu.fix.modules.system.contracts;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.CurrentActorProvider;

public interface IdentityService extends CurrentActorProvider {
    @Override
    Actor requireActor();
}
