package com.project.fintech.dto.notification;

import com.project.fintech.entity.NotificationChannel;

import java.time.Instant;

public record NotificationResponse(
        Long id,
        NotificationChannel channel,
        String title,
        String message,
        boolean read,
        Instant createdAt
) {
}
