package com.project.fintech.risk;

import com.project.fintech.config.RiskProperties;
import com.project.fintech.entity.AlertSeverity;
import com.project.fintech.kafka.TransactionEvent;
import com.project.fintech.kafka.TransactionEventType;
import com.project.fintech.entity.TransactionType;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Flags unusually large withdrawals/transfers. Simplification: thresholds are the same number for every currency. */
@Component
public class LargeAmountRule implements RiskRule {

    public static final String CODE = "LARGE_AMOUNT";

    private final RiskProperties properties;

    public LargeAmountRule(RiskProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean appliesTo(TransactionEvent event) {
        return event.eventType() == TransactionEventType.TRANSACTION_CREATED
                && event.transactionType() != TransactionType.DEPOSIT;
    }

    @Override
    public Optional<RiskFinding> evaluate(TransactionEvent event) {
        if (event.amount().compareTo(properties.largeAmountHigh()) >= 0) {
            return Optional.of(new RiskFinding(CODE, AlertSeverity.HIGH,
                    "Amount " + event.amount() + " " + event.currency() + " is at or above " + properties.largeAmountHigh()));
        }
        if (event.amount().compareTo(properties.largeAmountMedium()) >= 0) {
            return Optional.of(new RiskFinding(CODE, AlertSeverity.MEDIUM,
                    "Amount " + event.amount() + " " + event.currency() + " is at or above " + properties.largeAmountMedium()));
        }
        return Optional.empty();
    }
}
