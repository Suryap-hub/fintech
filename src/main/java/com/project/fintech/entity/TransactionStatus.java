package com.project.fintech.entity;

/**
 * Lifecycle: PENDING -> PROCESSING -> SUCCESS, or PENDING -> PROCESSING -> FAILED.
 * SUCCESS and FAILED are terminal.
 */
public enum TransactionStatus {
    PENDING, PROCESSING, SUCCESS, FAILED;

    public boolean isTerminal() {
        return this == SUCCESS || this == FAILED;
    }
}
