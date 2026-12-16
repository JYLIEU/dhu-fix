package com.dhu.fix.modules.system.service;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.mapper.CredentialMapper;
import com.dhu.fix.modules.workorder.entity.RepairOrder;
import io.jsonwebtoken.Claims;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** 在新工单写入事务内与注销共用账号行锁，防止已通过 JWT 过滤的旧请求在注销后提交。 */
@Aspect
@Component
public class AccountOrderGuard {
    private final CredentialMapper credentials;

    public AccountOrderGuard(CredentialMapper credentials) {
        this.credentials = credentials;
    }

    @Before("execution(* com.dhu.fix.modules.workorder.mapper.RepairOrderMapper.insert(..)) && args(order)")
    public void verifySession(RepairOrder order) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Claims claims)) return;
        var version = claims.get("auth_version", Number.class);
        if (version == null || !String.valueOf(order.getReporterId()).equals(claims.getSubject()))
            throw new BusinessException(401, "身份已失效");
        var user = credentials.lockUser(order.getReporterId());
        if (user == null || !"ENABLED".equals(user.getStatus()) || user.getAuthVersion() != version.longValue())
            throw new BusinessException(401, "账号状态已变更，请重新登录");
    }
}
