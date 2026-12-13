package com.dhu.fix.common.actor;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.CurrentActorProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 仅用于 M1 认证服务接入前的本地联调，不是生产实现。
 * 必须显式设置 dhu-fix.dev-actor.enabled=true 才会注册；生产环境保持关闭。
 *
 * <p>与 M1 的 IdentityServiceImpl 同时存在时优先使用开发身份，避免按类型注入二义。</p>
 */
@Component
@Primary
@ConditionalOnProperty(prefix = "dhu-fix.dev-actor", name = "enabled", havingValue = "true")
public class DevActorProvider implements CurrentActorProvider {

    private final long userId;
    private final Set<String> roles;

    public DevActorProvider(
            @Value("${dhu-fix.dev-actor.user-id:0}") long userId,
            @Value("${dhu-fix.dev-actor.roles:}") String roles) {
        this.userId = userId;
        this.roles = roles == null || roles.isBlank()
                ? Set.of()
                : Arrays.stream(roles.split(","))
                        .map(String::trim)
                        .filter(role -> !role.isEmpty())
                        .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Actor requireActor() {
        if (userId <= 0) {
            throw new IllegalStateException("开发期身份未配置：请设置 DEV_ACTOR_USER_ID");
        }
        return new Actor(userId, roles, false);
    }
}
