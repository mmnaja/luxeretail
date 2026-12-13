package com.luxeretail.payment.gateway;

import java.math.BigDecimal;

/**
 * External payment provider. Only a simulated implementation exists; a real provider
 * (Stripe, PayHere, ...) would be another implementation of this interface.
 */
public interface PaymentGateway {

    GatewayResult charge(String orderId, BigDecimal amount, String currency);

    GatewayResult refund(String gatewayReference, BigDecimal amount, String currency);
}
