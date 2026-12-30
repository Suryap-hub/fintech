package com.project.fintech.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.accounts")
public record AccountProperties(int maxPerUser) {
}
