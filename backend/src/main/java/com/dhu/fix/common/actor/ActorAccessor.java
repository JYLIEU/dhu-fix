package com.dhu.fix.common.actor;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.CurrentActorProvider;
import com.dhu.fix.common.exception.BusinessException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 控制器统一获取当前操作者。
 * M1 认证实现未接入且未开启开发身份时返回 503，避免应用启动失败。
 */
@Component
public class ActorAccessor {

    private final ObjectProvider<CurrentActorProvider> provider;

    public ActorAccessor(ObjectProvider<CurrentActorProvider> provider) {
        this.provider = provider;
    }

    public Actor requireActor() {
        CurrentActorProvider current = provider.getIfAvailable();
        if (current == null) {
            throw new BusinessException(503, "认证服务尚未接入");
        }
        return current.requireActor();
    }
}
