package com.luxeretail.order.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.UUID;

@Component
public class PaymentClient {

    private final RestClient restClient;

    public PaymentClient(
            RestClient.Builder builder,
            @Value("${services.payment.base-url:http://localhost:8084}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public PaymentResponse processPayment(
            UUID orderId,
            Long customerId,
            BigDecimal amount) {

        PaymentRequest request = new PaymentRequest(
                orderId.toString(),
                customerId,
                amount,
                "LKR"
        );

        return restClient.post()
                .uri("/api/payments/process")
                .body(request)
                .retrieve()
                .body(PaymentResponse.class);
    }

    public record PaymentRequest(
            String orderId,
            Long customerId,
            BigDecimal amount,
            String currency
    ) {}

    public record PaymentResponse(
            String id,
            String orderId,
            Long customerId,
            BigDecimal amount,
            String currency,
            String status,
            String gatewayReference,
            String message
    ) {}
}
