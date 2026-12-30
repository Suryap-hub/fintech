package com.project.fintech.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.Duration;

/** Thresholds for the SIMULATED rule-based risk engine. */
@ConfigurationProperties("app.risk")
public record RiskProperties(
        BigDecimal largeAmountMedium,
        BigDecimal largeAmountHigh,
        Duration velocityWindow,
        int velocityMaxTransactions,
        Duration failureWindow,
        int failureMaxCount,
        Duration burstWindow,
        int burstSameBeneficiaryCount
) {
}
