package com.dhu.fix.modules.system.controller;

import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.system.dto.PasswordChangeRequest;
import com.dhu.fix.modules.system.service.CredentialService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class CredentialController {
    private final CredentialService service;
    public CredentialController(CredentialService service){this.service=service;}
    @PutMapping("/users/me/password")
    public ApiResponse<Void> password(@Valid @RequestBody PasswordChangeRequest request){service.changePassword(request);return ApiResponse.success();}
    @PostMapping("/auth/logout")
    public ApiResponse<Void> logout(){service.logout();return ApiResponse.success();}
}
