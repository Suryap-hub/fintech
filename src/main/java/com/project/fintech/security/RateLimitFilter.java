package com.project.fintech.security;

import com.project.fintech.config.RateLimitProperties;
import com.project.fintech.redis.RedisRateLimiter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Limits requests per minute. Runs after JWT authentication, so logged-in users are limited per user id
 * and anonymous callers per IP. Login/register/refresh have a stricter per-IP limit against brute force.
 *
 * If Redis is down the filter FAILS OPEN (lets requests through and logs a warning): losing rate limiting
 * for a while is better than taking the whole API down. A stricter system could choose to fail closed.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private final RedisRateLimiter rateLimiter;
    private final RateLimitProperties properties;
    private final SecurityErrorWriter errorWriter;
    private final MeterRegistry meterRegistry;

    public RateLimitFilter(RedisRateLimiter rateLimiter, RateLimitProperties properties,
                           SecurityErrorWriter errorWriter, MeterRegistry meterRegistry) {
        this.rateLimiter = rateLimiter;
        this.properties = properties;
        this.errorWriter = errorWriter;
        this.meterRegistry = meterRegistry;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !properties.enabled() || !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String bucket;
        int limit;
        if (request.getRequestURI().startsWith("/api/v1/auth/") && !request.getRequestURI().endsWith("/logout")) {
            bucket = "auth:ip:" + request.getRemoteAddr();
            limit = properties.authRequestsPerMinute();
        } else {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            bucket = auth != null && auth.getPrincipal() instanceof UserPrincipal user
                    ? "user:" + user.getId()
                    : "ip:" + request.getRemoteAddr();
            limit = properties.requestsPerMinute();
        }

        RedisRateLimiter.Result result;
        try {
            result = rateLimiter.tryAcquire(bucket, limit);
        } catch (RuntimeException e) {
            log.warn("Rate limiter unavailable, allowing request: {}", e.getMessage());
            chain.doFilter(request, response);
            return;
        }

        response.setHeader("X-RateLimit-Limit", String.valueOf(result.limit()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(result.remaining()));
        if (!result.allowed()) {
            meterRegistry.counter("fintech.ratelimit.rejected").increment();
            response.setHeader("Retry-After", String.valueOf(result.retryAfterSeconds()));
            errorWriter.write(response, 429, "Too many requests. Please retry after "
                    + result.retryAfterSeconds() + " seconds.");
            return;
        }
        chain.doFilter(request, response);
    }
}
