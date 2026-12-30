package com.project.fintech.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.security.admin")
public record AdminProperties(String email, String password) {
}
