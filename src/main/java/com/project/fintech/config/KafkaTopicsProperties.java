package com.project.fintech.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.kafka.topics")
public record KafkaTopicsProperties(String transactionEvents, String fraudAlerts) {
}
