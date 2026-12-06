package org.example.payment_service.client;

import org.example.payment_service.config.SslCommerzProperties;
import org.example.payment_service.dto.SslCommerzSessionRequest;
import org.example.payment_service.dto.SslCommerzSessionResponse;
import org.example.payment_service.dto.SslCommerzValidationResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SslCommerzClientTest {

    private MockRestServiceServer mockServer;
    private SslCommerzClient sslCommerzClient;

    @BeforeEach
    void setUp() {
        SslCommerzProperties properties = new SslCommerzProperties(
                "test-store",
                "test-pass",
                true,
                "https://sandbox.sslcommerz.com",
                "https://api.quickmunch.test",
                "BDT",
                2000,
                5000
        );
        RestClient.Builder builder = RestClient.builder().baseUrl(properties.resolveBaseUrl());
        mockServer = MockRestServiceServer.bindTo(builder).build();
        sslCommerzClient = new SslCommerzClient(builder.build(), properties);
    }

    @Test
    void initiateSession_postsFormDataAndParsesJsonEvenWithTextHtmlContentType() {
        String responseJson = """
                {
                  "status": "SUCCESS",
                  "failedreason": "",
                  "sessionkey": "SESS-KEY-123",
                  "GatewayPageURL": "https://sandbox.sslcommerz.com/EasyCheckOut/SESS-KEY-123"
                }
                """;

        mockServer.expect(requestTo("https://sandbox.sslcommerz.com/gwprocess/v4/api.php"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().string(containsString("store_id=test-store")))
                .andExpect(content().string(containsString("store_passwd=test-pass")))
                .andExpect(content().string(containsString("total_amount=450.00")))
                .andExpect(content().string(containsString("tran_id=QMP123456")))
                .andRespond(withSuccess(responseJson, MediaType.TEXT_HTML));

        SslCommerzSessionResponse response = sslCommerzClient.initiateSession(new SslCommerzSessionRequest(
                "QMP123456",
                new BigDecimal("450.00"),
                "BDT",
                "https://api.quickmunch.test/api/payments/sslcommerz/success?token=t1",
                "https://api.quickmunch.test/api/payments/sslcommerz/fail?token=t1",
                "https://api.quickmunch.test/api/payments/sslcommerz/cancel?token=t1",
                "https://api.quickmunch.test/api/payments/sslcommerz/ipn?token=t1",
                "QuickMunch Order QM-1",
                "Alice",
                "alice@example.com",
                "01700000000",
                "Dhaka",
                "Dhaka",
                "Bangladesh"
        ));

        mockServer.verify();
        assertEquals("SUCCESS", response.status());
        assertEquals("SESS-KEY-123", response.sessionKey());
        assertEquals("https://sandbox.sslcommerz.com/EasyCheckOut/SESS-KEY-123", response.gatewayPageUrl());
    }

    @Test
    void validateTransaction_callsValidationEndpointAndParsesResponse() {
        String responseJson = """
                {
                  "status": "VALID",
                  "tran_id": "QMP123456",
                  "val_id": "VAL-789",
                  "amount": "450.00",
                  "store_amount": "438.75",
                  "currency": "BDT",
                  "currency_type": "BDT",
                  "bank_tran_id": "BANK-789",
                  "card_type": "VISA",
                  "card_brand": "VISA"
                }
                """;

        mockServer.expect(requestTo(
                        "https://sandbox.sslcommerz.com/validator/api/validationserverAPI.php?val_id=VAL-789&store_id=test-store&store_passwd=test-pass&format=json"
                ))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(responseJson, MediaType.TEXT_PLAIN));

        SslCommerzValidationResponse response = sslCommerzClient.validateTransaction("VAL-789");

        mockServer.verify();
        assertEquals("VALID", response.status());
        assertEquals("QMP123456", response.tranId());
        assertEquals("VAL-789", response.valId());
        assertEquals("450.00", response.amount());
        assertEquals("BDT", response.currency());
    }
}
