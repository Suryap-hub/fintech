package com.project.fintech.service;

import com.project.fintech.config.IdempotencyProperties;
import com.project.fintech.dto.transaction.IdempotentRequest;
import com.project.fintech.entity.IdempotencyRecord;
import com.project.fintech.entity.IdempotencyStatus;
import com.project.fintech.exception.BadRequestException;
import com.project.fintech.exception.BusinessRuleException;
import com.project.fintech.exception.ConflictException;
import com.project.fintech.exception.ResourceNotFoundException;
import com.project.fintech.redis.RedisIdempotencyStore;
import com.project.fintech.repository.BankTransactionRepository;
import com.project.fintech.repository.IdempotencyRecordRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Makes money-moving POST requests safe to retry. A client sends a unique Idempotency-Key per logical
 * operation; sending it again (network timeout, double click) returns the ORIGINAL result instead of
 * moving money twice.
 *
 * Layers:
 * 1. Redis        - fast replay of finished requests and SET NX lock against concurrent duplicates.
 * 2. PostgreSQL   - UNIQUE(user_id, idempotency_key): the real guarantee, also when Redis is down or restarted.
 * 3. Request hash - the same key with a DIFFERENT request body is rejected (422), never silently replayed.
 */
@Service
public class IdempotencyService {

    public static final String HEADER = "Idempotency-Key";
    private static final Pattern VALID_KEY = Pattern.compile("^[A-Za-z0-9_.:-]{8,64}$");

    private final IdempotencyRecordRepository recordRepository;
    private final BankTransactionRepository transactionRepository;
    private final RedisIdempotencyStore redisStore;
    private final IdempotencyProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final TransactionMetrics metrics;

    public IdempotencyService(IdempotencyRecordRepository recordRepository,
                              BankTransactionRepository transactionRepository,
                              RedisIdempotencyStore redisStore, IdempotencyProperties properties,
                              TransactionTemplate transactionTemplate, TransactionMetrics metrics) {
        this.recordRepository = recordRepository;
        this.transactionRepository = transactionRepository;
        this.redisStore = redisStore;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.metrics = metrics;
    }

    public IdempotentResult execute(Long userId, String key, String operation, IdempotentRequest request,
                                    Supplier<TransactionSnapshot> action) {
        validateKey(key);
        String requestHash = sha256(operation + "#" + request.fingerprint());

        // 1. Fast path: Redis already knows this key.
        Optional<RedisIdempotencyStore.Entry> cached = redisStore.get(userId, key);
        if (cached.isPresent()) {
            RedisIdempotencyStore.Entry entry = cached.get();
            requireSameRequest(entry.requestHash(), requestHash);
            if (!entry.completed()) {
                throw inProgress();
            }
            return replay(entry.transactionId());
        }

        // 2. Durable path: the database knows this key (e.g. Redis was restarted).
        Optional<IdempotencyRecord> existing = recordRepository.findByUserIdAndIdempotencyKey(userId, key);
        if (existing.isPresent()) {
            IdempotencyRecord record = existing.get();
            requireSameRequest(record.getRequestHash(), requestHash);
            if (record.getStatus() == IdempotencyStatus.PROCESSING) {
                throw inProgress();
            }
            redisStore.complete(userId, key, requestHash, record.getTransactionId(), properties.replayCacheTtl());
            return replay(record.getTransactionId());
        }

        // 3. First time: lock in Redis, then claim the key in the database.
        if (!redisStore.tryLock(userId, key, requestHash, properties.lockTtl())) {
            throw inProgress();
        }
        IdempotencyRecord record;
        try {
            record = recordRepository.saveAndFlush(new IdempotencyRecord(userId, key, operation, requestHash));
        } catch (DataIntegrityViolationException e) {
            // Another request inserted the same key a moment ago (e.g. Redis was unavailable).
            throw inProgress();
        }

        // 4. Run the real operation.
        TransactionSnapshot result;
        try {
            result = action.get();
        } catch (RuntimeException e) {
            // Nothing (or only a FAILED record) was produced by a validation/system error:
            // free the key so the client can retry with the same key.
            recordRepository.deleteById(record.getId());
            redisStore.release(userId, key);
            throw e;
        }

        // 5. Remember the outcome (SUCCESS or FAILED) for future retries.
        Long recordId = record.getId();
        transactionTemplate.executeWithoutResult(status -> recordRepository.findById(recordId)
                .ifPresent(r -> r.complete(result.id())));
        redisStore.complete(userId, key, requestHash, result.id(), properties.replayCacheTtl());
        return new IdempotentResult(result, false);
    }

    private IdempotentResult replay(Long transactionId) {
        metrics.idempotentReplay();
        TransactionSnapshot snapshot = transactionTemplate.execute(status ->
                transactionRepository.findWithAccountsById(transactionId)
                        .map(TransactionSnapshot::of)
                        .orElseThrow(() -> new ResourceNotFoundException("Original transaction not found")));
        return new IdempotentResult(snapshot, true);
    }

    private static void validateKey(String key) {
        if (key == null || key.isBlank()) {
            throw new BadRequestException("Idempotency-Key header is required for this operation");
        }
        if (!VALID_KEY.matcher(key).matches()) {
            throw new BadRequestException(
                    "Idempotency-Key must be 8-64 characters: letters, digits, '-', '_', '.', ':' (a UUID works well)");
        }
    }

    private static void requireSameRequest(String storedHash, String requestHash) {
        if (!storedHash.equals(requestHash)) {
            throw new BusinessRuleException("Idempotency-Key was already used with a different request");
        }
    }

    private static ConflictException inProgress() {
        return new ConflictException("A request with this Idempotency-Key is already being processed");
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public record IdempotentResult(TransactionSnapshot transaction, boolean replayed) {
    }
}
