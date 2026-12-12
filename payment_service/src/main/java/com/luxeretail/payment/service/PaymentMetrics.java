package com.luxeretail.payment.service;

import com.luxeretail.payment.model.PaymentStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/**
 * Business metrics, exposed at /actuator/prometheus:
 * <ul>
 *   <li>{@code luxeretail_payments_total{status=...}}: payments by outcome</li>
 *   <li>{@code luxeretail_payment_gateway_latency_seconds}: time spent waiting for the gateway</li>
 * </ul>
 */
@Component
public class PaymentMetrics {

    private final MeterRegistry registry;
    private final Timer gatewayLatency;

    public PaymentMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.gatewayLatency = Timer.builder("luxeretail.payment.gateway.latency")
                .description("Time spent waiting for the payment gateway")
                .publishPercentileHistogram()
                .register(registry);
    }

    public void recordOutcome(PaymentStatus status) {
        Counter.builder("luxeretail.payments")
                .description("Payments by final status")
                .tag("status", status.name())
                .register(registry)
                .increment();
    }

    public <T> T timeGateway(Supplier<T> call) {
        return gatewayLatency.record(call);
    }
}
