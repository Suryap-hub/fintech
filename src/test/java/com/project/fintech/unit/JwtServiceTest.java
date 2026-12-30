package com.project.fintech.unit;

import com.project.fintech.config.JwtProperties;
import com.project.fintech.security.JwtService;
import com.project.fintech.security.UserPrincipal;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "dGVzdC1vbmx5LWtleS10ZXN0LW9ubHkta2V5LXRlc3Qtb25seS1rZXktMTIzNDU2";
    private static final String OTHER_SECRET = "b3RoZXIta2V5LW90aGVyLWtleS1vdGhlci1rZXktb3RoZXIta2V5LTEyMzQ1Njc4";

    private final UserPrincipal user = new UserPrincipal(42L, "surya@example.com", "hash", true,
            List.of(new SimpleGrantedAuthority("ROLE_USER")));

    private JwtService service(String secret, Duration ttl) {
        return new JwtService(new JwtProperties(secret, ttl, Duration.ofDays(7), "fintech-api"));
    }

    @Test
    void generatedToken_canBeParsed_withSubjectRolesAndJti() {
        JwtService jwt = service(SECRET, Duration.ofMinutes(15));
        JwtService.AccessToken token = jwt.generateAccessToken(user);

        Claims claims = jwt.parse(token.token());
        assertThat(claims.getSubject()).isEqualTo("42");
        assertThat(claims.getId()).isEqualTo(token.jti());
        assertThat(JwtService.roles(claims)).containsExactly("ROLE_USER");
    }

    @Test
    void expiredToken_isRejected() {
        JwtService jwt = service(SECRET, Duration.ofSeconds(-5));
        String token = jwt.generateAccessToken(user).token();
        assertThatThrownBy(() -> jwt.parse(token)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void tokenSignedWithAnotherKey_isRejected() {
        String foreign = service(OTHER_SECRET, Duration.ofMinutes(15)).generateAccessToken(user).token();
        assertThatThrownBy(() -> service(SECRET, Duration.ofMinutes(15)).parse(foreign))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void tamperedToken_isRejected() {
        JwtService jwt = service(SECRET, Duration.ofMinutes(15));
        String token = jwt.generateAccessToken(user).token();
        String tampered = token.substring(0, token.length() - 4) + (token.endsWith("AAAA") ? "BBBB" : "AAAA");
        assertThatThrownBy(() -> jwt.parse(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void weakOrMissingSecret_failsFastAtStartup() {
        assertThatThrownBy(() -> service("", Duration.ofMinutes(15))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service("c2hvcnQ=", Duration.ofMinutes(15))) // "short"
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }
}
