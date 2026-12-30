package com.project.fintech.unit;

import com.project.fintech.config.TransactionProperties;
import com.project.fintech.dto.transaction.WithdrawalRequest;
import com.project.fintech.entity.Account;
import com.project.fintech.entity.AccountType;
import com.project.fintech.entity.CurrencyCode;
import com.project.fintech.entity.FailureReason;
import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.entity.TransactionType;
import com.project.fintech.exception.BusinessRuleException;
import com.project.fintech.exception.ResourceNotFoundException;
import com.project.fintech.exception.TransactionFailedException;
import com.project.fintech.kafka.EventPublisher;
import com.project.fintech.kafka.TransactionEvent;
import com.project.fintech.kafka.TransactionEventType;
import com.project.fintech.repository.AccountRepository;
import com.project.fintech.service.AccountLookupService;
import com.project.fintech.service.IdempotencyService;
import com.project.fintech.service.LedgerService;
import com.project.fintech.service.TransactionMetrics;
import com.project.fintech.service.TransactionRecorder;
import com.project.fintech.service.TransactionService;
import com.project.fintech.service.TransactionSnapshot;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Tests the orchestration (states + events) with every collaborator mocked. */
class TransactionServiceTest {

    private AccountRepository accountRepository;
    private TransactionRecorder recorder;
    private LedgerService ledger;
    private EventPublisher publisher;
    private TransactionService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        accountRepository = mock(AccountRepository.class);
        recorder = mock(TransactionRecorder.class);
        ledger = mock(LedgerService.class);
        publisher = mock(EventPublisher.class);
        IdempotencyService idempotency = mock(IdempotencyService.class);
        // Idempotency wrapper just runs the action in these tests.
        when(idempotency.execute(anyLong(), anyString(), anyString(), any(), any())).thenAnswer(inv ->
                new IdempotencyService.IdempotentResult(((Supplier<TransactionSnapshot>) inv.getArgument(4)).get(), false));
        service = new TransactionService(accountRepository, mock(AccountLookupService.class), recorder, ledger,
                idempotency, publisher, new TransactionMetrics(new SimpleMeterRegistry()),
                new TransactionProperties(new BigDecimal("1000000.00")));

        Account account = new Account("FT1000000000", null, AccountType.SAVINGS, CurrencyCode.INR);
        when(accountRepository.findByIdAndUser_Id(1L, 5L)).thenReturn(Optional.of(account));
        when(recorder.createPending(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(snapshot(TransactionStatus.PENDING, null));
    }

    private static TransactionSnapshot snapshot(TransactionStatus status, String reason) {
        return new TransactionSnapshot(9L, UUID.randomUUID(), TransactionType.WITHDRAWAL, status, 1L, "FT1000000000",
                5L, null, null, null, new BigDecimal("100.00"), CurrencyCode.INR, null, reason, 5L,
                Instant.now(), null);
    }

    private List<TransactionEventType> publishedTypes(int expected) {
        ArgumentCaptor<TransactionEvent> captor = ArgumentCaptor.forClass(TransactionEvent.class);
        verify(publisher, times(expected)).publish(captor.capture());
        return captor.getAllValues().stream().map(TransactionEvent::eventType).toList();
    }

    @Test
    void success_publishesCreatedThenSuccessful() {
        when(ledger.execute(9L)).thenReturn(snapshot(TransactionStatus.SUCCESS, null));

        var result = service.withdraw(5L, "key-12345678", new WithdrawalRequest(1L, new BigDecimal("100"), null));

        assertThat(result.transaction().status()).isEqualTo(TransactionStatus.SUCCESS);
        verify(recorder).markProcessing(9L);
        assertThat(publishedTypes(2)).containsExactly(
                TransactionEventType.TRANSACTION_CREATED, TransactionEventType.TRANSACTION_SUCCESSFUL);
    }

    @Test
    void insufficientFunds_marksFailed_andPublishesFailed() {
        when(ledger.execute(9L)).thenThrow(new TransactionFailedException(FailureReason.INSUFFICIENT_FUNDS));
        when(recorder.markFailed(9L, FailureReason.INSUFFICIENT_FUNDS))
                .thenReturn(snapshot(TransactionStatus.FAILED, "INSUFFICIENT_FUNDS"));

        var result = service.withdraw(5L, "key-12345678", new WithdrawalRequest(1L, new BigDecimal("100"), null));

        assertThat(result.transaction().status()).isEqualTo(TransactionStatus.FAILED);
        assertThat(result.transaction().failureReason()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(publishedTypes(2)).containsExactly(
                TransactionEventType.TRANSACTION_CREATED, TransactionEventType.TRANSACTION_FAILED);
    }

    @Test
    void unexpectedError_marksSystemError_andRethrows() {
        when(ledger.execute(9L)).thenThrow(new IllegalStateException("db down"));
        when(recorder.markFailed(9L, FailureReason.SYSTEM_ERROR))
                .thenReturn(snapshot(TransactionStatus.FAILED, "SYSTEM_ERROR"));

        assertThatThrownBy(() -> service.withdraw(5L, "key-12345678",
                new WithdrawalRequest(1L, new BigDecimal("100"), null))).isInstanceOf(IllegalStateException.class);
        verify(recorder).markFailed(9L, FailureReason.SYSTEM_ERROR);
    }

    @Test
    void notMyAccount_is404_andNothingIsRecorded() {
        assertThatThrownBy(() -> service.withdraw(5L, "key-12345678",
                new WithdrawalRequest(99L, new BigDecimal("100"), null))).isInstanceOf(ResourceNotFoundException.class);
        verify(recorder, never()).createPending(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void amountAboveLimit_isRejected() {
        assertThatThrownBy(() -> service.withdraw(5L, "key-12345678",
                new WithdrawalRequest(1L, new BigDecimal("1000000.01"), null))).isInstanceOf(BusinessRuleException.class);
        verify(ledger, never()).execute(eq(9L));
    }
}
