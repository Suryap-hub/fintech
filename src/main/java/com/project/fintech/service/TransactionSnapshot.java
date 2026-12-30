package com.project.fintech.service;

import com.project.fintech.dto.transaction.TransactionResponse;
import com.project.fintech.entity.Account;
import com.project.fintech.entity.BankTransaction;
import com.project.fintech.entity.CurrencyCode;
import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.entity.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Immutable copy of a transaction taken INSIDE a database transaction. Entities are not passed
 * around after their DB transaction ends (lazy fields would fail), so services return this instead.
 */
public record TransactionSnapshot(
        Long id,
        UUID reference,
        TransactionType type,
        TransactionStatus status,
        Long sourceAccountId,
        String sourceAccountNumber,
        Long sourceUserId,
        Long destinationAccountId,
        String destinationAccountNumber,
        Long destinationUserId,
        BigDecimal amount,
        CurrencyCode currency,
        String description,
        String failureReason,
        Long initiatedByUserId,
        Instant createdAt,
        Instant completedAt
) {

    public static TransactionSnapshot of(BankTransaction t) {
        Account src = t.getSourceAccount();
        Account dst = t.getDestinationAccount();
        return new TransactionSnapshot(
                t.getId(), t.getReference(), t.getType(), t.getStatus(),
                src == null ? null : src.getId(),
                src == null ? null : src.getAccountNumber(),
                src == null ? null : src.getUser().getId(),
                dst == null ? null : dst.getId(),
                dst == null ? null : dst.getAccountNumber(),
                dst == null ? null : dst.getUser().getId(),
                t.getAmount(), t.getCurrency(), t.getDescription(), t.getFailureReason(),
                t.getInitiatedBy().getId(), t.getCreatedAt(), t.getCompletedAt());
    }

    public TransactionResponse toResponse() {
        return new TransactionResponse(reference, type, status, sourceAccountNumber, destinationAccountNumber,
                amount, currency, description, failureReason, createdAt, completedAt);
    }

    public boolean isFailed() {
        return status == TransactionStatus.FAILED;
    }
}
