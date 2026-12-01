package com.dhu.fix.common.contract;

import java.util.Set;

/**
 * 服务端构造的操作者身份，禁止由 HTTP 请求体反序列化生成。
 * system=true 仅允许服务端定时任务使用。
 */
public record Actor(Long userId, Set<String> roles, boolean system) {

    public Actor {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }
}
