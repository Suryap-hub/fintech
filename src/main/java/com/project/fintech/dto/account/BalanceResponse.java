package com.project.fintech.dto.account;

import com.project.fintech.entity.CurrencyCode;

import java.math.BigDecimal;
import java.time.Instant;

public record BalanceResponse(String accountNumber, BigDecimal availableBalance, CurrencyCode currency, Instant asOf) {
}
