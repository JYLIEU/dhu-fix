package com.dhu.fix.modules.system.dto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record RegisterRequest(@NotBlank String username, @NotBlank @Size(min=8) String password, @NotBlank String displayName) {}
