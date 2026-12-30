package com.project.fintech.kafka;

import com.project.fintech.entity.CurrencyCode;
import com.project.fintech.entity.TransactionType;
import com.project.fintech.service.TransactionSnapshot;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Published to the transaction-events topic. Contains everything consumers need, so they do not have to
 * call back into the API. eventId is unique per event and lets consumers ignore duplicates.
 */
public record TransactionEvent(
        UUID eventId,
        TransactionEventType eventType,
        UUID transactionId,
        TransactionType transactionType,
        BigDecimal amount,
        CurrencyCode currency,
        String sourceAccountNumber,
        Long sourceUserId,
        String destinationAccountNumber,
        Long destinationUserId,
        Long initiatedByUserId,
        String failureReason,
        String correlationId,
        Instant occurredAt
) {

    public static TransactionEvent of(TransactionEventType eventType, TransactionSnapshot t, String correlationId) {
        return new TransactionEvent(UUID.randomUUID(), eventType, t.reference(), t.type(), t.amount(), t.currency(),
                t.sourceAccountNumber(), t.sourceUserId(), t.destinationAccountNumber(), t.destinationUserId(),
                t.initiatedByUserId(), t.failureReason(), correlationId, Instant.now());
    }
}
