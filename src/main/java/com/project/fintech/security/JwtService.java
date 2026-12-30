package com.project.fintech.security;

import com.project.fintech.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * Issues and verifies short-lived access tokens (JWT, HMAC-SHA256).
 * The token proves who the caller is without a server-side session (stateless), and
 * carries a unique id (jti) so a single token can be revoked on logout.
 */
@Service
public class JwtService {

    public static final String ROLES_CLAIM = "roles";
    public static final String EMAIL_CLAIM = "email";

    private final SecretKey key;
    private final Duration accessTokenTtl;
    private final String issuer;

    public JwtService(JwtProperties properties) {
        this.key = buildKey(properties.secret());
        this.accessTokenTtl = properties.accessTokenTtl();
        this.issuer = properties.issuer();
    }

    private static SecretKey buildKey(String base64Secret) {
        if (base64Secret == null || base64Secret.isBlank()) {
            throw new IllegalStateException(
                    "JWT_SECRET is not set. Copy .env.example to .env and set a Base64 secret of at least 32 bytes.");
        }
        byte[] bytes;
        try {
            bytes = Decoders.BASE64.decode(base64Secret.trim());
        } catch (RuntimeException e) {
            throw new IllegalStateException("JWT_SECRET must be Base64 encoded", e);
        }
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET must decode to at least 32 bytes (256 bits) for HS256");
        }
        return Keys.hmacShaKeyFor(bytes);
    }

    public AccessToken generateAccessToken(UserPrincipal user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(accessTokenTtl);
        String jti = UUID.randomUUID().toString();
        String token = Jwts.builder()
                .id(jti)
                .issuer(issuer)
                .subject(String.valueOf(user.getId()))
                .claim(EMAIL_CLAIM, user.getEmail())
                .claim(ROLES_CLAIM, user.roleNames())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();
        return new AccessToken(token, jti, expiresAt);
    }

    /**
     * Verifies signature, expiry and issuer. Throws JwtException if anything is wrong.
     */
    public Claims parse(String token) throws JwtException {
        return Jwts.parser()
                .verifyWith(key)
                .requireIssuer(issuer)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public Duration getAccessTokenTtl() {
        return accessTokenTtl;
    }

    @SuppressWarnings("unchecked")
    public static List<String> roles(Claims claims) {
        Object roles = claims.get(ROLES_CLAIM);
        return roles instanceof List<?> list ? (List<String>) list : List.of();
    }

    public record AccessToken(String token, String jti, Instant expiresAt) {
    }
}
