package com.project.fintech.redis;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;

/**
 * Temporary authentication data in Redis. Why Redis: every entry has a natural expiry (TTL),
 * lookups happen on hot paths, and losing this data only forces a re-login - no money is involved.
 *
 * refresh:{sha256(token)}   -> userId          (TTL = refresh token lifetime)
 * user-refresh:{userId}     -> set of hashes   (so all sessions of a user can be revoked)
 * denylist:{jti}            -> "1"             (TTL = remaining access token lifetime; logout)
 *
 * Only a hash of the refresh token is stored, so a Redis dump does not leak usable tokens.
 */
@Component
public class RedisTokenStore {

    private static final String REFRESH = "refresh:";
    private static final String USER_REFRESH = "user-refresh:";
    private static final String DENYLIST = "denylist:";

    private final StringRedisTemplate redis;

    public RedisTokenStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void storeRefreshToken(Long userId, String rawToken, Duration ttl) {
        String hash = sha256(rawToken);
        redis.opsForValue().set(REFRESH + hash, String.valueOf(userId), ttl);
        redis.opsForSet().add(USER_REFRESH + userId, hash);
        redis.expire(USER_REFRESH + userId, ttl);
    }

    /**
     * Atomically reads AND deletes the token (GETDEL). A refresh token can therefore be used exactly once
     * (rotation): two parallel refresh calls with the same token cannot both succeed.
     */
    public Optional<Long> consumeRefreshToken(String rawToken) {
        String hash = sha256(rawToken);
        String userId = redis.opsForValue().getAndDelete(REFRESH + hash);
        if (userId == null) {
            return Optional.empty();
        }
        redis.opsForSet().remove(USER_REFRESH + userId, hash);
        return Optional.of(Long.valueOf(userId));
    }

    /** Logs the user out everywhere (password change, deactivation). */
    public void revokeAllRefreshTokens(Long userId) {
        Set<String> hashes = redis.opsForSet().members(USER_REFRESH + userId);
        if (hashes != null && !hashes.isEmpty()) {
            redis.delete(hashes.stream().map(h -> REFRESH + h).toList());
        }
        redis.delete(USER_REFRESH + userId);
    }

    public void denylistAccessToken(String jti, Duration remainingLifetime) {
        if (!remainingLifetime.isNegative() && !remainingLifetime.isZero()) {
            redis.opsForValue().set(DENYLIST + jti, "1", remainingLifetime);
        }
    }

    public boolean isAccessTokenDenylisted(String jti) {
        return Boolean.TRUE.equals(redis.hasKey(DENYLIST + jti));
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
