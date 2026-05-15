package com.crydera.sidecar.tron.service;

import com.crydera.sidecar.tron.domain.PaymentWatch;
import com.crydera.sidecar.tron.domain.ProcessedTransfer;
import com.crydera.sidecar.tron.messaging.EventEnvelope;
import com.crydera.sidecar.tron.repo.PaymentWatchRepository;
import com.crydera.sidecar.tron.repo.ProcessedTransferRepository;
import com.crydera.sidecar.tron.chain.TronClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "trc20.real-poller.enabled", havingValue = "true")
public class ChainPoller {

    private final PaymentWatchRepository watchRepo;
    private final ProcessedTransferRepository processedRepo;
    private final TronClient tronClient;
    private final OutboxWriter outbox;

    @Value("${tron.poll.min-confirmations:19}")
    private int minConfirmations;

    @Scheduled(fixedDelayString = "${tron.poll.interval-ms:15000}")
    public void tick() {
        long head;
        try {
            head = tronClient.getLatestBlockNumber();
        } catch (IOException e) {
            log.warn("cannot fetch head block: {}", e.getMessage());
            return;
        }

        List<PaymentWatch> active = watchRepo.findByStatusIn(
                List.of(PaymentWatch.Status.WAITING, PaymentWatch.Status.DETECTED));

        for (PaymentWatch w : active) {
            try {
                pollOne(w, head);
            } catch (Exception e) {
                log.warn("poll failed for watch {}: {}", w.getId(), e.getMessage());
            }
        }
    }

    @Transactional
    public void pollOne(PaymentWatch w, long head) throws IOException {
        
        if (w.getStatus() == PaymentWatch.Status.WAITING
                && w.getExpiresAt() != null
                && Instant.now().isAfter(w.getExpiresAt())) {
            w.setStatus(PaymentWatch.Status.EXPIRED);
            watchRepo.save(w);
            outbox.write(outbox.envelope(
                    EventEnvelope.Type.PAYMENT_EXPIRED,
                    w.getPaymentId(),
                    new EventEnvelope.PaymentStatusPayload(w.getAddress(), null, null, 0)));
            return;
        }

        long since = w.getLastPolledAt() != null
                ? w.getLastPolledAt().toEpochMilli()
                : w.getCreatedAt().toEpochMilli();
        List<TronClient.Trc20Transfer> transfers = tronClient.getTrc20Transfers(w.getAddress(), since);

        for (TronClient.Trc20Transfer t : transfers) {
            if (processedRepo.existsByTxHashAndLogIndex(t.txHash(), 0)) continue;
            
            if (t.amount().compareTo(w.getExpectedAmount()) != 0) continue;

            processedRepo.save(ProcessedTransfer.builder()
                    .txHash(t.txHash()).logIndex(0).watchId(w.getId()).build());

            if (w.getStatus() == PaymentWatch.Status.WAITING) {
                long detectedBlock = 0L;
                try {
                    detectedBlock = tronClient.getTransactionBlockNumber(t.txHash());
                } catch (IOException ex) {
                    log.debug("could not fetch block number for {}: {}", t.txHash(), ex.getMessage());
                }
                w.setStatus(PaymentWatch.Status.DETECTED);
                w.setDetectedTxHash(t.txHash());
                w.setDetectedBlock(detectedBlock > 0 ? detectedBlock : null);
                w.setDetectedAt(Instant.now());
                outbox.write(outbox.envelope(
                        EventEnvelope.Type.PAYMENT_DETECTED,
                        w.getPaymentId(),
                        new EventEnvelope.PaymentStatusPayload(w.getAddress(), t.txHash(), t.amount().toPlainString(), 0)));
            }
        }

        if (w.getStatus() == PaymentWatch.Status.DETECTED) {
            long confirmations = confirmationsFor(w, head);
            if (confirmations >= minConfirmations) {
                w.setStatus(PaymentWatch.Status.CONFIRMED);
                w.setConfirmedAt(Instant.now());
                outbox.write(outbox.envelope(
                        EventEnvelope.Type.PAYMENT_CONFIRMED,
                        w.getPaymentId(),
                        new EventEnvelope.PaymentStatusPayload(
                                w.getAddress(),
                                w.getDetectedTxHash(),
                                w.getExpectedAmount().toPlainString(),
                                confirmations)));
            }
        }

        w.setLastPolledAt(Instant.now());
        watchRepo.save(w);
    }

    private long confirmationsFor(PaymentWatch w, long head) {
        if (w.getDetectedBlock() != null && w.getDetectedBlock() > 0 && head > 0) {
            return Math.max(0, head - w.getDetectedBlock());
        }
        if (w.getDetectedAt() == null) return 0;
        long secondsSince = Instant.now().getEpochSecond() - w.getDetectedAt().getEpochSecond();
        return secondsSince / 3;
    }

}
