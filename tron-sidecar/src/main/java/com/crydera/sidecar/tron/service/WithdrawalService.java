package com.crydera.sidecar.tron.service;

import com.crydera.sidecar.tron.chain.TronClient;
import com.crydera.sidecar.tron.domain.DepositAddress;
import com.crydera.sidecar.tron.domain.WithdrawalTx;
import com.crydera.sidecar.tron.messaging.CommandEnvelope;
import com.crydera.sidecar.tron.messaging.EventEnvelope;
import com.crydera.sidecar.tron.repo.DepositAddressRepository;
import com.crydera.sidecar.tron.repo.WithdrawalTxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class WithdrawalService {

    private final OutboxWriter outbox;
    private final TronClient tronClient;
    private final DepositAddressRepository depositAddressRepo;
    private final WithdrawalTxRepository withdrawalTxRepo;

    @Transactional
    public BroadcastResult handle(UUID paymentId, CommandEnvelope.InitiateWithdrawalPayload p) {
        validateCurrency(p.currency());
        WithdrawalTx existing = withdrawalTxRepo.findByPaymentId(paymentId).orElse(null);
        if (existing != null) {
            return new BroadcastResult(existing.getTxHash(), existing.getStatus().name());
        }

        return initiate(
                paymentId,
                resolveSenderByAddress(p.fromAddress()),
                p.toAddress(),
                parseAmount(p.amount()),
                p.currency()
        );
    }

    @Transactional
    public BroadcastResult handleGrpc(UUID paymentId,
                                      String fromWalletId,
                                      String toAddress,
                                      String amount,
                                      String currency) {
        validateCurrency(currency);
        WithdrawalTx existing = withdrawalTxRepo.findByPaymentId(paymentId).orElse(null);
        if (existing != null) {
            return new BroadcastResult(existing.getTxHash(), existing.getStatus().name());
        }

        return initiate(
                paymentId,
                resolveSenderByWalletIdOrAddress(fromWalletId),
                toAddress,
                parseAmount(amount),
                currency
        );
    }

    private BroadcastResult initiate(UUID paymentId,
                                     DepositAddress sender,
                                     String toAddress,
                                     BigDecimal amount,
                                     String currency) {
        String txHash;
        try {
            txHash = tronClient.broadcastUsdtTransfer(
                    sender.getAddress(),
                    sender.getPrivateKey(),
                    toAddress,
                    amount
            );
        } catch (IOException e) {
            throw new IllegalStateException("withdrawal broadcast failed: " + e.getMessage(), e);
        }

        log.info("withdrawal {} -> {} amount={} {} broadcasted: {}",
                sender.getAddress(), toAddress, amount, currency, txHash);

        WithdrawalTx row = WithdrawalTx.builder()
                .paymentId(paymentId)
                .fromAddress(sender.getAddress())
                .toAddress(toAddress)
                .amount(amount)
                .currency(currency)
                .txHash(txHash)
                .status(WithdrawalTx.Status.BROADCAST)
                .broadcastAt(Instant.now())
                .build();

        try {
            withdrawalTxRepo.save(row);
        } catch (DataIntegrityViolationException e) {
            WithdrawalTx duplicate = withdrawalTxRepo.findByPaymentId(paymentId)
                    .orElseThrow(() -> e);
            return new BroadcastResult(duplicate.getTxHash(), duplicate.getStatus().name());
        }

        outbox.write(outbox.envelope(
                EventEnvelope.Type.WITHDRAWAL_BROADCAST,
                paymentId,
                new EventEnvelope.WithdrawalPayload(txHash, row.getStatus().name())
        ));

        return new BroadcastResult(txHash, row.getStatus().name());
    }

    private DepositAddress resolveSenderByAddress(String fromAddress) {
        if (fromAddress == null || fromAddress.isBlank()) {
            throw new IllegalArgumentException("fromAddress is required");
        }
        return depositAddressRepo.findByAddress(fromAddress)
                .orElseThrow(() -> new IllegalArgumentException("unknown sender address: " + fromAddress));
    }

    private DepositAddress resolveSenderByWalletIdOrAddress(String fromWalletId) {
        if (fromWalletId == null || fromWalletId.isBlank()) {
            throw new IllegalArgumentException("fromWalletId is required");
        }

        try {
            UUID walletId = UUID.fromString(fromWalletId);
            return depositAddressRepo.findByAllocatedTo(walletId)
                    .orElseThrow(() -> new IllegalArgumentException("no address allocated for walletId: " + fromWalletId));
        } catch (IllegalArgumentException e) {
            if (looksLikeUuid(fromWalletId)) throw e;
            return depositAddressRepo.findByAddress(fromWalletId)
                    .orElseThrow(() -> new IllegalArgumentException("unknown sender wallet/address: " + fromWalletId));
        }
    }

    private BigDecimal parseAmount(String amount) {
        try {
            return new BigDecimal(amount);
        } catch (Exception e) {
            throw new IllegalArgumentException("invalid amount: " + amount, e);
        }
    }

    private void validateCurrency(String currency) {
        if (currency == null || currency.isBlank()) {
            throw new IllegalArgumentException("currency is required");
        }
        if (!"USDT".equalsIgnoreCase(currency)) {
            throw new IllegalArgumentException("unsupported currency: " + currency);
        }
    }

    private boolean looksLikeUuid(String value) {
        return value != null && value.matches("^[0-9a-fA-F-]{36}$");
    }

    public record BroadcastResult(String txHash, String status) {}
}
