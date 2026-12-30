package com.project.fintech.entity;

/** Business reasons a transaction can fail. Stored as the code in transactions.failure_reason. */
public enum FailureReason {
    INSUFFICIENT_FUNDS("Insufficient funds"),
    SOURCE_ACCOUNT_NOT_ACTIVE("Source account is not active"),
    DESTINATION_ACCOUNT_NOT_ACTIVE("Destination account is not active"),
    CURRENCY_MISMATCH("Source and destination accounts use different currencies"),
    PROCESSING_TIMEOUT("Transaction could not be completed in time"),
    SYSTEM_ERROR("Transaction failed due to a system error");

    private final String message;

    FailureReason(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
