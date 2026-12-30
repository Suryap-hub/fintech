package com.project.fintech.exception;

/** Maps to HTTP 409 (duplicate email, idempotency key in progress, concurrent modification). */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
