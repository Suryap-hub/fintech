package com.project.fintech.redis;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * Fast layer of the idempotency design (PostgreSQL is the durable layer).
 *
 * idem:{userId}:{key} = "PROCESSING|{hash}"            while the first request runs (SET NX, short TTL)
 *                     = "COMPLETED|{hash}|{txId}"      afterwards (TTL = replay window)
 *
 * Redis answers retries and concurrent duplicates in ~1 ms without touching the database. Every method
 * degrades gracefully: if Redis is down, the database unique constraint still guarantees correctness.
 */
@Component
public class RedisIdempotencyStore {

    private static final Logger log = LoggerFactory.getLogger(RedisIdempotencyStore.class);

    private final StringRedisTemplate redis;

    public RedisIdempotencyStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public Optional<Entry> get(Long userId, String key) {
        try {
            return Optional.ofNullable(redis.opsForValue().get(redisKey(userId, key))).map(Entry::parse);
        } catch (RuntimeException e) {
            log.warn("Redis unavailable for idempotency lookup: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** SET NX: returns false if another request with the same key is already running. */
    public boolean tryLock(Long userId, String key, String requestHash, Duration ttl) {
        try {
            Boolean ok = redis.opsForValue().setIfAbsent(redisKey(userId, key), "PROCESSING|" + requestHash, ttl);
            return Boolean.TRUE.equals(ok);
        } catch (RuntimeException e) {
            log.warn("Redis unavailable for idempotency lock, relying on database constraint: {}", e.getMessage());
            return true;
        }
    }

    public void complete(Long userId, String key, String requestHash, Long transactionId, Duration ttl) {
        try {
            redis.opsForValue().set(redisKey(userId, key), "COMPLETED|" + requestHash + "|" + transactionId, ttl);
        } catch (RuntimeException e) {
            log.warn("Redis unavailable, idempotency result only stored in database: {}", e.getMessage());
        }
    }

    public void release(Long userId, String key) {
        try {
            redis.delete(redisKey(userId, key));
        } catch (RuntimeException e) {
            log.warn("Redis unavailable, idempotency lock will expire by TTL: {}", e.getMessage());
        }
    }

    private static String redisKey(Long userId, String key) {
        return "idem:" + userId + ":" + key;
    }

    public record Entry(boolean completed, String requestHash, Long transactionId) {

        static Entry parse(String value) {
            String[] parts = value.split("\\|");
            boolean completed = "COMPLETED".equals(parts[0]);
            return new Entry(completed, parts.length > 1 ? parts[1] : "",
                    completed && parts.length > 2 ? Long.valueOf(parts[2]) : null);
        }
    }
}
