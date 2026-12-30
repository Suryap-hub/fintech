package com.project.fintech.dto.admin;

import com.project.fintech.entity.AlertStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record ReviewFraudAlertRequest(
        @Schema(example = "REVIEWED", description = "REVIEWED or DISMISSED")
        @NotNull(message = "status is required") AlertStatus status
) {
}
