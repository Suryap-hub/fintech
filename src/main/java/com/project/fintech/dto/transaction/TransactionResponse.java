package com.project.fintech.dto.transaction;

import com.project.fintech.entity.CurrencyCode;
import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.entity.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransactionResponse(
        UUID transactionId,
        TransactionType type,
        TransactionStatus status,
        String sourceAccountNumber,
        String destinationAccountNumber,
        BigDecimal amount,
        CurrencyCode currency,
        String description,
        String failureReason,
        Instant createdAt,
        Instant completedAt
) {
}
