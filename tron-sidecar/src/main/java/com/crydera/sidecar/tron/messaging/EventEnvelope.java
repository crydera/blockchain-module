package com.crydera.sidecar.tron.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record EventEnvelope(
        Type type,
        UUID eventId,
        UUID paymentId,
        String network,    
        Object payload     
) {
    public enum Type {
        PAYMENT_CREATED,
        PAYMENT_DETECTED,
        PAYMENT_CONFIRMED,
        PAYMENT_EXPIRED,
        WITHDRAWAL_BROADCAST,
        WITHDRAWAL_CONFIRMED
    }

    public record PaymentCreatedPayload(String address, String expectedAmount, String currency, Long expiresAtEpochSec) {}
    public record PaymentStatusPayload(String address, String txHash, String amount, long confirmations) {}
    public record WithdrawalPayload(String txHash, String status) {}
}
