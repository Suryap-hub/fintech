package com.project.fintech.risk;

import com.project.fintech.kafka.TransactionEvent;

import java.util.Optional;

/**
 * One rule of the SIMULATED risk engine (Strategy pattern). New rules are added by writing a new
 * @Component; the engine picks up all of them automatically (Open/Closed principle).
 */
public interface RiskRule {

    /** Which events this rule looks at. */
    boolean appliesTo(TransactionEvent event);

    Optional<RiskFinding> evaluate(TransactionEvent event);
}
