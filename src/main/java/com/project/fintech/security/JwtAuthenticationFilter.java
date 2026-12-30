package com.project.fintech.security;

import com.project.fintech.redis.RedisTokenStore;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Runs once per request: reads "Authorization: Bearer <jwt>", verifies it and, if valid,
 * puts the user into the SecurityContext. If the token is missing or invalid the request
 * continues unauthenticated, and Spring Security returns 401 for protected endpoints.
 *
 * Not a Spring bean on purpose: it is created in SecurityConfig, so Spring Boot does not
 * also register it as a plain servlet filter (which would run it twice).
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String AUTH_ERROR_ATTRIBUTE = "fintech.authError";
    public static final String JTI_ATTRIBUTE = "fintech.jwt.jti";
    public static final String EXPIRES_AT_ATTRIBUTE = "fintech.jwt.expiresAt";

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
    private static final String BEARER = "Bearer ";

    private final JwtService jwtService;
    private final RedisTokenStore tokenStore;
    private final CustomUserDetailsService userDetailsService;

    public JwtAuthenticationFilter(JwtService jwtService, RedisTokenStore tokenStore,
                                   CustomUserDetailsService userDetailsService) {
        this.jwtService = jwtService;
        this.tokenStore = tokenStore;
        this.userDetailsService = userDetailsService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER)) {
            authenticate(request, header.substring(BEARER.length()).trim());
        }
        chain.doFilter(request, response);
    }

    private void authenticate(HttpServletRequest request, String token) {
        try {
            Claims claims = jwtService.parse(token);
            if (tokenStore.isAccessTokenDenylisted(claims.getId())) {
                request.setAttribute(AUTH_ERROR_ATTRIBUTE, "Token has been revoked");
                return;
            }
            Optional<UserPrincipal> user = userDetailsService.loadUserById(Long.valueOf(claims.getSubject()));
            if (user.isEmpty() || !user.get().isEnabled()) {
                request.setAttribute(AUTH_ERROR_ATTRIBUTE, "User account is not active");
                return;
            }
            UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                    user.get(), null, user.get().getAuthorities());
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
            request.setAttribute(JTI_ATTRIBUTE, claims.getId());
            request.setAttribute(EXPIRES_AT_ATTRIBUTE, claims.getExpiration().toInstant());
        } catch (ExpiredJwtException e) {
            request.setAttribute(AUTH_ERROR_ATTRIBUTE, "Access token has expired");
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Rejected JWT: {}", e.getMessage());
            request.setAttribute(AUTH_ERROR_ATTRIBUTE, "Invalid access token");
        }
    }
}
