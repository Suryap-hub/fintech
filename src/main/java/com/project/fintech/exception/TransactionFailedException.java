package com.project.fintech.exception;

import com.project.fintech.entity.FailureReason;

/**
 * Thrown inside the ledger when a money movement must not happen (e.g. insufficient funds).
 * It rolls back the database transaction; the orchestrator then records the transaction as FAILED.
 */
public class TransactionFailedException extends RuntimeException {

    private final FailureReason reason;

    public TransactionFailedException(FailureReason reason) {
        super(reason.message());
        this.reason = reason;
    }

    public FailureReason getReason() {
        return reason;
    }
}
