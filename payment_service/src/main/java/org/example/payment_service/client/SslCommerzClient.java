package org.example.payment_service.client;

import lombok.extern.slf4j.Slf4j;
import org.example.payment_service.config.SslCommerzProperties;
import org.example.payment_service.dto.SslCommerzSessionRequest;
import org.example.payment_service.dto.SslCommerzSessionResponse;
import org.example.payment_service.dto.SslCommerzValidationResponse;
import org.example.payment_service.exception.PaymentGatewayException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.json.JsonMapper;

import java.math.RoundingMode;

@Component
@Slf4j
public class SslCommerzClient {

    private static final String SESSION_INIT_PATH = "/gwprocess/v4/api.php";
    private static final String VALIDATION_PATH = "/validator/api/validationserverAPI.php";

    private final RestClient restClient;
    private final SslCommerzProperties properties;
    private final JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();

    public SslCommerzClient(
            @Qualifier("sslCommerzRestClient") RestClient restClient,
            SslCommerzProperties properties
    ) {
        this.restClient = restClient;
        this.properties = properties;
    }

    public SslCommerzSessionResponse initiateSession(SslCommerzSessionRequest request) {
        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
        formData.add("store_id", properties.storeId());
        formData.add("store_passwd", properties.storePassword());
        formData.add("total_amount", request.totalAmount().setScale(2, RoundingMode.HALF_UP).toPlainString());
        formData.add("currency", request.currency());
        formData.add("tran_id", request.tranId());
        formData.add("success_url", request.successUrl());
        formData.add("fail_url", request.failUrl());
        formData.add("cancel_url", request.cancelUrl());
        formData.add("ipn_url", request.ipnUrl());
        formData.add("shipping_method", "NO");
        formData.add("product_name", request.productName());
        formData.add("product_category", "Food");
        formData.add("product_profile", "general");
        formData.add("cus_name", request.customerName());
        formData.add("cus_email", request.customerEmail());
        formData.add("cus_add1", request.customerAddress());
        formData.add("cus_city", request.customerCity());
        formData.add("cus_country", request.customerCountry());
        formData.add("cus_phone", request.customerPhone());

        try {
            String rawResponse = restClient.post()
                    .uri(SESSION_INIT_PATH)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formData)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        throw new PaymentGatewayException(
                                "SSLCommerz session initiation failed with HTTP " + res.getStatusCode().value()
                        );
                    })
                    .body(String.class);

            if (rawResponse == null || rawResponse.isBlank()) {
                throw new PaymentGatewayException("SSLCommerz returned an empty session response");
            }
            return jsonMapper.readValue(rawResponse, SslCommerzSessionResponse.class);
        } catch (PaymentGatewayException ex) {
            throw ex;
        } catch (RestClientException ex) {
            log.error("SSLCommerz session initiation network error for tranId={}: {}", request.tranId(), ex.getMessage());
            throw new PaymentGatewayException("Unable to reach SSLCommerz payment gateway", ex);
        } catch (RuntimeException ex) {
            log.error("Failed to parse SSLCommerz session response for tranId={}: {}", request.tranId(), ex.getMessage());
            throw new PaymentGatewayException("Invalid response received from SSLCommerz session API", ex);
        }
    }

    public SslCommerzValidationResponse validateTransaction(String valId) {
        try {
            String rawResponse = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path(VALIDATION_PATH)
                            .queryParam("val_id", valId)
                            .queryParam("store_id", properties.storeId())
                            .queryParam("store_passwd", properties.storePassword())
                            .queryParam("format", "json")
                            .build())
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        throw new PaymentGatewayException(
                                "SSLCommerz validation API returned HTTP " + res.getStatusCode().value()
                        );
                    })
                    .body(String.class);

            if (rawResponse == null || rawResponse.isBlank()) {
                throw new PaymentGatewayException("SSLCommerz returned an empty validation response");
            }
            return jsonMapper.readValue(rawResponse, SslCommerzValidationResponse.class);
        } catch (PaymentGatewayException ex) {
            throw ex;
        } catch (RestClientException ex) {
            log.error("SSLCommerz validation API network error for valId={}: {}", valId, ex.getMessage());
            throw new PaymentGatewayException("Unable to reach SSLCommerz validation API", ex);
        } catch (RuntimeException ex) {
            log.error("Failed to parse SSLCommerz validation response for valId={}: {}", valId, ex.getMessage());
            throw new PaymentGatewayException("Invalid response received from SSLCommerz validation API", ex);
        }
    }
}
