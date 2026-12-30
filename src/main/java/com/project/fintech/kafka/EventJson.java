package com.project.fintech.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

/**
 * Events travel as plain JSON strings. Explicit (de)serialization with Spring's ObjectMapper keeps the
 * wire format readable and avoids Kafka JSON type headers that couple producer and consumer class names.
 */
@Component
public class EventJson {

    private final ObjectMapper objectMapper;

    public EventJson(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String write(Object event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize event " + event, e);
        }
    }

    public <T> T read(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new MalformedEventException("Cannot parse " + type.getSimpleName(), e);
        }
    }
}
