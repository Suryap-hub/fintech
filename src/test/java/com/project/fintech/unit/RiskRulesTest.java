package com.project.fintech.unit;

import com.project.fintech.config.RiskProperties;
import com.project.fintech.entity.AlertSeverity;
import com.project.fintech.entity.CurrencyCode;
import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.entity.TransactionType;
import com.project.fintech.kafka.TransactionEvent;
import com.project.fintech.kafka.TransactionEventType;
import com.project.fintech.repository.AccountRepository;
import com.project.fintech.repository.BankTransactionRepository;
import com.project.fintech.risk.HighVelocityRule;
import com.project.fintech.risk.LargeAmountRule;
import com.project.fintech.risk.RapidSameBeneficiaryRule;
import com.project.fintech.risk.RepeatedFailuresRule;
import com.project.fintech.risk.RiskFinding;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RiskRulesTest {

    private final RiskProperties props = new RiskProperties(new BigDecimal("50000"), new BigDecimal("200000"),
            Duration.ofMinutes(10), 5, Duration.ofMinutes(15), 3, Duration.ofMinutes(10), 3);

    private TransactionEvent event(TransactionEventType type, TransactionType txType, String amount) {
        return new TransactionEvent(UUID.randomUUID(), type, UUID.randomUUID(), txType, new BigDecimal(amount),
                CurrencyCode.INR, "FT1000000000", 1L, "FT1000000001", 2L, 1L, null, null, Instant.now());
    }

    @Test
    void largeAmount_mediumAndHigh() {
        LargeAmountRule rule = new LargeAmountRule(props);
        assertThat(rule.evaluate(event(TransactionEventType.TRANSACTION_CREATED, TransactionType.TRANSFER, "49999.99")))
                .isEmpty();
        assertThat(rule.evaluate(event(TransactionEventType.TRANSACTION_CREATED, TransactionType.TRANSFER, "60000")))
                .map(RiskFinding::severity).contains(AlertSeverity.MEDIUM);
        assertThat(rule.evaluate(event(TransactionEventType.TRANSACTION_CREATED, TransactionType.WITHDRAWAL, "250000")))
                .map(RiskFinding::severity).contains(AlertSeverity.HIGH);
    }

    @Test
    void largeAmount_ignoresDepositsAndNonCreatedEvents() {
        LargeAmountRule rule = new LargeAmountRule(props);
        assertThat(rule.appliesTo(event(TransactionEventType.TRANSACTION_CREATED, TransactionType.DEPOSIT, "999999")))
                .isFalse();
        assertThat(rule.appliesTo(event(TransactionEventType.TRANSACTION_SUCCESSFUL, TransactionType.TRANSFER, "999999")))
                .isFalse();
    }

    @Test
    void highVelocity_triggersAboveLimit() {
        BankTransactionRepository repo = mock(BankTransactionRepository.class);
        when(repo.countByInitiatedBy_IdAndCreatedAtAfter(eq(1L), any())).thenReturn(5L, 6L);
        HighVelocityRule rule = new HighVelocityRule(repo, props);
        TransactionEvent e = event(TransactionEventType.TRANSACTION_CREATED, TransactionType.TRANSFER, "10");
        assertThat(rule.evaluate(e)).isEmpty();      // 5 = limit, not above
        assertThat(rule.evaluate(e)).isPresent();    // 6 > limit
    }

    @Test
    void repeatedFailures_triggersAtThreshold() {
        BankTransactionRepository repo = mock(BankTransactionRepository.class);
        when(repo.countByInitiatedBy_IdAndStatusAndCreatedAtAfter(eq(1L), eq(TransactionStatus.FAILED), any()))
                .thenReturn(3L);
        RepeatedFailuresRule rule = new RepeatedFailuresRule(repo, props);
        TransactionEvent failed = event(TransactionEventType.TRANSACTION_FAILED, TransactionType.WITHDRAWAL, "10");
        assertThat(rule.appliesTo(failed)).isTrue();
        assertThat(rule.evaluate(failed)).isPresent();
    }

    @Test
    void rapidSameBeneficiary_isHighSeverity() {
        BankTransactionRepository txRepo = mock(BankTransactionRepository.class);
        AccountRepository accountRepo = mock(AccountRepository.class);
        when(accountRepo.findIdByAccountNumber("FT1000000000")).thenReturn(Optional.of(10L));
        when(accountRepo.findIdByAccountNumber("FT1000000001")).thenReturn(Optional.of(11L));
        when(txRepo.countBySourceAccount_IdAndDestinationAccount_IdAndTypeAndCreatedAtAfter(
                eq(10L), eq(11L), eq(TransactionType.TRANSFER), any())).thenReturn(3L);
        RapidSameBeneficiaryRule rule = new RapidSameBeneficiaryRule(txRepo, accountRepo, props);
        assertThat(rule.evaluate(event(TransactionEventType.TRANSACTION_CREATED, TransactionType.TRANSFER, "100")))
                .map(RiskFinding::severity).contains(AlertSeverity.HIGH);
    }
}
