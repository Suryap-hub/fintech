package com.project.fintech.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("app.idempotency")
public record IdempotencyProperties(Duration lockTtl, Duration replayCacheTtl) {
}
