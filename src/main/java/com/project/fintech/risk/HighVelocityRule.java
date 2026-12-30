package com.project.fintech.risk;

import com.project.fintech.config.RiskProperties;
import com.project.fintech.entity.AlertSeverity;
import com.project.fintech.kafka.TransactionEvent;
import com.project.fintech.kafka.TransactionEventType;
import com.project.fintech.repository.BankTransactionRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

/** Too many transactions started by the same user within a short window. */
@Component
public class HighVelocityRule implements RiskRule {

    public static final String CODE = "HIGH_VELOCITY";

    private final BankTransactionRepository repository;
    private final RiskProperties properties;

    public HighVelocityRule(BankTransactionRepository repository, RiskProperties properties) {
        this.repository = repository;
        this.properties = properties;
    }

    @Override
    public boolean appliesTo(TransactionEvent event) {
        return event.eventType() == TransactionEventType.TRANSACTION_CREATED;
    }

    @Override
    public Optional<RiskFinding> evaluate(TransactionEvent event) {
        Instant since = event.occurredAt().minus(properties.velocityWindow());
        long count = repository.countByInitiatedBy_IdAndCreatedAtAfter(event.initiatedByUserId(), since);
        if (count > properties.velocityMaxTransactions()) {
            return Optional.of(new RiskFinding(CODE, AlertSeverity.MEDIUM,
                    count + " transactions within " + properties.velocityWindow().toMinutes() + " minutes"));
        }
        return Optional.empty();
    }
}
