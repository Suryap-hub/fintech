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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/** Output of the SIMULATED rule-based risk engine. Not a real fraud-detection model. */
@Entity
@Table(name = "fraud_alerts")
public class FraudAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", nullable = false, updatable = false)
    private BankTransaction transaction;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "rule_code", nullable = false, length = 50, updatable = false)
    private String ruleCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private AlertSeverity severity;

    @Column(nullable = false, length = 500, updatable = false)
    private String details;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AlertStatus status = AlertStatus.OPEN;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected FraudAlert() {
        // for JPA
    }

    public FraudAlert(BankTransaction transaction, Long userId, String ruleCode,
                      AlertSeverity severity, String details) {
        this.transaction = transaction;
        this.userId = userId;
        this.ruleCode = ruleCode;
        this.severity = severity;
        this.details = details;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public void review(AlertStatus newStatus, Long adminId) {
        if (newStatus == AlertStatus.OPEN) {
            throw new IllegalArgumentException("An alert can only be marked REVIEWED or DISMISSED");
        }
        this.status = newStatus;
        this.reviewedBy = adminId;
        this.reviewedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public BankTransaction getTransaction() {
        return transaction;
    }

    public Long getUserId() {
        return userId;
    }

    public String getRuleCode() {
        return ruleCode;
    }

    public AlertSeverity getSeverity() {
        return severity;
    }

    public String getDetails() {
        return details;
    }

    public AlertStatus getStatus() {
        return status;
    }

    public Long getReviewedBy() {
        return reviewedBy;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
