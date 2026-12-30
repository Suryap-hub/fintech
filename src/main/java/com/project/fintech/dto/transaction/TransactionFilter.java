package com.project.fintech.dto.transaction;

import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.entity.TransactionType;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.Instant;

/** Query-string filters, e.g. ?status=SUCCESS&type=TRANSFER&from=2026-09-01T00:00:00Z */
public record TransactionFilter(
        TransactionStatus status,
        TransactionType type,
        Long accountId,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to
) {
}
