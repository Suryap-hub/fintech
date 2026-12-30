package com.project.fintech.service;

import com.project.fintech.config.RequestContext;
import com.project.fintech.config.TransactionProperties;
import com.project.fintech.dto.transaction.DepositRequest;
import com.project.fintech.dto.transaction.TransferRequest;
import com.project.fintech.dto.transaction.WithdrawalRequest;
import com.project.fintech.entity.Account;
import com.project.fintech.entity.FailureReason;
import com.project.fintech.entity.TransactionType;
import com.project.fintech.exception.BusinessRuleException;
import com.project.fintech.exception.ResourceNotFoundException;
import com.project.fintech.exception.TransactionFailedException;
import com.project.fintech.kafka.EventPublisher;
import com.project.fintech.kafka.TransactionEvent;
import com.project.fintech.kafka.TransactionEventType;
import com.project.fintech.repository.AccountRepository;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Orchestrates a money movement. Deliberately NOT @Transactional itself: each step commits on its own.
 *
 *   validate -> PENDING (commit) -> event CREATED
 *            -> PROCESSING (commit)
 *            -> ledger: lock, move money, SUCCESS (one commit) -> event SUCCESSFUL
 *               or business failure -> rollback, FAILED (commit) -> event FAILED
 *
 * Events are published only after the corresponding commit, so Kafka consumers never see data that
 * was rolled back. The Idempotency-Key wrapper makes the whole flow safe to retry.
 */
@Service
public class TransactionService {

    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);

    private final AccountRepository accountRepository;
    private final AccountLookupService accountLookupService;
    private final TransactionRecorder recorder;
    private final LedgerService ledgerService;
    private final IdempotencyService idempotencyService;
    private final EventPublisher eventPublisher;
    private final TransactionMetrics metrics;
    private final TransactionProperties properties;

    public TransactionService(AccountRepository accountRepository, AccountLookupService accountLookupService,
                              TransactionRecorder recorder, LedgerService ledgerService,
                              IdempotencyService idempotencyService, EventPublisher eventPublisher,
                              TransactionMetrics metrics, TransactionProperties properties) {
        this.accountRepository = accountRepository;
        this.accountLookupService = accountLookupService;
        this.recorder = recorder;
        this.ledgerService = ledgerService;
        this.idempotencyService = idempotencyService;
        this.eventPublisher = eventPublisher;
        this.metrics = metrics;
        this.properties = properties;
    }

    public IdempotencyService.IdempotentResult deposit(Long userId, String idempotencyKey, DepositRequest request) {
        return idempotencyService.execute(userId, idempotencyKey, "DEPOSIT", request, () -> {
            Account account = findOwnedAccount(userId, request.accountId());
            BigDecimal amount = validAmount(request.amount());
            return process(TransactionType.DEPOSIT, null, account.getId(), amount, account, request.description(), userId);
        });
    }

    public IdempotencyService.IdempotentResult withdraw(Long userId, String idempotencyKey, WithdrawalRequest request) {
        return idempotencyService.execute(userId, idempotencyKey, "WITHDRAWAL", request, () -> {
            Account account = findOwnedAccount(userId, request.accountId());
            BigDecimal amount = validAmount(request.amount());
            return process(TransactionType.WITHDRAWAL, account.getId(), null, amount, account, request.description(), userId);
        });
    }

    public IdempotencyService.IdempotentResult transfer(Long userId, String idempotencyKey, TransferRequest request) {
        return idempotencyService.execute(userId, idempotencyKey, "TRANSFER", request, () -> {
            Account source = findOwnedAccount(userId, request.sourceAccountId());
            Long destinationId = accountLookupService.findAccountId(request.destinationAccountNumber());
            if (destinationId == null) {
                throw new ResourceNotFoundException("Destination account not found");
            }
            if (destinationId.equals(source.getId())) {
                throw new BusinessRuleException("Source and destination accounts must be different");
            }
            BigDecimal amount = validAmount(request.amount());
            return process(TransactionType.TRANSFER, source.getId(), destinationId, amount, source,
                    request.description(), userId);
        });
    }

    private TransactionSnapshot process(TransactionType type, Long sourceId, Long destinationId, BigDecimal amount,
                                        Account currencyAccount, String description, Long userId) {
        Timer.Sample timer = metrics.start();

        TransactionSnapshot pending = recorder.createPending(type, sourceId, destinationId, amount,
                currencyAccount.getCurrency(), description, userId);
        publish(TransactionEventType.TRANSACTION_CREATED, pending);

        TransactionSnapshot result;
        try {
            recorder.markProcessing(pending.id());
            result = ledgerService.execute(pending.id());
            publish(TransactionEventType.TRANSACTION_SUCCESSFUL, result);
        } catch (TransactionFailedException e) {
            // Business failure: the ledger rolled back, no money moved. Record why.
            result = recorder.markFailed(pending.id(), e.getReason());
            publish(TransactionEventType.TRANSACTION_FAILED, result);
        } catch (RuntimeException e) {
            // Unexpected failure (e.g. lock timeout, DB error). The ledger rolled back; record and rethrow.
            log.error("Transaction {} failed unexpectedly", pending.reference(), e);
            TransactionSnapshot failed = recorder.markFailed(pending.id(), FailureReason.SYSTEM_ERROR);
            publish(TransactionEventType.TRANSACTION_FAILED, failed);
            metrics.completed(timer, failed);
            throw e;
        }
        metrics.completed(timer, result);
        log.info("Transaction {} {} {} {} -> {}", result.reference(), result.type(), result.amount(),
                result.currency(), result.status());
        return result;
    }

    private void publish(TransactionEventType type, TransactionSnapshot snapshot) {
        eventPublisher.publish(TransactionEvent.of(type, snapshot, RequestContext.correlationId()));
    }

    private Account findOwnedAccount(Long userId, Long accountId) {
        return accountRepository.findByIdAndUser_Id(accountId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found with id " + accountId));
    }

    private BigDecimal validAmount(BigDecimal amount) {
        if (amount.compareTo(properties.maxAmount()) > 0) {
            throw new BusinessRuleException("Amount exceeds the per-transaction limit of " + properties.maxAmount());
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }
}
