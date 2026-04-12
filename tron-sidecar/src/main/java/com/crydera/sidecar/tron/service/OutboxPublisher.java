package com.crydera.sidecar.tron.service;

import com.crydera.sidecar.tron.domain.OutboxEvent;
import com.crydera.sidecar.tron.repo.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxPublisher {

    private final OutboxEventRepository repo;
    private final KafkaTemplate<String, String> kafka;

    @Value("${tron.events-topic}")
    private String eventsTopic;

    @Value("${tron.outbox.batch-size:100}")
    private int batchSize;

    @Scheduled(fixedDelayString = "${tron.outbox.interval-ms:1000}")
    @Transactional
    public void flush() {
        List<OutboxEvent> batch = repo.lockBatchForPublish(PageRequest.of(0, batchSize));
        if (batch.isEmpty()) return;

        for (OutboxEvent e : batch) {
            try {
                kafka.send(eventsTopic, e.getPayload()).get();  
                e.setPublishedAt(Instant.now());
            } catch (Exception ex) {
                e.setAttempts(e.getAttempts() + 1);
                e.setLastError(ex.getClass().getSimpleName() + ": " + ex.getMessage());
                log.warn("outbox publish failed for {} (attempt {}): {}", e.getId(), e.getAttempts(), ex.getMessage());
                
            }
        }
    }
}
