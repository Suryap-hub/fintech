package com.project.fintech.dto.transaction;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record TransferRequest(
        @Schema(example = "1") @NotNull(message = "sourceAccountId is required") Long sourceAccountId,

        @Schema(example = "FT1000000001")
        @NotBlank(message = "destinationAccountNumber is required")
        @Pattern(regexp = "^FT\\d{10}$", message = "destinationAccountNumber must look like FT1000000001")
        String destinationAccountNumber,

        @Schema(example = "5000.00")
        @NotNull(message = "amount is required")
        @DecimalMin(value = "0.01", message = "amount must be at least 0.01")
        @Digits(integer = 15, fraction = 2, message = "amount can have at most 2 decimal places")
        BigDecimal amount,

        @Schema(example = "Rent for September") @Size(max = 255) String description
) implements IdempotentRequest {

    @Override
    public String fingerprint() {
        return "TRANSFER|" + sourceAccountId + "|" + destinationAccountNumber + "|"
                + amount.stripTrailingZeros().toPlainString() + "|" + description;
    }
}
