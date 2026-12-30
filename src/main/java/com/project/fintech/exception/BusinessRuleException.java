package com.project.fintech.exception;

/** Maps to HTTP 422: the request is well-formed but breaks a business rule. */
public class BusinessRuleException extends RuntimeException {

    public BusinessRuleException(String message) {
        super(message);
    }
}
