package com.project.fintech.notification;

import com.project.fintech.entity.AlertSeverity;
import com.project.fintech.entity.NotificationChannel;
import com.project.fintech.entity.TransactionType;
import com.project.fintech.kafka.EventJson;
import com.project.fintech.kafka.FraudAlertEvent;
import com.project.fintech.kafka.TransactionEvent;
import com.project.fintech.kafka.TransactionEventType;
import com.project.fintech.entity.FailureReason;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;

/**
 * "Notification service": consumes events asynchronously. Sending emails/SMS is slow and can fail;
 * doing it here instead of inside the transfer request keeps payments fast and independent of providers.
 */
@Component
public class NotificationEventConsumer {

    private static final Set<NotificationChannel> ALL = NotificationService.allChannels();
    private static final Set<NotificationChannel> IN_APP_AND_EMAIL =
            EnumSet.of(NotificationChannel.IN_APP, NotificationChannel.EMAIL);

    private final EventJson json;
    private final NotificationService notificationService;

    public NotificationEventConsumer(EventJson json, NotificationService notificationService) {
        this.json = json;
        this.notificationService = notificationService;
    }

    @KafkaListener(topics = "${app.kafka.topics.transaction-events}", groupId = "notification-service")
    public void onTransactionEvent(String payload) {
        TransactionEvent e = json.read(payload, TransactionEvent.class);
        String amount = MoneyFormatter.format(e.amount(), e.currency());

        if (e.eventType() == TransactionEventType.TRANSACTION_SUCCESSFUL) {
            switch (e.transactionType()) {
                case DEPOSIT -> notificationService.notify(e.destinationUserId(), e.eventId(), ALL,
                        "Deposit successful", amount + " deposited to " + e.destinationAccountNumber() + ".");
                case WITHDRAWAL -> notificationService.notify(e.sourceUserId(), e.eventId(), ALL,
                        "Withdrawal successful", amount + " withdrawn from " + e.sourceAccountNumber() + ".");
                case TRANSFER -> {
                    notificationService.notify(e.sourceUserId(), e.eventId(), ALL, "Transfer successful",
                            amount + " transferred successfully to " + e.destinationAccountNumber() + ".");
                    notificationService.notify(e.destinationUserId(), e.eventId(), ALL, "Money received",
                            amount + " received in " + e.destinationAccountNumber()
                                    + " from " + e.sourceAccountNumber() + ".");
                }
            }
        } else if (e.eventType() == TransactionEventType.TRANSACTION_FAILED) {
            notificationService.notify(e.initiatedByUserId(), e.eventId(), IN_APP_AND_EMAIL,
                    label(e.transactionType()) + " failed",
                    label(e.transactionType()) + " of " + amount + " failed: " + reason(e.failureReason()) + ".");
        }
    }

    @KafkaListener(topics = "${app.kafka.topics.fraud-alerts}", groupId = "notification-service")
    public void onFraudAlert(String payload) {
        FraudAlertEvent e = json.read(payload, FraudAlertEvent.class);
        if (e.severity() == AlertSeverity.HIGH) {
            notificationService.notify(e.userId(), e.eventId(), IN_APP_AND_EMAIL, "Unusual activity",
                    "We noticed unusual activity on your account. If this was not you, please contact support.");
        }
    }

    private static String label(TransactionType type) {
        return switch (type) {
            case DEPOSIT -> "Deposit";
            case WITHDRAWAL -> "Withdrawal";
            case TRANSFER -> "Transfer";
        };
    }

    private static String reason(String failureReason) {
        try {
            return FailureReason.valueOf(failureReason).message().toLowerCase();
        } catch (RuntimeException ex) {
            return "unknown reason";
        }
    }
}
