package com.projectx.identity.dto;

import com.projectx.common.validation.StrongPassword;
import jakarta.validation.constraints.NotBlank;

public record ResetPasswordRequest(@NotBlank String token, @NotBlank @StrongPassword String newPassword) {
}
