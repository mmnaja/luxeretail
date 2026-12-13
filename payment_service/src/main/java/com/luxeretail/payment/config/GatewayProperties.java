package com.luxeretail.payment.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;

/**
 * Settings for the (simulated) payment gateway.
 * <p>
 * {@code apiKey} is a secret: it comes from the PAYMENT_GATEWAY_API_KEY environment variable,
 * which the cloud platform fills from Key Vault / Secrets Manager. Validation makes the
 * service refuse to start when it is missing, and {@link #toString()} masks it so it can
 * never end up in a log line.
 */
@Validated
@ConfigurationProperties(prefix = "payment.gateway")
public record GatewayProperties(
        @NotBlank String apiKey,
        @NotNull @Positive BigDecimal declineAbove) {

    @Override
    public String toString() {
        return "GatewayProperties[apiKey=****, declineAbove=" + declineAbove + "]";
    }
}
