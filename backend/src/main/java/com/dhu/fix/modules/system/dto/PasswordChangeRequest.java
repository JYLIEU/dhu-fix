package com.dhu.fix.modules.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordChangeRequest(@NotBlank String oldPassword,
                                    @NotBlank @Size(min=8) String newPassword) {}
