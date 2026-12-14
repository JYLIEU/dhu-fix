package com.dhu.fix.modules.system.controller;

import com.dhu.fix.modules.system.service.AuthRequestPolicy;
import jakarta.servlet.http.HttpServletRequest;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.system.contracts.IdentityService;
import com.dhu.fix.modules.system.dto.LoginRequest;
import com.dhu.fix.modules.system.dto.RegisterRequest;
import com.dhu.fix.modules.system.entity.SysUser;
import com.dhu.fix.modules.system.mapper.SysUserMapper;
import com.dhu.fix.modules.system.vo.CurrentUserVO;
import com.dhu.fix.modules.system.vo.LoginTokenVO;
import com.dhu.fix.security.JwtTokenService;
import jakarta.validation.Valid;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final SysUserMapper users; private final PasswordEncoder passwords; private final JwtTokenService tokens; private final IdentityService identity;
    private final AuthRequestPolicy policy;
    public AuthController(SysUserMapper users, PasswordEncoder passwords, JwtTokenService tokens,
                          IdentityService identity, AuthRequestPolicy policy) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.identity = identity;
        this.policy = policy;
    }
    @PostMapping("/register") @Transactional
    public ApiResponse<Void> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        if (users.findByUsername(request.username()) != null) throw new BusinessException(409, "用户名已存在");
        SysUser user = new SysUser();
        user.setUsername(request.username());
        user.setPasswordHash(passwords.encode(request.password()));
        user.setDisplayName(request.displayName());
        user.setStatus("ENABLED");
        user.setAuthVersion(0L);
        if (users.insert(user) != 1 || user.getId() == null || users.insertReporterRole(user.getId()) != 1) {
            throw new BusinessException(500, "账号或角色创建失败");
        }
        policy.verified(http, user.getId());
        return ApiResponse.success();
    }
    @PostMapping("/login")
    public ApiResponse<LoginTokenVO> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        policy.checkAccount(request.username());
        SysUser user = users.findByUsername(request.username());
        if (user == null || !passwords.matches(request.password(), user.getPasswordHash()) || !"ENABLED".equals(user.getStatus())) throw new BusinessException(401, "用户名或密码错误");
        var result = new LoginTokenVO(tokens.issue(user.getId(), user.getAuthVersion()), tokens.getAccessTtlSeconds());
        policy.verified(http, user.getId());
        return ApiResponse.success(result);
    }
    @GetMapping("/me")
    public ApiResponse<CurrentUserVO> me() { Actor actor = identity.requireActor(); SysUser user = users.findById(actor.userId()); return ApiResponse.success(new CurrentUserVO(actor.userId(), user.getUsername(), user.getDisplayName(), actor.roles())); }
}
