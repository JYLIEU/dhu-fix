package com.dhu.fix.modules.system.controller;

import com.dhu.fix.common.actor.ActorAccessor;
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
    public AuthController(SysUserMapper users, PasswordEncoder passwords, JwtTokenService tokens, IdentityService identity) { this.users=users; this.passwords=passwords; this.tokens=tokens; this.identity=identity; }
    @PostMapping("/register") @Transactional
    public ApiResponse<Void> register(@Valid @RequestBody RegisterRequest request) {
        if (users.findByUsername(request.username()) != null) throw new BusinessException(409, "用户名已存在");
        SysUser user = new SysUser(); user.setUsername(request.username()); user.setPasswordHash(passwords.encode(request.password())); user.setDisplayName(request.displayName()); user.setStatus("ENABLED"); user.setAuthVersion(0L); users.insert(user); users.insertReporterRole(user.getId()); return ApiResponse.success();
    }
    @PostMapping("/login")
    public ApiResponse<LoginTokenVO> login(@Valid @RequestBody LoginRequest request) {
        SysUser user = users.findByUsername(request.username());
        if (user == null || !passwords.matches(request.password(), user.getPasswordHash()) || !"ENABLED".equals(user.getStatus())) throw new BusinessException(401, "用户名或密码错误");
        return ApiResponse.success(new LoginTokenVO(tokens.issue(user.getId(), user.getAuthVersion()), tokens.getAccessTtlSeconds()));
    }
    @GetMapping("/me")
    public ApiResponse<CurrentUserVO> me() { Actor actor = identity.requireActor(); SysUser user = users.findById(actor.userId()); return ApiResponse.success(new CurrentUserVO(actor.userId(), user.getUsername(), user.getDisplayName(), actor.roles())); }
}
