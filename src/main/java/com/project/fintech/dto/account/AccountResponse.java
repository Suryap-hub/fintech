package com.project.fintech.dto.account;

import com.project.fintech.entity.AccountStatus;
import com.project.fintech.entity.AccountType;
import com.project.fintech.entity.CurrencyCode;

import java.math.BigDecimal;
import java.time.Instant;

public record AccountResponse(
        Long id,
        String accountNumber,
        Long ownerId,
        AccountType type,
        CurrencyCode currency,
        BigDecimal balance,
        AccountStatus status,
        Instant createdAt
) {
}
