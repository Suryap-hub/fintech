package com.project.fintech.risk;

import com.project.fintech.config.RiskProperties;
import com.project.fintech.entity.AlertSeverity;
import com.project.fintech.entity.TransactionType;
import com.project.fintech.kafka.TransactionEvent;
import com.project.fintech.kafka.TransactionEventType;
import com.project.fintech.repository.AccountRepository;
import com.project.fintech.repository.BankTransactionRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

/**
 * Suspicious pattern: many transfers from the same account to the same beneficiary in a short time
 * (e.g. splitting a large amount into smaller ones to stay under the large-amount rule).
 */
@Component
public class RapidSameBeneficiaryRule implements RiskRule {

    public static final String CODE = "RAPID_SAME_BENEFICIARY";

    private final BankTransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final RiskProperties properties;

    public RapidSameBeneficiaryRule(BankTransactionRepository transactionRepository,
                                    AccountRepository accountRepository, RiskProperties properties) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.properties = properties;
    }

    @Override
    public boolean appliesTo(TransactionEvent event) {
        return event.eventType() == TransactionEventType.TRANSACTION_CREATED
                && event.transactionType() == TransactionType.TRANSFER;
    }

    @Override
    public Optional<RiskFinding> evaluate(TransactionEvent event) {
        Optional<Long> source = accountRepository.findIdByAccountNumber(event.sourceAccountNumber());
        Optional<Long> destination = accountRepository.findIdByAccountNumber(event.destinationAccountNumber());
        if (source.isEmpty() || destination.isEmpty()) {
            return Optional.empty();
        }
        Instant since = event.occurredAt().minus(properties.burstWindow());
        long count = transactionRepository.countBySourceAccount_IdAndDestinationAccount_IdAndTypeAndCreatedAtAfter(
                source.get(), destination.get(), TransactionType.TRANSFER, since);
        if (count >= properties.burstSameBeneficiaryCount()) {
            return Optional.of(new RiskFinding(CODE, AlertSeverity.HIGH,
                    count + " transfers to " + event.destinationAccountNumber() + " within "
                            + properties.burstWindow().toMinutes() + " minutes"));
        }
        return Optional.empty();
    }
}
