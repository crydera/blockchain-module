package com.crydera.sidecar.tron.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CommandEnvelope(
        Type type,
        UUID commandId,
        UUID paymentId,
        JsonNode payload
) {
    public enum Type { CREATE_PAYMENT, INITIATE_WITHDRAWAL }

    public record CreatePaymentPayload(
            String address,       
            String amount,        
            String currency,      
            Long ttlSeconds       
    ) {}

    public record InitiateWithdrawalPayload(
            String fromAddress,
            String toAddress,
            String amount,
            String currency
    ) {}
}
