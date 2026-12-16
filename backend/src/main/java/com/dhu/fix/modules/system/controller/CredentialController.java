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

    public record Cancellation(@jakarta.validation.constraints.NotBlank String currentPassword) {
        @com.fasterxml.jackson.annotation.JsonAnySetter
        public void rejectExtra(String key, Object value) {
            throw new IllegalArgumentException("仅允许提交当前密码");
        }
    }

    @PostMapping("/users/me/cancel")
    public ApiResponse<Void> cancel(@Valid @RequestBody Cancellation request) {
        service.cancel(request.currentPassword());
        return ApiResponse.success();
    }
}
