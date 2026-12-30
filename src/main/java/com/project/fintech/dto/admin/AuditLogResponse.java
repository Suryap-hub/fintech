package com.project.fintech.dto.admin;

import com.project.fintech.entity.AuditAction;

import java.time.Instant;

public record AuditLogResponse(
        Long id,
        Long actorUserId,
        String actorEmail,
        AuditAction action,
        String entityType,
        String entityId,
        String details,
        String ipAddress,
        String correlationId,
        Instant createdAt
) {
}
