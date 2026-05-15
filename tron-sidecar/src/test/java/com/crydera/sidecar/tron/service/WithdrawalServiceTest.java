package com.crydera.sidecar.tron.service;

import com.crydera.sidecar.tron.chain.TronClient;
import com.crydera.sidecar.tron.domain.DepositAddress;
import com.crydera.sidecar.tron.domain.WithdrawalTx;
import com.crydera.sidecar.tron.messaging.CommandEnvelope;
import com.crydera.sidecar.tron.messaging.EventEnvelope;
import com.crydera.sidecar.tron.repo.DepositAddressRepository;
import com.crydera.sidecar.tron.repo.WithdrawalTxRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WithdrawalServiceTest {

    @Mock
    private OutboxWriter outbox;
    @Mock
    private TronClient tronClient;
    @Mock
    private DepositAddressRepository depositAddressRepo;
    @Mock
    private WithdrawalTxRepository withdrawalTxRepo;

    @InjectMocks
    private WithdrawalService service;

    @Test
    void handleBroadcastsAndPersistsWithdrawal() throws IOException {
        UUID paymentId = UUID.randomUUID();
        DepositAddress sender = DepositAddress.builder()
                .address("TF17BgPaZYbz8oxbjhriubPDsA7ArKoLX3")
                .privateKey("abcd1234")
                .build();
        CommandEnvelope.InitiateWithdrawalPayload payload =
                new CommandEnvelope.InitiateWithdrawalPayload(sender.getAddress(), "TUe6BwpA7sVTDKaJQoia7FWZpC9sK8WM2t", "12.345678", "USDT");

        when(withdrawalTxRepo.findByPaymentId(paymentId)).thenReturn(Optional.empty());
        when(depositAddressRepo.findByAddress(sender.getAddress())).thenReturn(Optional.of(sender));
        when(tronClient.broadcastUsdtTransfer(
                eq(sender.getAddress()),
                eq(sender.getPrivateKey()),
                eq(payload.toAddress()),
                eq(new BigDecimal(payload.amount()))
        )).thenReturn("tx-123");
        when(withdrawalTxRepo.save(any(WithdrawalTx.class))).thenAnswer(invocation -> invocation.getArgument(0));

        when(outbox.envelope(eq(EventEnvelope.Type.WITHDRAWAL_BROADCAST), eq(paymentId), any()))
                .thenAnswer(invocation -> new EventEnvelope(
                        EventEnvelope.Type.WITHDRAWAL_BROADCAST,
                        UUID.randomUUID(),
                        paymentId,
                        "TRON",
                        invocation.getArgument(2)
                ));

        WithdrawalService.BroadcastResult result = service.handle(paymentId, payload);

        assertEquals("tx-123", result.txHash());
        assertEquals("BROADCAST", result.status());

        ArgumentCaptor<WithdrawalTx> txCaptor = ArgumentCaptor.forClass(WithdrawalTx.class);
        verify(withdrawalTxRepo).save(txCaptor.capture());
        assertEquals("tx-123", txCaptor.getValue().getTxHash());
        assertEquals(new BigDecimal("12.345678"), txCaptor.getValue().getAmount());
        assertEquals(WithdrawalTx.Status.BROADCAST, txCaptor.getValue().getStatus());

        verify(outbox).write(any(EventEnvelope.class));
    }

    @Test
    void handleGrpcReturnsExistingRowWithoutSecondBroadcast() {
        UUID paymentId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        WithdrawalTx existing = WithdrawalTx.builder()
                .paymentId(paymentId)
                .txHash("existing-hash")
                .status(WithdrawalTx.Status.CONFIRMED)
                .build();

        when(withdrawalTxRepo.findByPaymentId(paymentId)).thenReturn(Optional.of(existing));

        WithdrawalService.BroadcastResult result = service.handleGrpc(
                paymentId,
                walletId.toString(),
                "TUe6BwpA7sVTDKaJQoia7FWZpC9sK8WM2t",
                "1.5",
                "USDT"
        );

        assertEquals("existing-hash", result.txHash());
        assertEquals("CONFIRMED", result.status());
        verifyNoInteractions(tronClient);
        verify(depositAddressRepo, never()).findByAllocatedTo(any());
    }

    @Test
    void handleRejectsUnsupportedCurrency() {
        UUID paymentId = UUID.randomUUID();
        CommandEnvelope.InitiateWithdrawalPayload payload =
                new CommandEnvelope.InitiateWithdrawalPayload("TF17BgPaZYbz8oxbjhriubPDsA7ArKoLX3", "TUe6BwpA7sVTDKaJQoia7FWZpC9sK8WM2t", "10", "TRX");

        assertThrows(IllegalArgumentException.class, () -> service.handle(paymentId, payload));
    }
}
