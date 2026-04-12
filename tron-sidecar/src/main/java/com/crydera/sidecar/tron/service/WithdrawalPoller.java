package com.crydera.sidecar.tron.service;

import com.crydera.sidecar.tron.chain.TronClient;
import com.crydera.sidecar.tron.domain.WithdrawalTx;
import com.crydera.sidecar.tron.messaging.EventEnvelope;
import com.crydera.sidecar.tron.repo.WithdrawalTxRepository;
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
public class WithdrawalPoller {

    private final WithdrawalTxRepository withdrawalTxRepo;
    private final TronClient tronClient;
    private final OutboxWriter outbox;

    @Value("${tron.poll.min-confirmations:3}")
    private int minConfirmations;

    @Scheduled(fixedDelayString = "${tron.poll.interval-ms:15000}")
    public void tick() {
        long head;
        try {
            head = tronClient.getLatestBlockNumber();
        } catch (IOException e) {
            log.warn("cannot fetch head block for withdrawal confirmations: {}", e.getMessage());
            return;
        }

        List<WithdrawalTx> active = withdrawalTxRepo.findByStatusIn(List.of(WithdrawalTx.Status.BROADCAST));
        for (WithdrawalTx tx : active) {
            try {
                pollOne(tx, head);
            } catch (Exception e) {
                log.warn("withdrawal poll failed for {}: {}", tx.getTxHash(), e.getMessage());
            }
        }
    }

    @Transactional
    public void pollOne(WithdrawalTx tx, long head) throws IOException {
        TronClient.TxStatus status = tronClient.getTransactionStatus(tx.getTxHash());
        tx.setLastPolledAt(Instant.now());

        if (!status.found()) {
            withdrawalTxRepo.save(tx);
            return;
        }

        if (status.failed()) {
            tx.setStatus(WithdrawalTx.Status.FAILED);
            tx.setFailureReason(status.failureReason());
            tx.setBlockNumber(status.blockNumber() > 0 ? status.blockNumber() : null);
            withdrawalTxRepo.save(tx);
            return;
        }

        long blockNumber = status.blockNumber();
        if (blockNumber <= 0) {
            withdrawalTxRepo.save(tx);
            return;
        }

        tx.setBlockNumber(blockNumber);
        long confirmations = Math.max(0, head - blockNumber);
        if (confirmations < minConfirmations) {
            withdrawalTxRepo.save(tx);
            return;
        }

        tx.setStatus(WithdrawalTx.Status.CONFIRMED);
        tx.setConfirmedAt(Instant.now());
        withdrawalTxRepo.save(tx);
        outbox.write(outbox.envelope(
                EventEnvelope.Type.WITHDRAWAL_CONFIRMED,
                tx.getPaymentId(),
                new EventEnvelope.WithdrawalPayload(tx.getTxHash(), tx.getStatus().name())
        ));
    }
}
