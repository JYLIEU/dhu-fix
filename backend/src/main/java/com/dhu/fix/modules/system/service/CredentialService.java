package com.dhu.fix.modules.system.service;

import com.dhu.fix.modules.audit.annotation.OperationLog;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.dto.PasswordChangeRequest;
import com.dhu.fix.modules.system.entity.SysUser;
import com.dhu.fix.modules.system.mapper.CredentialMapper;
import com.dhu.fix.modules.system.mapper.SysUserMapper;
import io.jsonwebtoken.Claims;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;

@Service
public class CredentialService {
    private final CredentialMapper credentials;
    private final SysUserMapper users;
    private final PasswordEncoder passwords;
    private final AuthRateLimitGateway limits;
    public CredentialService(CredentialMapper credentials,SysUserMapper users,PasswordEncoder passwords, AuthRateLimitGateway limits) {
        this.limits = limits;
        this.credentials=credentials;this.users=users;this.passwords=passwords;
    }
    private SysUser lockCurrentUser() {
        var authentication=SecurityContextHolder.getContext().getAuthentication();
        if(authentication==null || !authentication.isAuthenticated() || !(authentication.getPrincipal() instanceof Claims claims)) throw new BusinessException(401,"未登录");
        long id;
        try {id=Long.parseLong(claims.getSubject());}catch(RuntimeException invalid){throw new BusinessException(401,"身份已失效");}
        if(id<=0) throw new BusinessException(401,"身份已失效");
        // 遵守既有档案→账号锁协议，不改变人员资格和容量。
        credentials.lockWorkerProfiles(id);
        var user=credentials.lockUser(id);
        Number version=claims.get("auth_version",Number.class);
        if(user==null || !"ENABLED".equals(user.getStatus()) || version==null || version.longValue()!=user.getAuthVersion()) throw new BusinessException(401,"身份已失效");
        return user;
    }
    @Transactional
    @OperationLog(action = "AUTH_PASSWORD_CHANGE", targetType = "SYS_USER")
    public void changePassword(PasswordChangeRequest request) {
        var user=lockCurrentUser();
        String next=request.newPassword();
        if(next==null || next.isBlank() || next.length()<8 || next.getBytes(StandardCharsets.UTF_8).length>72) throw new BusinessException(400,"新密码至少8位且UTF-8长度不超过72字节");
        if(request.oldPassword()==null || !passwords.matches(request.oldPassword(),user.getPasswordHash())) throw new BusinessException(400,"原密码不正确");
        if(credentials.changePassword(user.getId(),user.getAuthVersion(),passwords.encode(next))!=1) throw new BusinessException(409,"凭证更新冲突，请重新登录");
    }
    @Transactional
    @OperationLog(action = "AUTH_LOGOUT", targetType = "SYS_USER")
    public void logout() {
        var user=lockCurrentUser();
        if(users.incrementAuthVersion(user.getId())!=1) throw new BusinessException(409,"凭证更新冲突，请重新登录");
    }

    @Transactional
    @OperationLog(action = "ACCOUNT_CANCEL", summarySpel="'self cancellation'", targetType = "SYS_USER")
    public void cancel(String currentPassword) {
        var user = lockCurrentUser();
        long id = user.getId();
        if (!users.findRoleCodes(id).equals(java.util.List.of("REPORTER")))
            throw new BusinessException(403, "仅限单一报修用户身份自主注销");
        limits.cancelAccount(id, 60, 5);
        if (currentPassword == null || currentPassword.isBlank()
                || currentPassword.getBytes(StandardCharsets.UTF_8).length > 72
                || !passwords.matches(currentPassword, user.getPasswordHash()))
            throw new BusinessException(400, "当前密码不正确");
        if (credentials.unfinishedOrder(id) != null)
            throw new BusinessException(409, "请先处理完所有未结束的报修工单");
        if (credentials.cancel(id, user.getAuthVersion()) != 1)
            throw new BusinessException(409, "账号状态已变化，请重新登录");
    }
}
