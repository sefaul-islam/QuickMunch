package org.example.payment_service.dto;

public record SslCommerzCallbackPayload(
        String tranId,
        String valId,
        String status,
        String amount,
        String currency,
        String bankTranId,
        String cardType,
        String cardBrand,
        String error,
        String callbackToken
) {
}
