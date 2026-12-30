package com.project.fintech.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(boolean enabled, int requestsPerMinute, int authRequestsPerMinute) {
}
