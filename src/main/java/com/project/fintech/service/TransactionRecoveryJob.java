package com.project.fintech.service;

import com.project.fintech.entity.FailureReason;
import com.project.fintech.entity.IdempotencyStatus;
import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.kafka.EventPublisher;
import com.project.fintech.kafka.TransactionEvent;
import com.project.fintech.kafka.TransactionEventType;
import com.project.fintech.repository.BankTransactionRepository;
import com.project.fintech.repository.IdempotencyRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;

/**
 * Safety net for crashes: a transaction left in PENDING/PROCESSING (the app died mid-way) is marked FAILED
 * after 5 minutes. This is safe because the ledger step is a single DB transaction: if it did not commit,
 * no money moved. Also removes idempotency keys that were never completed and old keys past the replay window.
 *
 * With several app instances every instance runs this job; the row locks in TransactionRecorder make that
 * safe (a production system might use ShedLock so only one instance runs it).
 */
@Component
public class TransactionRecoveryJob {

    private static final Logger log = LoggerFactory.getLogger(TransactionRecoveryJob.class);
    private static final Duration STUCK_AFTER = Duration.ofMinutes(5);
    private static final Duration KEEP_IDEMPOTENCY_KEYS = Duration.ofDays(7);

    private final BankTransactionRepository transactionRepository;
    private final IdempotencyRecordRepository idempotencyRepository;
    private final TransactionRecorder recorder;
    private final EventPublisher eventPublisher;

    public TransactionRecoveryJob(BankTransactionRepository transactionRepository,
                                  IdempotencyRecordRepository idempotencyRepository,
                                  TransactionRecorder recorder, EventPublisher eventPublisher) {
        this.transactionRepository = transactionRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.recorder = recorder;
        this.eventPublisher = eventPublisher;
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    public void recover() {
        Instant cutoff = Instant.now().minus(STUCK_AFTER);
        List<Long> stuck = transactionRepository.findIdsByStatusInAndUpdatedAtBefore(
                EnumSet.of(TransactionStatus.PENDING, TransactionStatus.PROCESSING), cutoff);
        for (Long id : stuck) {
            try {
                TransactionSnapshot result = recorder.markFailed(id, FailureReason.PROCESSING_TIMEOUT);
                // It may have finished between the query and the lock; only report what this job changed.
                if (result.isFailed() && FailureReason.PROCESSING_TIMEOUT.name().equals(result.failureReason())) {
                    eventPublisher.publish(TransactionEvent.of(TransactionEventType.TRANSACTION_FAILED, result, null));
                    log.warn("Recovered stuck transaction {} -> FAILED", result.reference());
                }
            } catch (RuntimeException e) {
                log.error("Could not recover transaction id={}", id, e);
            }
        }
        int abandoned = idempotencyRepository.deleteByStatusAndUpdatedAtBefore(IdempotencyStatus.PROCESSING, cutoff);
        int expired = idempotencyRepository.deleteByStatusAndUpdatedAtBefore(IdempotencyStatus.COMPLETED,
                Instant.now().minus(KEEP_IDEMPOTENCY_KEYS));
        if (abandoned + expired > 0) {
            log.info("Removed {} abandoned and {} expired idempotency keys", abandoned, expired);
        }
    }
}
