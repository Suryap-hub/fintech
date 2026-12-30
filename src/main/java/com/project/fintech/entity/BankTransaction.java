package com.project.fintech.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A money movement (deposit, withdrawal or transfer). Named BankTransaction to avoid
 * confusion with database transactions (@Transactional).
 */
@Entity
@Table(name = "transactions")
public class BankTransaction extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Public, unguessable transaction ID. The numeric id is never exposed in the API. */
    @Column(nullable = false, unique = true, updatable = false)
    private UUID reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_account_id", updatable = false)
    private Account sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_account_id", updatable = false)
    private Account destinationAccount;

    @Column(nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3, updatable = false)
    private CurrencyCode currency;

    @Column(length = 255, updatable = false)
    private String description;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "initiated_by", nullable = false, updatable = false)
    private User initiatedBy;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected BankTransaction() {
        // for JPA
    }

    public BankTransaction(TransactionType type, Account sourceAccount, Account destinationAccount,
                           BigDecimal amount, CurrencyCode currency, String description, User initiatedBy) {
        this.reference = UUID.randomUUID();
        this.type = type;
        this.status = TransactionStatus.PENDING;
        this.sourceAccount = sourceAccount;
        this.destinationAccount = destinationAccount;
        this.amount = amount;
        this.currency = currency;
        this.description = description;
        this.initiatedBy = initiatedBy;
    }

    // ---- State machine: only legal transitions are possible ----

    public void markProcessing() {
        requireStatus(TransactionStatus.PENDING);
        this.status = TransactionStatus.PROCESSING;
    }

    public void markSuccess() {
        requireStatus(TransactionStatus.PROCESSING);
        this.status = TransactionStatus.SUCCESS;
        this.completedAt = Instant.now();
    }

    public void markFailed(FailureReason reason) {
        if (status.isTerminal()) {
            throw new IllegalStateException("Transaction " + reference + " is already " + status);
        }
        this.status = TransactionStatus.FAILED;
        this.failureReason = reason.name();
        this.completedAt = Instant.now();
    }

    private void requireStatus(TransactionStatus expected) {
        if (status != expected) {
            throw new IllegalStateException(
                    "Transaction " + reference + " must be " + expected + " but is " + status);
        }
    }

    public Long getId() {
        return id;
    }

    public UUID getReference() {
        return reference;
    }

    public TransactionType getType() {
        return type;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public Account getSourceAccount() {
        return sourceAccount;
    }

    public Account getDestinationAccount() {
        return destinationAccount;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public CurrencyCode getCurrency() {
        return currency;
    }

    public String getDescription() {
        return description;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public User getInitiatedBy() {
        return initiatedBy;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
