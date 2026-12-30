package com.project.fintech.dto.account;

import com.project.fintech.entity.AccountType;
import com.project.fintech.entity.CurrencyCode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record CreateAccountRequest(
        @Schema(example = "SAVINGS") @NotNull(message = "type is required") AccountType type,
        @Schema(example = "INR") @NotNull(message = "currency is required") CurrencyCode currency
) {
}
