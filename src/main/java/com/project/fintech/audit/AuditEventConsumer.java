package com.project.fintech.audit;

import com.project.fintech.entity.AuditAction;
import com.project.fintech.kafka.EventJson;
import com.project.fintech.kafka.FraudAlertEvent;
import com.project.fintech.kafka.TransactionEvent;
import com.project.fintech.kafka.TransactionEventType;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** "Audit service": records the outcome of every money movement and every risk alert. */
@Component
public class AuditEventConsumer {

    private final EventJson json;
    private final AuditService auditService;

    public AuditEventConsumer(EventJson json, AuditService auditService) {
        this.json = json;
        this.auditService = auditService;
    }

    @KafkaListener(topics = "${app.kafka.topics.transaction-events}", groupId = "audit-service")
    public void onTransactionEvent(String payload) {
        TransactionEvent e = json.read(payload, TransactionEvent.class);
        if (e.eventType() == TransactionEventType.TRANSACTION_CREATED) {
            return; // the final outcome (SUCCESSFUL / FAILED) is what we audit
        }
        AuditAction action = switch (e.transactionType()) {
            case DEPOSIT -> AuditAction.DEPOSIT;
            case WITHDRAWAL -> AuditAction.WITHDRAWAL;
            case TRANSFER -> AuditAction.TRANSFER;
        };
        String details = "status=" + (e.eventType() == TransactionEventType.TRANSACTION_SUCCESSFUL ? "SUCCESS" : "FAILED")
                + ", amount=" + e.amount() + " " + e.currency()
                + (e.sourceAccountNumber() != null ? ", from=" + e.sourceAccountNumber() : "")
                + (e.destinationAccountNumber() != null ? ", to=" + e.destinationAccountNumber() : "")
                + (e.failureReason() != null ? ", reason=" + e.failureReason() : "");
        auditService.recordFromEvent(e.eventId(), e.initiatedByUserId(), action, "TRANSACTION",
                e.transactionId().toString(), details, e.correlationId());
    }

    @KafkaListener(topics = "${app.kafka.topics.fraud-alerts}", groupId = "audit-service")
    public void onFraudAlert(String payload) {
        FraudAlertEvent e = json.read(payload, FraudAlertEvent.class);
        auditService.recordFromEvent(e.eventId(), null, AuditAction.FRAUD_ALERT_CREATED, "FRAUD_ALERT",
                String.valueOf(e.alertId()), e.ruleCode() + " (" + e.severity() + ") on transaction "
                        + e.transactionId() + ": " + e.details(), e.correlationId());
    }
}
