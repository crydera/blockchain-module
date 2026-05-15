package com.crydera.sidecar.tron.service;

import com.crydera.sidecar.tron.domain.PaymentWatch;
import com.crydera.sidecar.tron.messaging.EventEnvelope;
import com.crydera.sidecar.tron.repo.PaymentWatchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "trc20.simulator.enabled", havingValue = "true", matchIfMissing = true)
public class WatchSimulator {

    private final PaymentWatchRepository watchRepo;
    private final OutboxWriter outbox;

    @Value("${trc20.simulator.detect-after-seconds:8}")
    private long detectAfterSeconds;

    @Value("${trc20.simulator.confirm-after-seconds:8}")
    private long confirmAfterSeconds;

    @Scheduled(fixedDelayString = "${trc20.simulator.interval-ms:3000}",
               initialDelayString = "${trc20.simulator.initial-delay-ms:5000}")
    @Transactional
    public void tick() {
        List<PaymentWatch> active = watchRepo.findByStatusIn(
                List.of(PaymentWatch.Status.WAITING, PaymentWatch.Status.DETECTED));

        Instant now = Instant.now();
        for (PaymentWatch w : active) {
            try {
                advance(w, now);
            } catch (Exception e) {
                log.warn("simulator failed for watch {}: {}", w.getId(), e.getMessage());
            }
        }
    }

    private void advance(PaymentWatch w, Instant now) {
        
        if (w.getStatus() == PaymentWatch.Status.WAITING
                && w.getExpiresAt() != null
                && now.isAfter(w.getExpiresAt())) {
            w.setStatus(PaymentWatch.Status.EXPIRED);
            w.setLastPolledAt(now);
            watchRepo.save(w);
            outbox.write(outbox.envelope(
                    EventEnvelope.Type.PAYMENT_EXPIRED, w.getPaymentId(),
                    new EventEnvelope.PaymentStatusPayload(w.getAddress(), null, null, 0)
            ));
            log.info("[sim] EXPIRED payment={}", w.getPaymentId());
            return;
        }

        if (w.getStatus() == PaymentWatch.Status.WAITING
                && now.isAfter(w.getCreatedAt().plus(Duration.ofSeconds(detectAfterSeconds)))) {
            String fakeTxHash = "0xfake-" + w.getPaymentId();
            w.setStatus(PaymentWatch.Status.DETECTED);
            w.setDetectedTxHash(fakeTxHash);
            w.setDetectedAt(now);
            w.setLastPolledAt(now);
            watchRepo.save(w);
            outbox.write(outbox.envelope(
                    EventEnvelope.Type.PAYMENT_DETECTED, w.getPaymentId(),
                    new EventEnvelope.PaymentStatusPayload(
                            w.getAddress(), fakeTxHash, w.getExpectedAmount().toPlainString(), 0)
            ));
            log.info("[sim] DETECTED payment={} tx={}", w.getPaymentId(), fakeTxHash);
            return;
        }

        if (w.getStatus() == PaymentWatch.Status.DETECTED
                && w.getDetectedAt() != null
                && now.isAfter(w.getDetectedAt().plus(Duration.ofSeconds(confirmAfterSeconds)))) {
            w.setStatus(PaymentWatch.Status.CONFIRMED);
            w.setConfirmedAt(now);
            w.setLastPolledAt(now);
            watchRepo.save(w);
            outbox.write(outbox.envelope(
                    EventEnvelope.Type.PAYMENT_CONFIRMED, w.getPaymentId(),
                    new EventEnvelope.PaymentStatusPayload(
                            w.getAddress(), w.getDetectedTxHash(),
                            w.getExpectedAmount().toPlainString(), 19)
            ));
            log.info("[sim] CONFIRMED payment={}", w.getPaymentId());
        }
    }
}
