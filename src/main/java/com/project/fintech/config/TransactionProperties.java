package com.project.fintech.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

@ConfigurationProperties("app.transactions")
public record TransactionProperties(BigDecimal maxAmount) {
}
