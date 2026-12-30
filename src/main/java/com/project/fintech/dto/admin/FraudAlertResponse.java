package com.project.fintech.dto.admin;

import com.project.fintech.entity.AlertSeverity;
import com.project.fintech.entity.AlertStatus;

import java.time.Instant;
import java.util.UUID;

public record FraudAlertResponse(
        Long id,
        UUID transactionId,
        Long userId,
        String ruleCode,
        AlertSeverity severity,
        String details,
        AlertStatus status,
        Long reviewedBy,
        Instant reviewedAt,
        Instant createdAt
) {
}
