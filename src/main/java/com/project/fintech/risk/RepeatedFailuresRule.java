package com.project.fintech.risk;

import com.project.fintech.config.RiskProperties;
import com.project.fintech.entity.AlertSeverity;
import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.kafka.TransactionEvent;
import com.project.fintech.kafka.TransactionEventType;
import com.project.fintech.repository.BankTransactionRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

/** Several failed transactions in a row can mean someone is probing balances or limits. */
@Component
public class RepeatedFailuresRule implements RiskRule {

    public static final String CODE = "REPEATED_FAILURES";

    private final BankTransactionRepository repository;
    private final RiskProperties properties;

    public RepeatedFailuresRule(BankTransactionRepository repository, RiskProperties properties) {
        this.repository = repository;
        this.properties = properties;
    }

    @Override
    public boolean appliesTo(TransactionEvent event) {
        return event.eventType() == TransactionEventType.TRANSACTION_FAILED;
    }

    @Override
    public Optional<RiskFinding> evaluate(TransactionEvent event) {
        Instant since = event.occurredAt().minus(properties.failureWindow());
        long failures = repository.countByInitiatedBy_IdAndStatusAndCreatedAtAfter(
                event.initiatedByUserId(), TransactionStatus.FAILED, since);
        if (failures >= properties.failureMaxCount()) {
            return Optional.of(new RiskFinding(CODE, AlertSeverity.MEDIUM,
                    failures + " failed transactions within " + properties.failureWindow().toMinutes() + " minutes"));
        }
        return Optional.empty();
    }
}
