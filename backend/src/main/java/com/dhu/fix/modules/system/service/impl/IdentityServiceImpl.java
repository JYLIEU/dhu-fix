package com.dhu.fix.modules.system.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.contracts.IdentityService;
import com.dhu.fix.modules.system.entity.SysUser;
import com.dhu.fix.modules.system.mapper.SysUserMapper;
import io.jsonwebtoken.Claims;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.Set;

@Service
public class IdentityServiceImpl implements IdentityService {
    private final SysUserMapper userMapper;
    public IdentityServiceImpl(SysUserMapper userMapper) { this.userMapper = userMapper; }
    @Override
    public Actor requireActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Claims claims)) {
            throw new BusinessException(401, "未登录");
        }
        long id = Long.parseLong(claims.getSubject());
        SysUser user = userMapper.findById(id);
        if (user == null || !"ENABLED".equals(user.getStatus())) throw new BusinessException(401, "身份已失效");
        Number version = claims.get("auth_version", Number.class);
        if (version == null || version.longValue() != user.getAuthVersion()) throw new BusinessException(401, "身份已失效");
        Set<String> roles = Set.copyOf(userMapper.findRoleCodes(id));
        return new Actor(id, roles, false);
    }
}
