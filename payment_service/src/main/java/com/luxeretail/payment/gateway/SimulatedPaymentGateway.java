package com.luxeretail.payment.gateway;

import com.luxeretail.payment.config.GatewayProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Fake gateway: no money moves and no card data is involved. Approves any amount up to
 * {@code payment.gateway.decline-above} and declines anything larger, so the Order Service
 * rollback (saga compensation) can be demonstrated with a big order.
 */
@Component
public class SimulatedPaymentGateway implements PaymentGateway {

    private final GatewayProperties properties;

    public SimulatedPaymentGateway(GatewayProperties properties) {
        // A real gateway client would send properties.apiKey() as an auth header.
        // It is deliberately never logged.
        this.properties = properties;
    }

    @Override
    public GatewayResult charge(String orderId, BigDecimal amount, String currency) {
        String reference = "SIM-" + UUID.randomUUID();
        if (amount.compareTo(properties.declineAbove()) > 0) {
            return new GatewayResult(false, reference,
                    "Declined: amount exceeds limit of " + properties.declineAbove().toPlainString() + " " + currency);
        }
        return new GatewayResult(true, reference, "Approved");
    }

    @Override
    public GatewayResult refund(String gatewayReference, BigDecimal amount, String currency) {
        return new GatewayResult(true, gatewayReference, "Refunded");
    }
}
