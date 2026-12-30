package com.project.fintech.redis;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Fixed-window rate limiter: one counter per client per minute.
 * Why Redis: the counter must be shared by every app instance (an in-memory map would give each
 * instance its own limit) and it must expire automatically.
 * The Lua script makes INCR + EXPIRE atomic, so a crash between them cannot leave a key without expiry.
 */
@Component
public class RedisRateLimiter {

    private static final RedisScript<Long> INCREMENT_WITH_TTL = new DefaultRedisScript<>("""
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
              redis.call('EXPIRE', KEYS[1], ARGV[1])
            end
            return current
            """, Long.class);

    private final StringRedisTemplate redis;

    public RedisRateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public Result tryAcquire(String bucket, int limitPerMinute) {
        long epochMinute = Instant.now().getEpochSecond() / 60;
        String key = "rate:" + bucket + ":" + epochMinute;
        Long count = redis.execute(INCREMENT_WITH_TTL, List.of(key), "60");
        long used = count == null ? 0 : count;
        long secondsLeftInWindow = 60 - (Instant.now().getEpochSecond() % 60);
        return new Result(used <= limitPerMinute, limitPerMinute, Math.max(0, limitPerMinute - used), secondsLeftInWindow);
    }

    public record Result(boolean allowed, int limit, long remaining, long retryAfterSeconds) {
    }
}
