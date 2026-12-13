package com.luxeretail.payment.gateway;

import com.luxeretail.payment.config.GatewayProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class SimulatedPaymentGatewayTest {

    private final SimulatedPaymentGateway gateway =
            new SimulatedPaymentGateway(new GatewayProperties("test-key", new BigDecimal("1000000")));

    @Test
    void approvesAmountUpToTheLimit() {
        GatewayResult result = gateway.charge("order-1", new BigDecimal("1000000.00"), "LKR");

        assertThat(result.approved()).isTrue();
        assertThat(result.reference()).startsWith("SIM-");
    }

    @Test
    void declinesAmountAboveTheLimit() {
        GatewayResult result = gateway.charge("order-2", new BigDecimal("1000000.01"), "LKR");

        assertThat(result.approved()).isFalse();
        assertThat(result.message()).startsWith("Declined");
    }

    @Test
    void propertiesNeverPrintTheApiKey() {
        assertThat(new GatewayProperties("super-secret", BigDecimal.ONE).toString())
                .doesNotContain("super-secret");
    }
}
