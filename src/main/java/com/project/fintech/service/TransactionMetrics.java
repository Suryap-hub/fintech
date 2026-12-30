package com.project.fintech.service;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

/**
 * Business metrics exposed at /actuator/prometheus, e.g.
 * fintech_transactions_total{type="TRANSFER",status="FAILED"} and fintech_transaction_processing_seconds.
 */
@Component
public class TransactionMetrics {

    private final MeterRegistry registry;

    public TransactionMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public Timer.Sample start() {
        return Timer.start(registry);
    }

    public void completed(Timer.Sample sample, TransactionSnapshot tx) {
        registry.counter("fintech.transactions", "type", tx.type().name(), "status", tx.status().name()).increment();
        sample.stop(registry.timer("fintech.transaction.processing", "type", tx.type().name()));
    }

    public void idempotentReplay() {
        registry.counter("fintech.idempotency.replays").increment();
    }

    public void fraudAlert(String ruleCode, String severity) {
        registry.counter("fintech.fraud.alerts", "rule", ruleCode, "severity", severity).increment();
    }
}
