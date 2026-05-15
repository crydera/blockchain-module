package com.crydera.sidecar.tron.service;

import com.crydera.sidecar.tron.domain.OutboxEvent;
import com.crydera.sidecar.tron.messaging.EventEnvelope;
import com.crydera.sidecar.tron.repo.OutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class OutboxWriter {

    private final OutboxEventRepository repo;
    private final ObjectMapper mapper;

    public void write(EventEnvelope envelope) {
        try {
            OutboxEvent row = OutboxEvent.builder()
                    .eventType(envelope.type().name())
                    .payload(mapper.writeValueAsString(envelope))
                    .build();
            repo.save(row);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot serialize outbox envelope", e);
        }
    }

    public EventEnvelope envelope(EventEnvelope.Type type, UUID paymentId, Object payload) {
        return new EventEnvelope(type, UUID.randomUUID(), paymentId, "TRON", payload);
    }
}
