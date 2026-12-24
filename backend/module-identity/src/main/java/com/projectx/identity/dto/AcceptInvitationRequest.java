package com.projectx.identity.dto;

import com.projectx.common.validation.StrongPassword;
import jakarta.validation.constraints.NotBlank;

public record AcceptInvitationRequest(@NotBlank @StrongPassword String newPassword) {
}
