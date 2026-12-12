package com.luxeretail.payment.gateway;

public record GatewayResult(boolean approved, String reference, String message) {
}
