package com.luxeretail.payment.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Body of POST /api/payments/process, sent by the Order Service.
 * {@code orderId} is the order's UUID. {@code customerId} is accepted as text or as a number
 * (the Order Service sends a number).
 */
public record PaymentRequest(
        @NotBlank @Size(max = 64) String orderId,
        @NotBlank @Size(max = 64) String customerId,
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
        @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter ISO currency code, e.g. LKR") String currency) {

    public static final String DEFAULT_CURRENCY = "LKR";

    public String currencyOrDefault() {
        return currency == null ? DEFAULT_CURRENCY : currency;
    }
}
