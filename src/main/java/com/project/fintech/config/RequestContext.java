package com.project.fintech.config;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Helpers to read request-scoped values (client IP, correlation ID) from anywhere. */
public final class RequestContext {

    public static final String CORRELATION_ID = "correlationId";

    private RequestContext() {
    }

    public static String correlationId() {
        return MDC.get(CORRELATION_ID);
    }

    /**
     * The TCP peer address. X-Forwarded-For is deliberately NOT trusted: any client can set it,
     * which would let attackers bypass IP rate limits. Behind a real proxy, configure
     * server.forward-headers-strategy instead.
     */
    public static String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            return request.getRemoteAddr();
        }
        return null;
    }
}
