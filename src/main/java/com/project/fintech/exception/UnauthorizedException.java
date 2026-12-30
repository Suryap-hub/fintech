package com.project.fintech.exception;

/** Maps to HTTP 401 (bad credentials, invalid refresh token). */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
