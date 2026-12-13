package com.luxeretail.payment.dto;

import com.luxeretail.payment.model.Payment;
import com.luxeretail.payment.model.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentResponse(
        Long id,
        String orderId,
        String customerId,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        String gatewayReference,
        String message,
        Instant createdAt,
        Instant updatedAt) {

    public static PaymentResponse from(Payment p) {
        return new PaymentResponse(p.getId(), p.getOrderId(), p.getCustomerId(), p.getAmount(),
                p.getCurrency(), p.getStatus(), p.getGatewayReference(), p.getMessage(),
                p.getCreatedAt(), p.getUpdatedAt());
    }
}
