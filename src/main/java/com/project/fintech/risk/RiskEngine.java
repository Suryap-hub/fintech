package com.project.fintech.risk;

import com.project.fintech.entity.BankTransaction;
import com.project.fintech.entity.FraudAlert;
import com.project.fintech.kafka.FraudAlertEvent;
import com.project.fintech.kafka.TransactionEvent;
import com.project.fintech.repository.BankTransactionRepository;
import com.project.fintech.repository.FraudAlertRepository;
import com.project.fintech.service.TransactionMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * SIMULATED rule-based risk engine. It is NOT a real fraud-detection model: it runs a few fixed rules and
 * raises alerts for a human (admin) to review. It does not block transactions - it runs asynchronously
 * from Kafka events, so a slow or failing risk check never delays or breaks a payment.
 */
@Service
public class RiskEngine {

    private static final Logger log = LoggerFactory.getLogger(RiskEngine.class);

    private final List<RiskRule> rules;
    private final BankTransactionRepository transactionRepository;
    private final FraudAlertRepository alertRepository;
    private final TransactionMetrics metrics;

    public RiskEngine(List<RiskRule> rules, BankTransactionRepository transactionRepository,
                      FraudAlertRepository alertRepository, TransactionMetrics metrics) {
        this.rules = rules;
        this.transactionRepository = transactionRepository;
        this.alertRepository = alertRepository;
        this.metrics = metrics;
    }

    /** Returns the events for alerts created now (published by the caller after this DB transaction commits). */
    @Transactional
    public List<FraudAlertEvent> assess(TransactionEvent event) {
        Optional<BankTransaction> tx = transactionRepository.findByReference(event.transactionId());
        if (tx.isEmpty()) {
            log.warn("Risk check skipped: transaction {} not found", event.transactionId());
            return List.of();
        }
        List<FraudAlertEvent> raised = new ArrayList<>();
        for (RiskRule rule : rules) {
            if (!rule.appliesTo(event)) {
                continue;
            }
            rule.evaluate(event).ifPresent(finding -> {
                // Idempotent: a redelivered event does not create the same alert twice.
                if (alertRepository.existsByTransaction_IdAndRuleCode(tx.get().getId(), finding.ruleCode())) {
                    return;
                }
                FraudAlert alert = alertRepository.save(new FraudAlert(tx.get(), event.initiatedByUserId(),
                        finding.ruleCode(), finding.severity(), finding.details()));
                metrics.fraudAlert(finding.ruleCode(), finding.severity().name());
                log.warn("Risk alert {} ({}) for transaction {}: {}", finding.ruleCode(), finding.severity(),
                        event.transactionId(), finding.details());
                raised.add(new FraudAlertEvent(UUID.randomUUID(), alert.getId(), event.transactionId(),
                        event.initiatedByUserId(), finding.ruleCode(), finding.severity(), finding.details(),
                        event.correlationId(), Instant.now()));
            });
        }
        return raised;
    }
}
