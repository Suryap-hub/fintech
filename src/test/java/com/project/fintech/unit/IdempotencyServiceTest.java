package com.project.fintech.unit;

import com.project.fintech.config.IdempotencyProperties;
import com.project.fintech.dto.transaction.DepositRequest;
import com.project.fintech.entity.CurrencyCode;
import com.project.fintech.entity.IdempotencyRecord;
import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.entity.TransactionType;
import com.project.fintech.exception.BadRequestException;
import com.project.fintech.exception.BusinessRuleException;
import com.project.fintech.exception.ConflictException;
import com.project.fintech.redis.RedisIdempotencyStore;
import com.project.fintech.repository.BankTransactionRepository;
import com.project.fintech.repository.IdempotencyRecordRepository;
import com.project.fintech.service.IdempotencyService;
import com.project.fintech.service.TransactionMetrics;
import com.project.fintech.service.TransactionSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pure unit test with Mockito: no Spring, no database, no Redis. */
class IdempotencyServiceTest {

    private static final String KEY = "key-12345678";

    private IdempotencyRecordRepository records;
    private RedisIdempotencyStore redis;
    private IdempotencyService service;
    private final DepositRequest request = new DepositRequest(1L, new BigDecimal("100.00"), "test");

    @BeforeEach
    void setUp() {
        records = mock(IdempotencyRecordRepository.class);
        redis = mock(RedisIdempotencyStore.class);
        TransactionTemplate txTemplate = mock(TransactionTemplate.class);
        service = new IdempotencyService(records, mock(BankTransactionRepository.class), redis,
                new IdempotencyProperties(Duration.ofSeconds(30), Duration.ofHours(24)), txTemplate,
                mock(TransactionMetrics.class));
        when(redis.get(anyLong(), anyString())).thenReturn(Optional.empty());
        when(redis.tryLock(anyLong(), anyString(), anyString(), any())).thenReturn(true);
        when(records.findByUserIdAndIdempotencyKey(anyLong(), anyString())).thenReturn(Optional.empty());
        when(records.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private static TransactionSnapshot snapshot() {
        return new TransactionSnapshot(7L, UUID.randomUUID(), TransactionType.DEPOSIT, TransactionStatus.SUCCESS,
                null, null, null, 1L, "FT1000000000", 1L, new BigDecimal("100.00"), CurrencyCode.INR, "test",
                null, 1L, Instant.now(), Instant.now());
    }

    @Test
    void missingOrInvalidKey_isRejectedBeforeAnyWork() {
        Supplier<TransactionSnapshot> action = () -> { throw new AssertionError("must not run"); };
        assertThatThrownBy(() -> service.execute(1L, null, "DEPOSIT", request, action))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.execute(1L, "short", "DEPOSIT", request, action))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void firstRequest_runsActionOnce() {
        AtomicInteger calls = new AtomicInteger();
        IdempotencyService.IdempotentResult result = service.execute(1L, KEY, "DEPOSIT", request, () -> {
            calls.incrementAndGet();
            return snapshot();
        });
        assertThat(calls.get()).isEqualTo(1);
        assertThat(result.replayed()).isFalse();
        verify(redis).complete(eq(1L), eq(KEY), anyString(), eq(7L), any());
    }

    @Test
    void requestAlreadyRunning_returnsConflict() {
        when(redis.get(1L, KEY)).thenReturn(Optional.empty());
        when(redis.tryLock(anyLong(), anyString(), anyString(), any())).thenReturn(false);
        assertThatThrownBy(() -> service.execute(1L, KEY, "DEPOSIT", request, IdempotencyServiceTest::snapshot))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void sameKeyDifferentBody_isRejected() {
        IdempotencyRecord stored = new IdempotencyRecord(1L, KEY, "DEPOSIT", "some-other-hash");
        stored.complete(7L);
        when(records.findByUserIdAndIdempotencyKey(1L, KEY)).thenReturn(Optional.of(stored));
        assertThatThrownBy(() -> service.execute(1L, KEY, "DEPOSIT", request, IdempotencyServiceTest::snapshot))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void actionThrows_keyIsReleasedSoClientCanRetry() {
        assertThatThrownBy(() -> service.execute(1L, KEY, "DEPOSIT", request, () -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);
        verify(records).deleteById(any());
        verify(redis).release(1L, KEY);
        verify(redis, never()).complete(anyLong(), anyString(), anyString(), anyLong(), any());
    }
}
