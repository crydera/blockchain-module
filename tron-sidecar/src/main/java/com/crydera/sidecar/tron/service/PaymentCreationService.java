package com.crydera.sidecar.tron.service;

import com.crydera.sidecar.tron.domain.DepositAddress;
import com.crydera.sidecar.tron.domain.PaymentWatch;
import com.crydera.sidecar.tron.messaging.CommandEnvelope;
import com.crydera.sidecar.tron.messaging.EventEnvelope;
import com.crydera.sidecar.tron.repo.DepositAddressRepository;
import com.crydera.sidecar.tron.repo.PaymentWatchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentCreationService {

    private final DepositAddressRepository addressRepo;
    private final PaymentWatchRepository watchRepo;
    private final AddressAllocator allocator;
    private final OutboxWriter outbox;

    @Transactional
    public void handle(UUID paymentId, CommandEnvelope.CreatePaymentPayload p) {
        if (watchRepo.findByPaymentId(paymentId).isPresent()) {
            log.debug("payment {} already has a watch, skipping", paymentId);
            return;
        }

        DepositAddress addr = bindAddress(paymentId, p.address());

        Instant expiresAt = p.ttlSeconds() != null ? Instant.now().plusSeconds(p.ttlSeconds()) : null;
        PaymentWatch watch = watchRepo.save(PaymentWatch.builder()
                .paymentId(paymentId)
                .address(addr.getAddress())
                .expectedAmount(new BigDecimal(p.amount()))
                .currency(p.currency())
                .status(PaymentWatch.Status.WAITING)
                .expiresAt(expiresAt)
                .build());

        outbox.write(outbox.envelope(
                EventEnvelope.Type.PAYMENT_CREATED,
                paymentId,
                new EventEnvelope.PaymentCreatedPayload(
                        watch.getAddress(),
                        watch.getExpectedAmount().toPlainString(),
                        watch.getCurrency(),
                        expiresAt != null ? expiresAt.getEpochSecond() : null
                )
        ));
    }

    private DepositAddress bindAddress(UUID paymentId, String preAllocatedAddress) {
        if (preAllocatedAddress != null && !preAllocatedAddress.isBlank()) {
            DepositAddress existing = addressRepo.findByAddress(preAllocatedAddress).orElse(null);
            if (existing != null) {
                if (existing.getAllocatedTo() == null) {
                    existing.setAllocatedTo(paymentId);
                    existing.setAllocatedAt(Instant.now());
                    existing = addressRepo.save(existing);
                }
                return existing;
            }
            
            return addressRepo.save(DepositAddress.builder()
                    .address(preAllocatedAddress)
                    .hdPath("external")
                    .allocatedTo(paymentId)
                    .allocatedAt(Instant.now())
                    .build());
        }
        return allocator.allocate(paymentId);
    }
}
