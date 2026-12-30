package com.project.fintech.kafka;

import com.project.fintech.entity.AlertSeverity;

import java.time.Instant;
import java.util.UUID;

/** Published to the fraud-alerts topic when the (simulated) risk engine raises an alert. */
public record FraudAlertEvent(
        UUID eventId,
        Long alertId,
        UUID transactionId,
        Long userId,
        String ruleCode,
        AlertSeverity severity,
        String details,
        String correlationId,
        Instant occurredAt
) {
}
