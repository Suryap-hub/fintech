package com.project.fintech.kafka;

import com.project.fintech.config.KafkaTopicsProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes domain events AFTER the database change has been committed (the caller guarantees this),
 * so consumers never see an event for data that was rolled back.
 *
 * Message key = transaction id: all events of one transaction go to the same partition and are therefore
 * consumed in order (CREATED before SUCCESSFUL/FAILED).
 *
 * Known limitation (documented on purpose): if the app crashes between the DB commit and this send,
 * the event is lost. The production-grade fix is the Transactional Outbox pattern.
 */
@Component
public class EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(EventPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaTopicsProperties topics;
    private final EventJson json;

    public EventPublisher(KafkaTemplate<String, String> kafkaTemplate, KafkaTopicsProperties topics, EventJson json) {
        this.kafkaTemplate = kafkaTemplate;
        this.topics = topics;
        this.json = json;
    }

    public void publish(TransactionEvent event) {
        send(topics.transactionEvents(), event.transactionId().toString(), json.write(event), event.eventType().name());
    }

    public void publish(FraudAlertEvent event) {
        send(topics.fraudAlerts(), event.transactionId().toString(), json.write(event), "FRAUD_ALERT_CREATED");
    }

    private void send(String topic, String key, String payload, String type) {
        try {
            kafkaTemplate.send(topic, key, payload).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to publish {} for {} to {}: {}", type, key, topic, ex.getMessage());
                } else {
                    log.debug("Published {} for {} to {}-{}", type, key, topic, result.getRecordMetadata().partition());
                }
            });
        } catch (RuntimeException e) {
            // The money movement is already committed; an event failure must not turn it into an error response.
            log.error("Failed to publish {} for {} to {}: {}", type, key, topic, e.getMessage());
        }
    }
}
