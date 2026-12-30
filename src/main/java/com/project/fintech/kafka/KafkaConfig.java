package com.project.fintech.kafka;

import com.project.fintech.config.KafkaTopicsProperties;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Topics are created at startup (3 partitions = up to 3 consumers per group in parallel).
 * A consumer that keeps failing retries 3 times, 1 second apart, then the message is moved to a
 * ".DLT" (dead letter) topic so one bad message cannot block the partition forever.
 */
@Configuration
public class KafkaConfig {

    public static final String DLT_SUFFIX = ".DLT";
    private static final int PARTITIONS = 3;

    @Bean
    public NewTopic transactionEventsTopic(KafkaTopicsProperties topics) {
        return TopicBuilder.name(topics.transactionEvents()).partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    public NewTopic fraudAlertsTopic(KafkaTopicsProperties topics) {
        return TopicBuilder.name(topics.fraudAlerts()).partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    public NewTopic transactionEventsDlt(KafkaTopicsProperties topics) {
        return TopicBuilder.name(topics.transactionEvents() + DLT_SUFFIX).partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    public NewTopic fraudAlertsDlt(KafkaTopicsProperties topics) {
        return TopicBuilder.name(topics.fraudAlerts() + DLT_SUFFIX).partitions(PARTITIONS).replicas(1).build();
    }

    /** Spring Boot plugs this bean into every @KafkaListener container automatically. */
    @Bean
    public CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, ex) -> new TopicPartition(record.topic() + DLT_SUFFIX, record.partition()));
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 3));
        // A message that cannot even be parsed will never succeed: send it to the DLT immediately.
        handler.addNotRetryableExceptions(MalformedEventException.class);
        return handler;
    }
}
