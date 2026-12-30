package com.project.fintech.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateUserStatusRequest(
        @NotNull(message = "enabled is required") Boolean enabled,
        @NotBlank(message = "reason is required") @Size(max = 255) String reason
) {
}
