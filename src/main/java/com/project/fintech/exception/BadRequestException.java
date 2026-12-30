package com.project.fintech.exception;

/** Maps to HTTP 400 for invalid input that bean validation cannot express. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
