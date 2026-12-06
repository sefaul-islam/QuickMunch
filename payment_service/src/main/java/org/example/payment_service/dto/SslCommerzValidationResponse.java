package org.example.payment_service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record SslCommerzValidationResponse(
        String status,
        @JsonProperty("tran_id") String tranId,
        @JsonProperty("val_id") String valId,
        String amount,
        @JsonProperty("store_amount") String storeAmount,
        String currency,
        @JsonProperty("currency_type") String currencyType,
        @JsonProperty("currency_amount") String currencyAmount,
        @JsonProperty("bank_tran_id") String bankTranId,
        @JsonProperty("card_type") String cardType,
        @JsonProperty("card_brand") String cardBrand,
        @JsonProperty("tran_date") String tranDate,
        String error
) {
}
