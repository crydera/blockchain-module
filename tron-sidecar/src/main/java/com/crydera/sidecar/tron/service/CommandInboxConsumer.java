package com.crydera.sidecar.tron.service;

import com.crydera.sidecar.tron.domain.InboxMessage;
import com.crydera.sidecar.tron.messaging.CommandEnvelope;
import com.crydera.sidecar.tron.repo.InboxMessageRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class CommandInboxConsumer {

    private final InboxMessageRepository inboxRepo;
    private final ObjectMapper mapper;
    private final PaymentCreationService paymentCreationService;
    private final WithdrawalService withdrawalService;

    @KafkaListener(topics = "${tron.commands-topic}", groupId = "${spring.kafka.consumer.group-id}")
    public void onMessage(String raw, Acknowledgment ack) {
        try {
            CommandEnvelope cmd = mapper.readValue(raw, CommandEnvelope.class);
            processOnce(cmd, raw);
            ack.acknowledge();
        } catch (Exception e) {
            log.error("failed to process command, will retry on redelivery: {}", e.getMessage(), e);
            
        }
    }

    @Transactional
    public void processOnce(CommandEnvelope cmd, String raw) {
        if (inboxRepo.existsByCommandId(cmd.commandId())) {
            log.debug("duplicate command {} — skipping", cmd.commandId());
            return;
        }
        InboxMessage row = inboxRepo.save(InboxMessage.builder()
                .commandId(cmd.commandId())
                .commandType(cmd.type().name())
                .payload(raw)
                .build());

        switch (cmd.type()) {
            case CREATE_PAYMENT -> paymentCreationService.handle(
                    cmd.paymentId(),
                    mapper.convertValue(cmd.payload(), CommandEnvelope.CreatePaymentPayload.class)
            );
            case INITIATE_WITHDRAWAL -> withdrawalService.handle(
                    cmd.paymentId(),
                    mapper.convertValue(cmd.payload(), CommandEnvelope.InitiateWithdrawalPayload.class)
            );
        }

        row.setProcessedAt(Instant.now());
    }
}
