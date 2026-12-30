package com.project.fintech.dto.transaction;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record WithdrawalRequest(
        @Schema(example = "1") @NotNull(message = "accountId is required") Long accountId,

        @Schema(example = "1500.00")
        @NotNull(message = "amount is required")
        @DecimalMin(value = "0.01", message = "amount must be at least 0.01")
        @Digits(integer = 15, fraction = 2, message = "amount can have at most 2 decimal places")
        BigDecimal amount,

        @Schema(example = "ATM withdrawal") @Size(max = 255) String description
) implements IdempotentRequest {

    @Override
    public String fingerprint() {
        return "WITHDRAWAL|" + accountId + "|" + amount.stripTrailingZeros().toPlainString() + "|" + description;
    }
}
