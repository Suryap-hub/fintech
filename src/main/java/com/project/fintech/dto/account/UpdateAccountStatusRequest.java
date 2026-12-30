package com.project.fintech.dto.account;

import com.project.fintech.entity.AccountStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateAccountStatusRequest(
        @Schema(example = "FROZEN") @NotNull(message = "status is required") AccountStatus status,
        @Schema(example = "Suspicious activity reported by customer")
        @NotBlank(message = "reason is required") @Size(max = 255) String reason
) {
}
