package com.project.fintech.risk;

import com.project.fintech.kafka.EventJson;
import com.project.fintech.kafka.EventPublisher;
import com.project.fintech.kafka.FraudAlertEvent;
import com.project.fintech.kafka.TransactionEvent;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.List;

/** "Risk service": its own consumer group, so it receives every transaction event independently. */
@Component
public class RiskEventConsumer {

    private final EventJson json;
    private final RiskEngine riskEngine;
    private final EventPublisher publisher;

    public RiskEventConsumer(EventJson json, RiskEngine riskEngine, EventPublisher publisher) {
        this.json = json;
        this.riskEngine = riskEngine;
        this.publisher = publisher;
    }

    @KafkaListener(topics = "${app.kafka.topics.transaction-events}", groupId = "risk-engine")
    public void onTransactionEvent(String payload) {
        TransactionEvent event = json.read(payload, TransactionEvent.class);
        if (event.correlationId() != null) {
            MDC.put("correlationId", event.correlationId());
        }
        try {
            List<FraudAlertEvent> alerts = riskEngine.assess(event); // DB transaction commits here
            alerts.forEach(publisher::publish);
        } finally {
            MDC.remove("correlationId");
        }
    }
}
