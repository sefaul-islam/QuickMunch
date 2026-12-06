package org.example.payment_service.client;

import lombok.extern.slf4j.Slf4j;
import org.example.payment_service.dto.OrderSummaryDTO;
import org.example.payment_service.exception.OrderNotFoundException;
import org.example.payment_service.exception.UpstreamServiceException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@Slf4j
public class OrderServiceClient {

    private final RestClient restClient;

    public OrderServiceClient(@Qualifier("orderServiceRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public OrderSummaryDTO getOrderForUser(Long orderId, String bearerToken) {
        try {
            OrderSummaryDTO order = restClient.get()
                    .uri("/api/orders/{orderId}", orderId)
                    .headers(headers -> headers.setBearerAuth(bearerToken))
                    .retrieve()
                    .onStatus(status -> status.value() == HttpStatus.NOT_FOUND.value(), (req, res) -> {
                        throw new OrderNotFoundException(orderId);
                    })
                    .onStatus(status -> status.value() == HttpStatus.FORBIDDEN.value()
                            || status.value() == HttpStatus.UNAUTHORIZED.value(), (req, res) -> {
                        throw new AccessDeniedException("Not authorized to access order " + orderId);
                    })
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        throw new UpstreamServiceException(
                                "Order service returned status " + res.getStatusCode().value() + " for order " + orderId
                        );
                    })
                    .body(OrderSummaryDTO.class);

            if (order == null) {
                throw new OrderNotFoundException(orderId);
            }
            return order;
        } catch (OrderNotFoundException | AccessDeniedException | UpstreamServiceException ex) {
            throw ex;
        } catch (RestClientException ex) {
            log.error("Failed to fetch order {} from order-service: {}", orderId, ex.getMessage());
            throw new UpstreamServiceException("Order service is currently unavailable", ex);
        }
    }
}
